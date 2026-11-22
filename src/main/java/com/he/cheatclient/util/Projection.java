package com.he.cheatclient.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

public final class Projection {
    /** Exact world-render FOV, written by GameRendererMixin. */
    public static float fov = 70.0f;

    private Projection() {
    }

    /** Returns {x, y} in scaled GUI pixels, or null when behind the camera or off screen. */
    public static float[] project(Vec3d position) {
        MinecraftClient client = MinecraftClient.getInstance();
        Camera camera = client.gameRenderer.getCamera();
        Vec3d relative = position.subtract(camera.getCameraPos());

        Matrix4f view = new Matrix4f().rotation(camera.getRotation().conjugate(new Quaternionf()));
        Matrix4f matrix = client.gameRenderer.getBasicProjectionMatrix(fov).mul(view);

        Vector4f clip = new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1.0f);
        matrix.transform(clip);
        if (clip.w <= 0.0f) {
            return null;
        }
        float x = clip.x / clip.w;
        float y = clip.y / clip.w;
        if (x < -1.1f || x > 1.1f || y < -1.1f || y > 1.1f) {
            return null;
        }
        return new float[]{
                (x * 0.5f + 0.5f) * client.getWindow().getScaledWidth(),
                (0.5f - y * 0.5f) * client.getWindow().getScaledHeight()
        };
    }
}
