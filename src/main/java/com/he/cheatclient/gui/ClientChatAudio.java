package com.he.cheatclient.gui;

import com.sun.jna.platform.win32.Kernel32;
import net.minecraft.client.sound.OggAudioStream;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Local-only, bounded decoding. All file, decoder and audio device work runs off the render thread. */
final class ClientChatAudio {
    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int MAX_SECONDS = 5;
    record Pcm(AudioFormat format, byte[] bytes) {}

    private ClientChatAudio() {}

    static Pcm load(String file) throws IOException {
        if (file == null || file.isBlank() || file.startsWith("\\") || file.startsWith("//"))
            throw new IOException("local file required");
        Path path = Path.of(file).normalize();
        if (!path.isAbsolute() || path.getFileName() == null) throw new IOException("local file required");
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".wav") && !name.endsWith(".ogg")) throw new IOException("type");
        if (java.io.File.separatorChar == '\\') {
            String root = path.getRoot().toString();
            if (!root.matches("[A-Za-z]:\\\\") || file.indexOf(':', 2) != -1) throw new IOException("drive");
            int drive = Kernel32.INSTANCE.GetDriveType(root);
            if (drive != 2 && drive != 3 && drive != 6) throw new IOException("not local");
            Path part = path.getRoot();
            for (Path item : path) {
                part = part.resolve(item);
                int attributes = Kernel32.INSTANCE.GetFileAttributes(part.toString());
                // Reject reparse points (including junctions) and offline cloud placeholders.
                if (attributes == -1 || (attributes & (0x400 | 0x1000)) != 0) throw new IOException("not local");
            }
        }
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_BYTES)
            throw new IOException("missing or too big");
        try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            return decode(in.readNBytes(MAX_BYTES + 1), name.endsWith(".ogg"));
        }
    }

    static Pcm decode(byte[] input, boolean ogg) throws IOException {
        if (input.length < 44 || input.length > MAX_BYTES) throw new IOException("size");
        ByteBuffer b = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN);
        return ogg ? vorbis(b) : wave(b);
    }

    private static void validate(int rate, int channels, long frames) throws IOException {
        if (rate < 8_000 || rate > 48_000 || channels < 1 || channels > 2
                || frames < 1 || frames > (long) rate * MAX_SECONDS) throw new IOException("format or duration");
    }

    /** RIFF PCM: never allocate using a size read from a file before bounding it. */
    private static Pcm wave(ByteBuffer b) throws IOException {
        if (b.getInt(0) != 0x46464952 || b.getInt(8) != 0x45564157 || b.getInt(4) != b.limit() - 8)
            throw new IOException("not RIFF WAVE");
        int channels = 0, rate = 0, bytes = 0;
        for (int i = 12; i <= b.limit() - 8; ) {
            int type = b.getInt(i), length = b.getInt(i + 4);
            i += 8;
            if (length < 0 || length > b.limit() - i) throw new IOException("invalid chunk");
            if (type == 0x20746d66) {
                if (length < 16 || b.getShort(i) != 1) throw new IOException("not PCM");
                channels = b.getShort(i + 2);
                rate = b.getInt(i + 4);
                int bits = b.getShort(i + 14);
                if (bits < 8 || bits > 32 || bits % 8 != 0) throw new IOException("bits");
                bytes = bits / 8;
                validate(rate, channels, 1);
                if (b.getShort(i + 12) != channels * bytes || b.getInt(i + 8) != rate * channels * bytes)
                    throw new IOException("inconsistent format");
            } else if (type == 0x61746164 && bytes > 0) {
                int frameSize = bytes * channels;
                if (length % frameSize != 0) throw new IOException("truncated");
                validate(rate, channels, length / frameSize);
                ByteBuffer pcm = ByteBuffer.allocate(2 * (length / bytes)).order(ByteOrder.LITTLE_ENDIAN);
                for (int j = i; j < i + length; j += bytes)
                    pcm.putShort(bytes == 1 ? (short) (((b.get(j) & 255) - 128) << 8) : b.getShort(j + bytes - 2));
                return new Pcm(new AudioFormat(rate, 16, channels, true, false), pcm.array());
            }
            i += length + (length & 1);
        }
        throw new IOException("no PCM data");
    }

    /** Require a single complete Vorbis stream, then cap actual output independently of its header. */
    private static Pcm vorbis(ByteBuffer b) throws IOException {
        int pos = 0, sequence = 0, rate = 0, channels = 0;
        long samples = -1;
        while (pos < b.limit()) {
            if (b.limit() - pos < 27 || b.getInt(pos) != 0x5367674f || b.get(pos + 4) != 0
                    || b.getInt(pos + 14) != b.getInt(14) || b.getInt(pos + 18) != sequence++)
                throw new IOException("invalid page");
            int n = b.get(pos + 26) & 255;
            int payload = pos + 27 + n;
            if (payload > b.limit()) throw new IOException("page table");
            int end = payload;
            for (int i = pos + 27; i < payload; i++) end += b.get(i) & 255;
            if (end > b.limit()) throw new IOException("short page");
            if (pos == 0) {
                if (end - payload != 30 || b.getInt(payload) != 0x726f7601 || b.getShort(payload + 4) != 0x6962
                        || b.get(payload + 6) != 's') throw new IOException("not Vorbis");
                channels = b.get(payload + 11);
                rate = b.getInt(payload + 12);
                validate(rate, channels, 1);
            }
            if ((b.get(pos + 5) & 4) != 0) {
                if (end != b.limit()) throw new IOException("chained stream");
                samples = b.getLong(pos + 6);
            }
            pos = end;
        }
        validate(rate, channels, samples);
        try (OggAudioStream stream = new OggAudioStream(new ByteArrayInputStream(b.array()))) {
            int limit = rate * MAX_SECONDS * channels * 2;
            ByteBuffer data = stream.read(limit + 1);
            if (stream.getFormat().getChannels() != channels || stream.getFormat().getSampleRate() != rate
                    || data.remaining() == 0 || data.remaining() > limit || data.remaining() % (channels * 2) != 0)
                throw new IOException("decoded size");
            byte[] pcm = new byte[data.remaining()];
            data.get(pcm);
            return new Pcm(stream.getFormat(), pcm);
        }
    }

    static void gain(byte[] data, float volume) {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        float gain = Float.isFinite(volume) ? Math.clamp(volume, 0f, 1f) : 0f;
        for (int i = 0; i < data.length; i += 2) b.putShort(i, (short) Math.round(b.getShort(i) * gain));
    }

    interface Sink { SourceDataLine open(AudioFormat format) throws Exception; }

    static void play(Pcm pcm, float volume, BooleanSupplier current) throws Exception {
        play(pcm, volume, current, AudioSystem::getSourceDataLine);
    }

    static void play(Pcm pcm, float volume, BooleanSupplier current, Sink sink) throws Exception {
        gain(pcm.bytes(), volume);
        if (!current.getAsBoolean()) return;
        try (SourceDataLine line = sink.open(pcm.format())) {
            int chunk = pcm.format().getFrameSize() * ((int) pcm.format().getSampleRate() / 100);
            line.open(pcm.format(), 4 * chunk);
            if (!current.getAsBoolean()) return;
            line.start();
            byte[] data = pcm.bytes();
            for (int offset = 0; offset < data.length && current.getAsBoolean(); ) {
                int written = line.write(data, offset, Math.min(chunk, data.length - offset));
                if (written <= 0) throw new IOException("device unavailable");
                offset += written;
            }
            // drain() can hang after device loss. Poll the last ~40 ms with cancellation instead.
            long deadline = System.nanoTime() + 200_000_000L;
            while (current.getAsBoolean() && line.available() < line.getBufferSize()
                    && System.nanoTime() < deadline) Thread.sleep(2);
            line.stop();
            line.flush();
        }
    }
}
