package com.he.cheatclient.util.update;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static com.he.cheatclient.util.update.UpdateJob.*;

/** Standalone JDK-only process. Never uses the active mod as its class path. */
public final class UpdateHelper {
    private UpdateHelper() {}

    public static void main(String[] args) {
        if (args.length != 2) return;
        try {
            Path dir = Path.of("").toRealPath();
            if (!dir.equals(directory(dir.getParent(), false))) return;
            // The parent publishes our PID before it releases the profile lock.
            for (int attempt = 0; attempt < 200; attempt++) {
                try (var lock = tryLock(dir)) {
                    if (lock != null) {
                        run(dir, args[0], args[1]);
                        return;
                    }
                }
                Thread.sleep(25);
            }
            log(dir, "helper: profile busy");
        } catch (Exception ignored) {
            // The persisted pending record is deliberately recoverable on the next launch.
        }
    }

    private static void run(Path dir, String id, String proof) throws IOException {
        State state = read(dir, PENDING);
        UpdateJob job = state.job();
        if (!job.id().toString().equals(id) || !job.proof().equals(proof)
                || !Owner.of(ProcessHandle.current()).equals(state.helper()) || Files.exists(dir.resolve(RESULT))) {
            log(dir, "helper: invalid or stale claim");
            return;
        }

        Status result;
        String phase = "wait";
        try {
            log(dir, "helper: waiting for JVM " + job.parent().pid() + " id=" + id + job.names()
                    + " oldSha256=" + job.oldSha());
            awaitParent(job.parent());
            phase = "install";
            if (!install(state)) return;
            result = Status.INSTALLED;
            log(dir, "helper: installed " + job.newVersion() + " sha256=" + job.newSha()
                    + " id=" + id + job.names());
        } catch (Exception failure) {
            result = Status.FAILED;
            log(dir, "helper: " + phase + " failed " + UpdateTransaction.reason(failure)
                    + " id=" + id + job.names());
        }
        // A failure to persist the outcome must not turn a verified install into a false failure.
        if (stillOwns(state)) job.finish(result);
    }

    /** A replaced or damaged marker is never ours to overwrite or delete after a wait. */
    private static boolean stillOwns(State state) {
        UpdateJob job = state.job();
        Path dir = job.dir();
        try {
            if (Files.notExists(dir.resolve(RESULT), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    && state.equals(read(dir, PENDING))) return true;
        } catch (IOException | RuntimeException invalid) {
            // Leave unreadable records for the client's locked recovery/quarantine path.
        }
        log(dir, "helper: changed claim; stopped id=" + job.id() + job.names());
        return false;
    }

    private static void awaitParent(Owner expected) throws Exception {
        ProcessHandle process = ProcessHandle.of(expected.pid()).orElse(null);
        if (process == null || !process.isAlive()) return;
        try {
            if (!Owner.of(process).equals(expected)) throw new IOException("Parent identity changed");
        } catch (IOException unavailable) {
            if (process.isAlive()) throw unavailable;
            return; // It exited between the two process queries.
        }
        process.onExit().get(120, TimeUnit.SECONDS);
        if (process.isAlive()) throw new IOException("Parent still alive");
    }

    private static boolean install(State state) throws IOException, InterruptedException {
        UpdateJob job = state.job();
        // Validation and backup can be slow. Recheck just before either file move, never gate a rollback.
        UpdateTransaction.Checkpoint claim = step -> {
            if (("before-move".equals(step) || "before-swap".equals(step)) && !stillOwns(state))
                throw new IOException("Changed update claim");
        };
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        for (int attempt = 1; ; attempt++) {
            if (!stillOwns(state)) return false;
            try {
                if (job.versioned()) {
                    UpdateTransaction.install(job.game(), job.installed(), job.destinationPath(), job.staged(),
                            job.oldVersion(), job.oldSha(), job.newVersion(), job.newSha(), claim);
                } else {
                    UpdateTransaction.install(job.game(), job.installed(), job.staged(), job.oldVersion(),
                            job.oldSha(), job.newVersion(), job.newSha(), claim);
                }
                return true;
            } catch (FileSystemException busy) {
                if (busy instanceof NoSuchFileException || busy instanceof AtomicMoveNotSupportedException
                        || busy instanceof FileAlreadyExistsException || attempt >= 40 || System.nanoTime() >= until)
                    throw busy;
                if (attempt == 1) log(job.dir(), "helper: retrying locked file id=" + job.id());
                Thread.sleep(200);
            }
        }
    }
}
