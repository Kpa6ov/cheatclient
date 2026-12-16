package com.he.cheatclient.gui.crosshair;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.zip.CRC32;

/** CPU-only image work. The render thread only receives bounded, ready-to-upload pixels. */
final class CrosshairAssets {
    static final int PNG_LIMIT = 2 * 1024 * 1024;
    static final int BACKGROUND_LIMIT = 15 * 1024 * 1024;
    static final String PREFIX = "data:image/png;base64,";
    static final String PNG_ERROR = "Нужен PNG до 2 МиБ и 2048 × 2048";
    static final String BACKGROUND_ERROR = "Нужен фон PNG или JPEG до 15 МиБ, 8192 × 8192 и 32 Мп";
    private static final long SIGNATURE = 0x89504e470d0a1a0aL;
    private static final int SIDE = 2048;

    private CrosshairAssets() {}

    static CrosshairSettings loadPng(Path path, CrosshairSettings base) throws IOException {
        byte[] bytes = CrosshairFiles.read(path, PNG_LIMIT);
        BufferedImage image = decode(bytes, false);
        int longer = Math.max(image.getWidth(), image.getHeight());
        int scale = Math.clamp(Math.round(2800.0 / longer), 1, 100);
        return base.withAll(Map.of("shape", 8, "file", path.getFileName().toString(),
                "png", PREFIX + Base64.getEncoder().encodeToString(bytes), "scale", scale,
                "x", 0, "y", 0, "tint", false));
    }

    static BufferedImage fromDataUrl(String url) throws IOException {
        if (!url.startsWith(PREFIX) || url.length() > PREFIX.length() + (PNG_LIMIT + 2) / 3 * 4) {
            throw new IOException(PNG_ERROR);
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(url.substring(PREFIX.length()));
        } catch (IllegalArgumentException ex) {
            throw new IOException(PNG_ERROR, ex);
        }
        return decode(bytes, false);
    }

    static Pixels background(Path path) throws IOException {
        return pixels(decode(CrosshairFiles.read(path, BACKGROUND_LIMIT), true), false);
    }

    private static BufferedImage decode(byte[] bytes, boolean background) throws IOException {
        String error = background ? BACKGROUND_ERROR : PNG_ERROR;
        if (bytes.length < 8 || bytes.length > (background ? BACKGROUND_LIMIT : PNG_LIMIT)) {
            throw new IOException(error);
        }
        boolean png = ByteBuffer.wrap(bytes).getLong() == SIGNATURE;
        if (png) {
            checkChunks(bytes, background);
        } else if (!background || bytes[0] != (byte) 0xff || bytes[1] != (byte) 0xd8) {
            throw new IOException(error);
        }
        var readers = ImageIO.getImageReadersByFormatName(png ? "png" : "jpeg");
        if (!readers.hasNext()) throw new IOException(error);
        ImageReader reader = readers.next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(input, true, true);
            int width = reader.getWidth(0), height = reader.getHeight(0);
            checkSize(width, height, background);
            // Bound the preview texture even for a normal 4K photograph.
            ImageReadParam param = reader.getDefaultReadParam();
            int step = Math.ceilDiv(Math.max(width, height), SIDE);
            param.setSourceSubsampling(step, step, 0, 0);
            BufferedImage image = reader.read(0, param);
            if (image == null || image.getWidth() != Math.ceilDiv(width, step)
                    || image.getHeight() != Math.ceilDiv(height, step)) throw new IOException(error);
            return image;
        } finally {
            reader.dispose();
        }
    }

    private static void checkSize(int width, int height, boolean background) throws IOException {
        int max = background ? 8192 : SIDE;
        if (width <= 0 || height <= 0 || width > max || height > max || (long) width * height > 32L * 1024 * 1024) {
            throw new IOException(background ? BACKGROUND_ERROR : PNG_ERROR);
        }
    }

    // ImageIO may return a partial image after an absent IEND or invalid chunk checksum.
    private static void checkChunks(byte[] bytes, boolean background) throws IOException {
        ByteBuffer data = ByteBuffer.wrap(bytes);
        data.position(8);
        CRC32 crc = new CRC32();
        boolean pixels = false;
        while (data.remaining() >= 12) {
            int length = data.getInt();
            int offset = data.position();
            int type = data.getInt();
            if (length < 0 || length > data.remaining() - 4) break;
            crc.reset();
            crc.update(bytes, offset, length + 4);
            if ((int) crc.getValue() != data.getInt(offset + length + 4)) break;
            if (type == 0x49484452) { // IHDR
                if (offset != 12 || length != 13) break;
                checkSize(data.getInt(offset + 4), data.getInt(offset + 8), background);
            } else if (offset == 12) {
                break;
            } else if (type == 0x49444154) { // IDAT
                pixels |= length > 0;
            } else if (type == 0x49454e44) { // IEND
                if (pixels && length == 0 && data.remaining() == 4) return;
                break;
            }
            data.position(offset + length + 8);
        }
        throw new IOException("Повреждён PNG");
    }

    record Pixels(int width, int height, int[] abgr) {}

    static Pixels pixels(BufferedImage image, boolean tint) {
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            // Canvas source-in tint: use unmodified alpha, irrespective of the source RGB.
            pixels[i] = tint ? c | 0x00ffffff : (c & 0xff00ff00) | ((c & 255) << 16) | ((c >>> 16) & 255);
        }
        return new Pixels(width, height, pixels);
    }
}
