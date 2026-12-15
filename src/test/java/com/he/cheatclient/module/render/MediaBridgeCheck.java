package com.he.cheatclient.module.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Synthetic files only. No PowerShell process, real SMTC session or playback actions. */
public final class MediaBridgeCheck {
    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static MediaBridgeProtocol.Sample publish(MediaBridgeProtocol bridge, String text) throws IOException {
        Files.writeString(bridge.stateFile(), text);
        return bridge.read();
    }

    private static void samples(MediaBridgeProtocol bridge) throws Exception {
        byte[] a = {1, 2, 3}, b = {4, 5, 6};
        String aHash = hash(a), bHash = hash(b);
        String first = "Песня\nАвтор\npaused\n3661.2\n4321.8\n1\n" + aHash + "\n0\n1";
        Files.write(bridge.coverFile(), a);
        FileTime stamp = Files.getLastModifiedTime(bridge.coverFile());
        var before = publish(bridge, first);
        assert before.position() == 3661.2 && before.duration() == 4321.8;
        assert Arrays.equals(a, bridge.confirmedCover(before.sha()));

        // Java missed B. C's metadata has arrived, but the file is still B, with
        // exactly A's size and timestamp. Neither the old nor the new sample owns it.
        Files.write(bridge.coverFile(), b);
        Files.setLastModifiedTime(bridge.coverFile(), stamp);
        var pending = publish(bridge, "Новое\n\nplaying\n0\n0\n3\n\n0\n1");
        assert !pending.sameTrack(before) && pending.artist().isEmpty() && pending.duration() == 0;
        assert bridge.confirmedCover(before.sha()) == null;
        assert bridge.confirmedCover(pending.sha()) == null;
        // Only explicit confirmation permits reusing identical album art.
        var confirmed = publish(bridge, "Новое\n\nplaying\n0\n0\n3\n" + bHash + "\n0\n1");
        assert confirmed.sameTrack(pending) && Arrays.equals(b, bridge.confirmedCover(confirmed.sha()));

        var otherApp = publish(bridge, "Песня\nАвтор\npaused\n7\n17\n1\n\n0\n2");
        assert !otherApp.sameTrack(before) && bridge.confirmedCover(otherApp.sha()) == null;
        var otherTrack = publish(bridge, "Песня\nАвтор\npaused\n7\n17\n2\n\n0\n1");
        assert !otherTrack.sameTrack(before);
        var rejected = publish(bridge, "Песня\nАвтор\npaused\n7\n17\n2\n\n-12\n1");
        assert rejected.refused(12, 0) && !rejected.awaiting(12);
        assert !rejected.refused(13, 4999) && rejected.awaiting(13);
        assert rejected.refused(13, 5000); // Alive but stuck helper must not pin the optimistic seek.
        var accepted = publish(bridge, "Песня\nАвтор\npaused\n16\n17\n2\n\n13\n1");
        assert !accepted.awaiting(13) && !accepted.refused(13, 5000);
        assert publish(bridge, "none\n") == null;
        assert publish(bridge, "none\n\nplaying\n0\n10\n1\n\n0\n1").title().equals("none");

        for (String invalid : List.of("T\nA\nplaying", first.replace("3661.2", "NaN"),
                first.replace(aHash, "unconfirmed"), first.replace("4321.8", "-1"))) {
            try {
                publish(bridge, invalid);
                throw new AssertionError("Invalid snapshot accepted");
            } catch (IOException expected) {
                // Incomplete/invalid publications must not switch the displayed track.
            }
        }
    }

    private static void commands(MediaBridgeProtocol bridge, MediaBridgeProtocol other) throws Exception {
        assert bridge.enqueue(0, 0, "playpause") == 0;
        String[] actions = {"playpause", "next", "prev", "seek:3601"};
        for (int i = 0; i < MediaBridgeProtocol.QUEUE_LIMIT; i++) {
            long id = bridge.enqueue(3, 5, actions[i % actions.length]);
            assert id == i + 1;
        }
        assert bridge.enqueue(3, 5, "next") == 0;
        assert other.enqueue(7, 9, "prev") == 1;
        List<Path> files;
        try (var queue = Files.list(bridge.stateFile().getParent())) {
            files = queue.filter(p -> p.toString().endsWith(".cmd")).sorted().toList();
        }
        assert files.size() == MediaBridgeProtocol.QUEUE_LIMIT;
        for (int i = 0; i < files.size(); i++) {
            assert Files.readString(files.get(i)).equals("3 5 " + actions[i % actions.length]);
        }
        Files.delete(files.getFirst());
        assert bridge.enqueue(3, 5, "next") == MediaBridgeProtocol.QUEUE_LIMIT + 1;
        assert Files.readString(other.stateFile().resolveSibling("0000000000000001.cmd")).equals("7 9 prev");
    }

    public static void main(String[] args) throws Exception {
        Path first = Files.createTempDirectory("media-check-");
        Path second = Files.createTempDirectory("media-check-");
        var a = new MediaBridgeProtocol(first);
        var b = new MediaBridgeProtocol(second);
        try {
            samples(a);
            commands(a, b);
            a.close();
            assert !Files.exists(first) && Files.exists(second);
        } finally {
            a.close();
            b.close();
        }
        assert !Files.exists(second);
        System.out.println("MediaBridgeCheck OK: snapshots, cover ownership, seek acknowledgements, FIFO, isolation and cleanup.");
    }
}
