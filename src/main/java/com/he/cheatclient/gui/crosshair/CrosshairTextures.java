package com.he.cheatclient.gui.crosshair;

import com.he.cheatclient.mixin.AbstractTextureAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.function.Supplier;

/** Render-thread ownership. Worker completions may publish only into their original slot. */
final class CrosshairTextures {
    interface Surface extends Executor {
        CrosshairImage upload(CrosshairAssets.Pixels pixels, boolean background);
        void destroy(CrosshairImage image);
        void alert(String message);
    }

    private record Request(String png, boolean tint) {
        boolean matches(CrosshairSettings value) {
            return value.integer("shape") == 8 && value.flag("tint") == tint && png.equals(value.text("png"));
        }
    }

    private final Surface surface;
    private final ScheduledThreadPoolExecutor worker;
    private volatile Request request;
    private Future<?> decoding;
    private CrosshairImage icon;
    private CrosshairImage background;
    private long backgroundVersion;
    private String error;
    private boolean dismissed;

    CrosshairTextures(Surface surface, ScheduledThreadPoolExecutor worker) {
        this.surface = surface;
        this.worker = worker;
    }

    void invalidateUnless(CrosshairSettings value) {
        if (request != null && !request.matches(value)) clearIcon();
    }

    CrosshairImage image(CrosshairSettings value) {
        invalidateUnless(value);
        if (value.integer("shape") != 8) return null;
        if (request == null) {
            Request wanted = new Request(value.text("png"), value.flag("tint"));
            request = wanted;
            decoding = worker.submit(() -> {
                try {
                    var pixels = CrosshairAssets.pixels(CrosshairAssets.fromDataUrl(wanted.png()), wanted.tint());
                    if (request == wanted) surface.execute(() -> {
                        if (request != wanted) return;
                        try {
                            icon = surface.upload(pixels, false);
                        } catch (RuntimeException uploadError) {
                            failed();
                        }
                    });
                } catch (IOException | RuntimeException decodeError) {
                    if (request == wanted) surface.execute(() -> {
                        if (request == wanted) failed();
                    });
                }
            });
        }
        return icon;
    }

    private void failed() {
        // Keep the failed request until a real change/reload. Never retry or toast every frame.
        dismissed = false;
        error = "PNG недоступен. Используется встроенный прицел";
        surface.alert(error);
    }

    String error() { return dismissed ? null : error; }
    boolean failedRequest() { return error != null; }
    void clearError() { dismissed = true; }
    CrosshairImage background() { return background; }

    CompletableFuture<CrosshairImage> replaceBackground(
            Supplier<CompletableFuture<CrosshairAssets.Pixels>> load) {
        long version = ++backgroundVersion;
        return load.get().thenApplyAsync(pixels -> {
            if (version != backgroundVersion) throw new CancellationException();
            CrosshairImage next;
            try {
                next = surface.upload(pixels, true);
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("Не удалось загрузить фон", ex);
            }
            if (background != null) surface.destroy(background);
            background = next;
            return next;
        }, surface);
    }

    void clearBackground() {
        backgroundVersion++;
        if (background != null) surface.destroy(background);
        background = null;
    }

    private void clearIcon() {
        request = null;
        error = null;
        if (decoding != null) decoding.cancel(false);
        decoding = null;
        if (icon != null) surface.destroy(icon);
        icon = null;
    }

    void clear() {
        clearIcon();
        clearBackground();
    }

    static final class MinecraftSurface implements Surface {
        private int sequence;

        @Override public void execute(Runnable task) {
            MinecraftClient.getInstance().execute(task);
        }

        @Override public CrosshairImage upload(CrosshairAssets.Pixels pixels, boolean background) {
            int length = Math.multiplyExact(pixels.width(), pixels.height());
            if (length != pixels.abgr().length) throw new IllegalArgumentException("Размер изображения");
            Identifier id = Identifier.of("cheatclient", "crosshair/asset_" + sequence++);
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, pixels.width(), pixels.height(), false);
            NativeImageBackedTexture texture = null;
            try {
                // Same ABGR ints as NativeImage.setColor, copied once instead of per-pixel render work.
                MemoryUtil.memIntBuffer(image.imageId(), length).put(pixels.abgr());
                texture = new NativeImageBackedTexture(() -> "cheatclient crosshair", image);
                ((AbstractTextureAccessor) texture).cheatclient$setSampler(
                        RenderSystem.getSamplerCache().get(background ? FilterMode.LINEAR : FilterMode.NEAREST));
                MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
                return new CrosshairImage(id, pixels.width(), pixels.height());
            } catch (RuntimeException | Error ex) {
                if (texture != null) texture.close();
                else image.close();
                throw ex;
            }
        }

        @Override public void destroy(CrosshairImage image) {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(image.texture());
        }

        @Override public void alert(String message) {
            MinecraftClient client = MinecraftClient.getInstance();
            client.getToastManager().add(SystemToast.create(client, new SystemToast.Type(6_000L),
                    Text.literal("Crosshair"), Text.literal(message)));
        }
    }
}
