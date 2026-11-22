package com.he.cheatclient.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public final class RenderUtil {
    private RenderUtil() {
    }

    public static void fill(MatrixStack matrices, VertexConsumerProvider provider, Box box, int argb) {
        VertexConsumer consumer = provider.getBuffer(RenderLayers.debugFilledBox());
        MatrixStack.Entry entry = matrices.peek();
        float x0 = (float) box.minX;
        float y0 = (float) box.minY;
        float z0 = (float) box.minZ;
        float x1 = (float) box.maxX;
        float y1 = (float) box.maxY;
        float z1 = (float) box.maxZ;
        float red = ((argb >> 16) & 0xFF) / 255.0f;
        float green = ((argb >> 8) & 0xFF) / 255.0f;
        float blue = (argb & 0xFF) / 255.0f;
        float alpha = ((argb >> 24) & 0xFF) / 255.0f;

        quad(consumer, entry, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, red, green, blue, alpha);
        quad(consumer, entry, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, red, green, blue, alpha);
        quad(consumer, entry, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, red, green, blue, alpha);
        quad(consumer, entry, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, red, green, blue, alpha);
        quad(consumer, entry, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, red, green, blue, alpha);
        quad(consumer, entry, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, red, green, blue, alpha);
    }

    private static void quad(VertexConsumer consumer, MatrixStack.Entry entry,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float red, float green, float blue, float alpha) {
        consumer.vertex(entry, ax, ay, az).color(red, green, blue, alpha);
        consumer.vertex(entry, bx, by, bz).color(red, green, blue, alpha);
        consumer.vertex(entry, cx, cy, cz).color(red, green, blue, alpha);
        consumer.vertex(entry, dx, dy, dz).color(red, green, blue, alpha);
    }

    /**
     * Outlines are drawn as twelve thin boxes; the line render layer needs a
     * POSITION_COLOR_NORMAL format that the filled-box consumer does not write.
     */
    public static void outline(MatrixStack matrices, VertexConsumerProvider provider, Box box, int argb) {
        double x0 = box.minX;
        double y0 = box.minY;
        double z0 = box.minZ;
        double x1 = box.maxX;
        double y1 = box.maxY;
        double z1 = box.maxZ;
        double t = 0.012;

        fill(matrices, provider, new Box(x0, y0, z0, x1, y0 + t, z0 + t), argb);
        fill(matrices, provider, new Box(x0, y0, z1 - t, x1, y0 + t, z1), argb);
        fill(matrices, provider, new Box(x0, y1 - t, z0, x1, y1, z0 + t), argb);
        fill(matrices, provider, new Box(x0, y1 - t, z1 - t, x1, y1, z1), argb);

        fill(matrices, provider, new Box(x0, y0, z0, x0 + t, y1, z0 + t), argb);
        fill(matrices, provider, new Box(x1 - t, y0, z0, x1, y1, z0 + t), argb);
        fill(matrices, provider, new Box(x0, y0, z1 - t, x0 + t, y1, z1), argb);
        fill(matrices, provider, new Box(x1 - t, y0, z1 - t, x1, y1, z1), argb);

        fill(matrices, provider, new Box(x0, y0, z0, x0 + t, y0 + t, z1), argb);
        fill(matrices, provider, new Box(x1 - t, y0, z0, x1, y0 + t, z1), argb);
        fill(matrices, provider, new Box(x0, y1 - t, z0, x0 + t, y1, z1), argb);
        fill(matrices, provider, new Box(x1 - t, y1 - t, z0, x1, y1, z1), argb);
    }

    public static void line(MatrixStack matrices, VertexConsumerProvider provider, Vec3d from, Vec3d to, int argb) {
        double t = 0.01;
        Box box = new Box(
                Math.min(from.x, to.x) - t, Math.min(from.y, to.y) - t, Math.min(from.z, to.z) - t,
                Math.max(from.x, to.x) + t, Math.max(from.y, to.y) + t, Math.max(from.z, to.z) + t);
        fill(matrices, provider, box, argb);
    }

    public static void text(MatrixStack matrices, VertexConsumerProvider provider, String text,
                            Vec3d position, int argb, float scale) {
        MinecraftClient client = MinecraftClient.getInstance();
        TextRenderer textRenderer = client.textRenderer;

        matrices.push();
        matrices.translate(position.x, position.y, position.z);
        matrices.multiply(client.gameRenderer.getCamera().getRotation());
        matrices.scale(-scale, -scale, scale);
        float x = -textRenderer.getWidth(text) / 2.0f;
        textRenderer.draw(text, x, 0, argb, false, matrices.peek().getPositionMatrix(), provider,
                TextRenderer.TextLayerType.SEE_THROUGH, 0, 0xF000F0);
        matrices.pop();
    }

    public static int healthColor(float ratio) {
        float clamped = Math.max(0.0f, Math.min(1.0f, ratio));
        int red = (int) (255 * (1.0f - clamped));
        int green = (int) (255 * clamped);
        return 0xFF000000 | (red << 16) | (green << 8);
    }
}
