package com.he.cheatclient.relay;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.zip.CRC32;

/** Peer data is an embedded vanilla favicon, never a path, data URI or network URL. */
public final class ClientChatIcon {
    public static final int SIZE = 64;
    private static final int MAX_BYTES = 24 * 1024;
    private static final long PNG = 0x89504E470D0A1A0AL;

    private ClientChatIcon() {}

    static String encode(byte[] bytes) {
        byte[] image = filtered(bytes);
        return image != null && read(image) != null ? Base64.getEncoder().encodeToString(image) : "";
    }

    public static BufferedImage decode(String data) {
        if (data == null || data.isBlank() || data.length() > MAX_BYTES * 4 / 3) return null;
        try {
            return read(filtered(Base64.getDecoder().decode(data)));
        } catch (IllegalArgumentException badEncoding) {
            return null;
        }
    }

    // Reject malformed dimensions and lengths before decoding. Do not retain or decompress optional
    // metadata (profiles, text, file timestamps, etc.) from a remote server or an untrusted peer.
    private static byte[] filtered(byte[] data) {
        if (data == null || data.length < 45 || data.length > MAX_BYTES) return null;
        ByteBuffer in = ByteBuffer.wrap(data);
        if (in.getLong() != PNG) return null;
        ByteArrayOutputStream png = new ByteArrayOutputStream(data.length);
        png.write(data, 0, 8);
        CRC32 crc = new CRC32();
        boolean header = false, pixels = false;
        while (in.remaining() >= 12) {
            int start = in.position(), length = in.getInt(), type = in.getInt();
            if (length < 0 || length > in.remaining() - 4) return null;
            int end = in.position() + length;
            crc.reset();
            crc.update(data, start + 4, length + 4);
            if ((int) crc.getValue() != in.getInt(end)) return null;
            if (!header && type != 0x49484452) return null;
            switch (type) {
                case 0x49484452 -> { // IHDR
                    if (header || length != 13 || in.getInt() != SIZE || in.getInt() != SIZE) return null;
                    header = true;
                }
                case 0x504C5445, 0x74524E53 -> { // PLTE, tRNS
                    if (pixels || length > 768) return null;
                }
                case 0x49444154 -> pixels = true; // IDAT
                case 0x49454E44 -> { // IEND
                    if (!pixels || length != 0 || end + 4 != data.length) return null;
                    png.write(data, start, 12);
                    return png.toByteArray();
                }
                default -> {
                    if ((type & 0x20000000) == 0) return null;
                    in.position(end + 4);
                    continue;
                }
            }
            png.write(data, start, length + 12);
            in.position(end + 4);
        }
        return null;
    }

    private static BufferedImage read(byte[] png) {
        if (png == null) return null;
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
            var reader = ImageIO.getImageReadersByFormatName("png").next();
            try {
                reader.setInput(stream, true, true);
                BufferedImage image = reader.read(0);
                return image.getWidth() == SIZE && image.getHeight() == SIZE ? image : null;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException invalid) {
            return null;
        }
    }
}
