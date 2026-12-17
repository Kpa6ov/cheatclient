package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.mixin.AbstractTextureAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

import static com.he.cheatclient.gui.statistics.CenterAnalyticsPlot.*;

/** One render-thread-owned atlas, not a texture per point or frame. Reuse its native storage. */
final class CenterAnalyticsAtlas implements AutoCloseable {
    private static int sequence;
    private final Identifier id = Identifier.of("cheatclient","statistics/charts_"+sequence++);
    private NativeImageBackedTexture texture;
    private int width, height;

    CenterAnalyticsPlot draw(CenterUi ui, CenterAnalyticsData data, int metric, boolean detailed, Colors colors) {
        float density = Math.clamp(ui.scale() * MinecraftClient.getInstance().getWindow().getScaleFactor(),.1f,2f);
        int targetW = Math.round(density * WIDTH), targetH = Math.round(density * HEIGHT);
        if (width != targetW || height != targetH || texture == null || texture.getImage() == null) {
            close();
            width = targetW;
            height = targetH;
        }
        if (plot == null || this.metric != metric || this.detailed != detailed || !colors.equals(palette)
                || !data.overall().equals(previous.overall()) || !data.buckets().equals(previous.buckets())) {
            var next = new CenterAnalyticsPlot(data,metric,detailed,colors);
            update(next.raster(width,height));
            plot = next;
            previous = data;
            this.metric = metric;
            this.detailed = detailed;
            palette = colors;
        }
        int x = ui.x(ui.x()), y = ui.y(ui.y());
        ui.context().drawTexture(RenderPipelines.GUI_TEXTURED,id,x,y,0f,0f,
                ui.x(ui.x()+WIDTH)-x,ui.y(ui.y()+HEIGHT)-y,width,height,width,height,0xffffffff);
        return plot;
    }

    private CenterAnalyticsData previous;
    private CenterAnalyticsPlot plot;
    private Colors palette;
    private int metric;
    private boolean detailed;

    private void update(BufferedImage image) {
        NativeImage pixels = texture != null ? texture.getImage()
                : new NativeImage(NativeImage.Format.RGBA,width,height,false);
        try {
            int[] argb = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            for (int y=0,k=0; y<height; y++)
                for (int x=0; x<width; x++) pixels.setColorArgb(x,y,argb[k++]);
            if (texture != null) {
                texture.upload();
                return;
            }
            texture = new NativeImageBackedTexture(() -> "statistics center",pixels);
            ((AbstractTextureAccessor)texture).cheatclient$setSampler(
                    RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            MinecraftClient.getInstance().getTextureManager().registerTexture(id,texture);
        } catch (RuntimeException | Error ex) {
            if (texture == null) pixels.close();
            else texture.close();
            texture = null;
            throw ex;
        }
    }

    @Override public void close() {
        if (texture != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        texture = null;
        plot = null;
        previous = null;
    }
}
