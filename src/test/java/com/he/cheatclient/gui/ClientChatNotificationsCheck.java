package com.he.cheatclient.gui;

import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.TextSetting;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Synthetic input and a memory-only sink. Never opens an audio device or a network connection. */
public final class ClientChatNotificationsCheck {
    private static void require(boolean value) {
        if (!value) throw new AssertionError();
    }
    private interface Checked { void run() throws Exception; }
    private static void reject(Checked work) throws Exception {
        try { work.run(); } catch (IOException expected) { return; }
        throw new AssertionError("unexpected accepted audio");
    }

    private static byte[] wav(int frames) {
        ByteBuffer w = ByteBuffer.allocate(44 + 2 * frames).order(ByteOrder.LITTLE_ENDIAN);
        w.putInt(0x46464952).putInt(w.capacity() - 8).putInt(0x45564157);
        w.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1);
        w.putInt(8000).putInt(16000).putShort((short) 2).putShort((short) 16);
        w.putInt(0x61746164).putInt(2 * frames);
        while (w.hasRemaining()) w.putShort((short) 1000);
        return w.array();
    }

    /** Exercise the real playback loop with no physical device. */
    private static void testCancellation() throws Exception {
        int[] writes = {0};
        boolean[] cleaned = {false, false, false};
        var type = javax.sound.sampled.SourceDataLine.class;
        var line = (javax.sound.sampled.SourceDataLine) java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "open", "start" -> {}
                        case "write" -> {
                            writes[0]++;
                            require((int) args[2] == 160);
                            return args[2];
                        }
                        case "stop" -> cleaned[0] = true;
                        case "flush" -> cleaned[1] = true;
                        case "close" -> cleaned[2] = true;
                        default -> throw new AssertionError(method.getName());
                    }
                    return null;
                });
        ClientChatAudio.play(ClientChatAudio.decode(wav(800), false), 1f, () -> writes[0] == 0, fmt -> line);
        require(writes[0] == 1 && cleaned[0] && cleaned[1] && cleaned[2]);
        ClientChatAudio.play(ClientChatAudio.decode(wav(800), false), 1f, () -> false,
                fmt -> { throw new AssertionError("stale sound opened a device"); });
    }

    public static void main(String[] args) throws Exception {
        testCancellation();
        var s = new ClientChatNoticeState();
        String id = "room-B";
        require(!s.accept(0, id, "me", "mine", "me", false, true, false));
        require(!s.accept(0, id, "you", "sys", "me", true, true, false));
        require(!s.accept(0, id, "you", "denied", "me", false, false, false));
        require(!s.accept(0, id, "you", "read", "me", false, true, true));
        require(!s.accept(1, id, "you", "read", "me", false, true, false));
        require(s.empty());
        require(s.accept(10, "public", "you", "first", "me", false, true, false));
        require(s.label("F7", null).equals("Новое сообщение · Нажмите F7"));
        require(s.label("F9", null).endsWith("F9"));
        require(s.label("", null).equals("Новое сообщение"));
        require(s.visible(true, true, false, false));
        require(!s.visible(true, true, true, false));
        require(!s.visible(true, true, false, true));
        require(!s.visible(false, true, false, false));
        require(!s.visible(true, false, false, false));
        require(s.fade(10) == 0 && s.fade(110) == .5f && s.fade(210) == 1);
        require(!s.accept(23, id, "you", "group", "me", false, true, false));
        require(!s.accept(25, id, "you", "group", "me", false, true, false));
        require(s.label("F7", null).equals("Новое сообщение ×2 · Нажмите F7 · Несколько чатов"));
        s.update(100, ignored -> true, "public");
        require(id.equals(s.onlyRoom()));
        require(s.label("F7", "Штаб").equals("Новое сообщение · Нажмите F7 · Группа: Штаб"));
        s.update(200, ignored -> false, null);
        require(s.empty());
        require(!s.accept(201, id, "you", "group", "me", false, true, false));
        require(s.accept(250, id, "you", "burst", "me", false, true, false));
        for (int i = 0; i < 80; i++)
            require(!s.accept(300 + i, id, "you", "b" + i, "me", false, true, false));
        require(s.label(null, "Штаб").contains("×81"));
        s.update(5000, ignored -> true, null);
        require(s.empty());
        require(s.accept(6100, id, "you", "again", "me", false, true, false));
        s.clear();
        require(s.empty() && s.fade(6200) == 0);
        require(!s.accept(6700, id, "you", "again", "me", false, true, false));

        int checks = 0;
        for (int scale = 1; scale <= 4; scale++) {
            for (int height : new int[]{600, 681, 1080}) {
                int h = (height + scale - 1) / scale;
                require(ClientChatNoticeState.armorTop(h, 20, 0, true) == h - 49);
                require(ClientChatNoticeState.armorTop(h, 20, 0, false) == h - 39);
                require(ClientChatNoticeState.armorTop(h, 40, 4, true) == h - 67);
                int y = ClientChatNoticeState.top(100, 160, 17, h - 49, List.of(
                        new ClientChatNoticeState.Obstacle(200, h - 82, 50, 20),
                        new ClientChatNoticeState.Obstacle(100, h - 101, 100, 20)));
                require(y >= 2 && y + 17 <= h - 104);
                checks++;
            }
        }
        byte[] valid = wav(800);
        var pcm = ClientChatAudio.decode(valid, false);
        require(pcm.bytes().length == 1600);
        ClientChatAudio.gain(pcm.bytes(), 0.5f);
        require(ByteBuffer.wrap(pcm.bytes()).order(ByteOrder.LITTLE_ENDIAN).getShort() == 500);
        ClientChatAudio.gain(pcm.bytes(), 0);
        require(ByteBuffer.wrap(pcm.bytes()).order(ByteOrder.LITTLE_ENDIAN).getShort() == 0);
        require(ClientChatAudio.decode(wav(40000), false).bytes().length == 80000);
        reject(() -> ClientChatAudio.decode(wav(40001), false));
        reject(() -> ClientChatAudio.decode(new byte[ClientChatAudio.MAX_BYTES + 1], false));
        reject(() -> ClientChatAudio.decode(new byte[128], false));
        reject(() -> ClientChatAudio.decode(valid, true));
        reject(() -> ClientChatAudio.decode(new byte[128], true));
        reject(() -> ClientChatAudio.load("\\\\invalid\\no-access.wav"));
        reject(() -> ClientChatAudio.load("relative.wav"));
        Path tmp = Files.createTempFile("clientchat-test-", ".wav");
        try {
            Files.write(tmp, valid);
            require(ClientChatAudio.load(tmp.toString()).bytes().length == 1600);
            Files.write(tmp, new byte[44]);
            reject(() -> ClientChatAudio.load(tmp.toString()));
        } finally { Files.deleteIfExists(tmp); }
        reject(() -> ClientChatAudio.load(tmp.toString()));
        var mode = new ModeSetting("Message Sound", "Minecraft", "Minecraft", "Custom", "Off");
        mode.fromJson(new ModeSetting("Message Sound", "Custom", "Custom").toJson());
        require(mode.is("Custom"));
        mode.set("Off");
        require(mode.is("Off"));
        var volume = new NumberSetting("Message Volume", 65, 0, 100, 1);
        volume.fromJson(new NumberSetting("Message Volume", 40, 0, 100, 1).toJson());
        require(volume.ratio() == .4f);
        var path = new TextSetting("Sound File", "");
        path.fromJson(new TextSetting("Sound File", tmp.toString()).toJson());
        require(path.get().equals(tmp.toString()));

        if (args.length == 2) {
            var ogg = ClientChatAudio.load(args[0]);
            require(ogg.bytes().length > 100 && ogg.format().getSampleRate() == 16000);
            reject(() -> ClientChatAudio.load(args[1]));
            byte[] truncated = Files.readAllBytes(Path.of(args[0]));
            reject(() -> ClientChatAudio.decode(java.util.Arrays.copyOf(truncated, truncated.length - 1), true));
            System.out.println("OGG Vorbis: " + ogg.bytes().length + " PCM bytes; oversized duration and truncation rejected");
        }
        System.out.println("ClientChatNotificationsCheck PASS: filters, dedup/leave, burst x81, bind, "
                + checks + " layouts, hidden HUD, audio bounds, memory gain, cancellation, settings");
    }
}
