package com.he.cheatclient.util;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** No game, public update channel, target JAR, or launcher is needed here. */
public final class UpdaterManifestCheck {
    private static void reply(HttpExchange exchange, int code, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        try (exchange) {
            exchange.sendResponseHeaders(code, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    private interface Probe { void run() throws IOException; }

    private static void rejected(Probe probe) {
        try {
            probe.run();
            throw new AssertionError("Unexpectedly accepted");
        } catch (IOException expected) {
            // Expected: an unsafe URL, manifest field or HTTP response.
        }
    }

    public static void main(String[] args) throws Exception {
        assert Updater.isNewer("1.0.10", "1.0.9");
        assert !Updater.isNewer("1.0.9.0", "1.0.9");
        assert !Updater.isNewer("1.0.9", "1.0.10");
        assert !Updater.isNewer("1.99999999999999999", "1.0.10");
        assert !Updater.isNewer("../1.1", "1.0");

        Updater.validate(URI.create(Updater.DEFAULT_MANIFEST), true); // no I/O
        rejected(() -> Updater.validate(URI.create("https://example.invalid/untrusted"), true));
        rejected(() -> Updater.validate(URI.create("http://example.invalid/insecure"), false));
        rejected(() -> Updater.validate(URI.create("https://name:secret@example.invalid/"), false));
        rejected(() -> Updater.validate(URI.create("file:///irrelevant"), false));
        rejected(() -> Updater.validate(URI.create("http://127.0.0.1/"), true));

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        String manifest = base + "/latest.json";
        String hash = "AB".repeat(32);
        String valid = "\uFEFF{\"version\":\"1.0.11\",\"url\":\"" + base + "/artifact.jar\","
                + "\"sha256\":\"" + hash + "\",\"changes\":[\"Русская строка\"]}";
        AtomicReference<String> body = new AtomicReference<>(valid);
        AtomicInteger checks = new AtomicInteger();
        AtomicInteger downloads = new AtomicInteger();
        CountDownLatch historyRequested = new CountDownLatch(1);
        CountDownLatch releaseHistory = new CountDownLatch(1);
        server.createContext("/latest.json", exchange -> {
            checks.incrementAndGet();
            reply(exchange, 200, body.get());
        });
        server.createContext("/changelog.json", exchange -> {
            historyRequested.countDown();
            try {
                if (!releaseHistory.await(10, TimeUnit.SECONDS)) throw new IOException("test timed out");
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new IOException(stopped);
            }
            reply(exchange, 200, """
                    [{"version":"1.0.12","changes":["future"]},
                     {"version":"1.0.11","changes":["now"]},
                     {"version":"1.0.10","changes":["earlier"]},
                     {"version":"1.0.9","changes":["old"]}]
                    """);
        });
        server.createContext("/artifact.jar", exchange -> {
            downloads.incrementAndGet();
            reply(exchange, 500, "must never be fetched");
        });
        server.createContext("/notes", exchange -> reply(exchange, 200,
                valid.replace("\"changes\":[\"Русская строка\"]", "\"notes\":\" a \\n \\n b\"")));
        server.createContext("/http", exchange -> reply(exchange, 503, valid));
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().set("Location", "latest.json");
            reply(exchange, 307, "redirect");
        });
        server.createContext("/badredirect", exchange -> {
            exchange.getResponseHeaders().set("Location", "file:///irrelevant");
            reply(exchange, 302, "redirect");
        });
        server.createContext("/oversize", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 1_048_577L);
            }
        });
        server.start();
        try {
            // Hold the real HTTP history response. Both the caller and the notes reader
            // must return while the worker is still waiting for that response.
            CompletableFuture<String> first = new CompletableFuture<>();
            CompletableFuture<Void> trigger = CompletableFuture.runAsync(() ->
                    Updater.checkForVersion(manifest, "1.0.9", false, true, first::complete));
            if (!historyRequested.await(10, TimeUnit.SECONDS)) throw new AssertionError("history was not requested");
            trigger.get(2, TimeUnit.SECONDS);
            assert CompletableFuture.supplyAsync(Updater::pendingChanges).get(2, TimeUnit.SECONDS).isEmpty();
            assert !first.isDone();
            CompletableFuture<String> duplicate = new CompletableFuture<>();
            Updater.download(manifest, duplicate::complete);
            assert duplicate.get(2, TimeUnit.SECONDS).contains("выполняется");
            releaseHistory.countDown();
            assert first.get(10, TimeUnit.SECONDS).contains("1.0.11");
            assert checks.get() == 1 && downloads.get() == 0 && !Updater.staged();

            CompletableFuture<String> changed = new CompletableFuture<>();
            Updater.download(base + "/other", changed::complete);
            assert changed.get(5, TimeUnit.SECONDS).contains("-update");
            CompletableFuture<String> customStartup = new CompletableFuture<>();
            Updater.checkForVersion(manifest, "1.0.9", true, true, customStartup::complete);
            assert customStartup.get(5, TimeUnit.SECONDS).contains("Сторонний источник");
            assert downloads.get() == 0 && !Updater.staged();

            Updater.Release release = Updater.readRelease(manifest, "1.0.9");
            assert release.changes().equals(List.of("Русская строка"));
            assert release.pending().equals(List.of("1.0.11: now", "1.0.10: earlier"));
            assert release.sha().equals("ab".repeat(32));
            assert Updater.readRelease(base + "/notes", "1.0.9").changes().equals(List.of("a", "b"));
            assert Updater.readRelease(base + "/redirect", "1.0.9").version().equals("1.0.11");
            rejected(() -> Updater.readRelease(base + "/http", "1.0.9"));
            rejected(() -> Updater.readRelease(base + "/badredirect", "1.0.9"));
            rejected(() -> Updater.readRelease(base + "/oversize", "1.0.9"));
            for (String invalid : List.of(valid.replace(hash, ""), valid.replace(hash, "Z".repeat(64)),
                    valid.replace("1.0.11", "../1.0.11"), valid.replace("1.0.11", "1.0.11/extra"),
                    valid.replace(base + "/artifact.jar", "file:///irrelevant"))) {
                body.set(invalid);
                rejected(() -> Updater.readRelease(manifest, "1.0.9"));
            }
            assert downloads.get() == 0;
            System.out.println("UpdaterManifestCheck PASS: numeric versions, trusted source, local HTTP, BOM,"
                    + " history and notes while busy, concurrent install, changed profile, check-only,"
                    + " custom Auto Install blocked, redirects, limits, HTTP, SHA and version errors");
        } finally {
            releaseHistory.countDown();
            server.stop(0);
        }
    }
}
