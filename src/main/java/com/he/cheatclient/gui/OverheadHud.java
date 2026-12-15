package com.he.cheatclient.gui;

import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.render.PlayerESP;
import com.he.cheatclient.util.Projection;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;

import java.util.List;

/** Single composition used by the game and by the inspector's synthetic sample. */
public final class OverheadHud {
    private static final double HEAD_GAP = 0.6;
    private static final int PLATE_GAP = 4;
    private static final int MIN_WORLD_WIDTH = 56, MIN_WORLD_HEIGHT = 30;
    // Reserve room for the vanilla name and its optional scoreboard line only in game.
    private static final int VANILLA_RESERVE = 26;
    // Vanilla label billboard adds 0.5 blocks, and an optional score row lifts
    // the nickname by roughly another 0.26. Reserve the top of the glyphs as well.
    private static final double VANILLA_LABEL_LIFT = 0.5;
    private static final double VANILLA_SCORE_LIFT = 9 * 1.15 * 0.025;
    private static final double VANILLA_EARS_LIFT = 10 * 0.025;

    private OverheadHud() {}

    public record Bounds(int centerX, int bottom, int width, int height, int itemBottom) {}

    static Bounds place(int centerX, int bottom, int left, int right, int itemWidth,
                        int plateWidth, int itemHeight, int plateHeight, float scale) {
        int width = Math.max(itemWidth, plateWidth);
        int halfLeft = width / 2;
        int halfRight = width - halfLeft;
        int min = left + halfLeft;
        int max = right - halfRight;
        int x = min > max ? (left + right) / 2 : Math.clamp(centerX, min, max);
        int gap = itemHeight > 0 && plateHeight > 0 ? Math.round(PLATE_GAP * scale) : 0;
        return new Bounds(x, bottom, width, itemHeight + plateHeight + gap, bottom - plateHeight - gap);
    }

    public static Bounds draw(DrawContext ctx, TextRenderer tr, int centerX, int bottom,
                              float scale, List<ItemStack> six, ItemPanel.Options opts,
                              Nameplate.Data tag, int opacity) {
        return draw(ctx, tr, centerX, bottom, scale, six, opts, tag, opacity,
                2, Math.max(2, ctx.getScaledWindowWidth() - 2));
    }

    /** Preview may supply a narrower horizontal viewport without changing font or spacing. */
    public static Bounds draw(DrawContext ctx, TextRenderer tr, int centerX, int bottom,
                              float scale, List<ItemStack> six, ItemPanel.Options opts,
                              Nameplate.Data tag, int opacity, int left, int right) {
        return drawImpl(ctx, tr, centerX, bottom, scale, six, opts, tag, opacity, left, right, false, false, false);
    }

    public static Bounds drawSample(DrawContext ctx, TextRenderer tr, int centerX, int bottom,
                                    float scale, List<ItemStack> six, ItemPanel.Options opts,
                                    Nameplate.Data tag, int opacity, boolean high) {
        return drawSample(ctx, tr, centerX, bottom, scale, six, opts, tag, opacity,
                2, Math.max(2, ctx.getScaledWindowWidth() - 2), high);
    }

    public static Bounds drawSample(DrawContext ctx, TextRenderer tr, int centerX, int bottom,
                                    float scale, List<ItemStack> six, ItemPanel.Options opts,
                                    Nameplate.Data tag, int opacity, int left, int right, boolean high) {
        return drawImpl(ctx, tr, centerX, bottom, scale, six, opts, tag, opacity, left, right, true, high, false);
    }

    public static Bounds drawSampleCentered(DrawContext ctx, TextRenderer tr, int centerX, int centerY,
                                            float scale, List<ItemStack> six, ItemPanel.Options opts,
                                            Nameplate.Data tag, int opacity, int left, int right,
                                            int maxHeight, boolean high) {
        if (!Float.isFinite(scale)) scale = 1f;
        scale = Math.clamp(scale, 0.25f, 1.5f);
        int room = Math.max(1, right - left);
        int resultHeight;
        for (int attempt = 0; ; attempt++) {
            var gear = opts == null || six == null ? null : ItemPanel.layoutSample(tr, six, opts, scale, high);
            var plate = tag == null ? null : Nameplate.layout(tr, tag, opacity, scale, 4096);
            var bounds = place(centerX, 0, left, right, gear == null ? 0 : gear.width(),
                    plate == null ? 0 : plate.width(), gear == null ? 0 : gear.height(),
                    plate == null ? 0 : plate.height(), scale);
            resultHeight = bounds.height;
            if (attempt == 2 || scale <= 0.25f || (bounds.width <= room && resultHeight <= maxHeight)) break;
            float fit = Math.min(room / (float) Math.max(1, bounds.width),
                    Math.max(1, maxHeight) / (float) Math.max(1, resultHeight));
            scale = Math.max(0.25f, scale * Math.min(fit, 0.98f));
        }
        return drawSample(ctx, tr, centerX, centerY + resultHeight / 2, scale, six, opts, tag, opacity, left, right, high);
    }

    private static Bounds drawImpl(DrawContext ctx, TextRenderer tr, int centerX, int bottom,
                                   float scale, List<ItemStack> six, ItemPanel.Options opts,
                                   Nameplate.Data tag, int opacity, int left, int right,
                                   boolean sample, boolean high, boolean keepOnScreen) {
        if (!Float.isFinite(scale)) scale = 1f;
        scale = Math.clamp(scale, sample ? 0.25f : 0.7f, 1.5f);
        int width = Math.max(1, right - left);
        var gear = opts == null || six == null ? null : sample
                ? ItemPanel.layoutSample(tr, six, opts, scale, high)
                : ItemPanel.layout(tr, six, opts, scale);
        var plate = tag == null ? null : Nameplate.layout(tr, tag, opacity, scale, width);
        var bounds = place(centerX, bottom, left, right, gear == null ? 0 : gear.width(),
                plate == null ? 0 : plate.width(), gear == null ? 0 : gear.height(),
                plate == null ? 0 : plate.height(), scale);
        if (keepOnScreen && bounds.height > 0 && bounds.bottom - bounds.height < 2) {
            bounds = place(centerX, Math.min(ctx.getScaledWindowHeight() - 2, bounds.height + 2),
                    left, right, gear == null ? 0 : gear.width(), plate == null ? 0 : plate.width(),
                    gear == null ? 0 : gear.height(), plate == null ? 0 : plate.height(), scale);
        }
        if (gear != null && gear.height() > 0) ItemPanel.draw(ctx, tr, gear, bounds.centerX, bounds.itemBottom);
        if (plate != null && plate.height() > 0) Nameplate.draw(ctx, tr, plate, bounds.centerX, bounds.bottom);
        return bounds;
    }

    private static boolean available(MinecraftClient client) {
        return client != null && client.world != null && client.player != null
                && client.options != null && !client.options.hudHidden && !HudEditor.isOpen();
    }

    private static float[] anchor(AbstractClientPlayerEntity player, float delta, int width, int height) {
        var p = Projection.project(player.getLerpedPos(delta).add(0.0, player.getHeight() + HEAD_GAP, 0.0));
        if (p == null || !Float.isFinite(p[0]) || !Float.isFinite(p[1])
                || p[0] < 0 || p[0] >= width || p[1] < 0 || p[1] >= height) return null;
        return p;
    }

    static int aboveVanilla(int overheadAnchor, float projectedTop) {
        return Math.min(overheadAnchor - VANILLA_RESERVE, (int) Math.floor(projectedTop) - PLATE_GAP);
    }

    private static float vanillaLabelTop(MinecraftClient client, AbstractClientPlayerEntity player, float delta) {
        boolean score = player.getEntityPos().squaredDistanceTo(client.gameRenderer.getCamera().getCameraPos()) < 100d
                && client.world.getScoreboard().getObjectiveForSlot(ScoreboardDisplaySlot.BELOW_NAME) != null;
        double lift = VANILLA_LABEL_LIFT + (score ? VANILLA_SCORE_LIFT : 0.0)
                + (player.hasExtraEars() ? VANILLA_EARS_LIFT : 0.0) + 0.025;
        var point = Projection.project(player.getLerpedPos(delta).add(0.0, player.getHeight() + lift, 0.0));
        return point == null ? Float.NaN : point[1];
    }

    public static boolean replacesVanilla(MinecraftClient client, Nametags tags,
                                          AbstractClientPlayerEntity player) {
        return available(client) && tags != null && tags.labelsPlayer(player)
                && client.getWindow().getScaledWidth() >= MIN_WORLD_WIDTH
                && client.getWindow().getScaledHeight() >= MIN_WORLD_HEIGHT
                && anchor(player, client.getRenderTickCounter().getTickProgress(false),
                        client.getWindow().getScaledWidth(), client.getWindow().getScaledHeight()) != null;
    }

    public static void renderWorld(DrawContext ctx, MinecraftClient client, PlayerESP esp, Nametags tags) {
        if (!available(client) || (esp == null || !esp.isEnabled()) && (tags == null || !tags.isEnabled())) return;
        int width = ctx.getScaledWindowWidth(), height = ctx.getScaledWindowHeight();
        if (width < MIN_WORLD_WIDTH || height < MIN_WORLD_HEIGHT) return;
        float delta = client.getRenderTickCounter().getTickProgress(false);
        float scale = esp == null ? 1f : (float) (esp.itemHudScale.get() / 100d);
        int opacity = tags == null ? 82 : (int) Math.round(tags.plateOpacity.get());
        ItemPanel.Options options = esp == null || !esp.isEnabled() ? null : esp.itemOptions();
        for (AbstractClientPlayerEntity player : client.world.getPlayers()) {
            boolean gear = options != null && esp.showsItemPanel(player);
            boolean plate = tags != null && tags.labelsPlayer(player);
            if (!gear && !plate) continue;
            float[] p = anchor(player, delta, width, height);
            if (p == null) continue;
            Nameplate.Data tag = plate ? tags.nameplate(player) : null;
            int y = Math.round(p[1]);
            if (tag == null) {
                float vanillaTop = vanillaLabelTop(client, player, delta);
                if (!Float.isFinite(vanillaTop)) continue;
                y = aboveVanilla(y, vanillaTop);
            }
            drawImpl(ctx, client.textRenderer, Math.round(p[0]), y, scale,
                    gear ? PlayerESP.equipment(player) : null, options, tag, opacity,
                    2, width - 2, false, false, tag != null);
        }
    }
}
