package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.HudStats;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.texture.SpriteContents;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.HungerManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Atlases;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;

/**
 * AppleSkin-style saturation readout on the vanilla hunger row.
 *
 * <p>History: v2 filled a solid 9x9 gold cell behind every icon and read as a flat
 * yellow plate. A vanilla hunger icon is two layered sprites — {@code hud/food_empty}
 * (dark silhouette) is drawn first and {@code hud/food_full}/{@code hud/food_half} are
 * painted on top — so a block behind them becomes a rectangle, while a plain
 * {@code drawGuiTexture(..., color)} tint would only <em>multiply</em> the sprite's own
 * colours (dark meat would stay dark instead of turning gold).
 *
 * <p>v4 therefore paints gold from the sprite's own alpha mask read out of the GUI atlas,
 * never from a rectangle:
 * <ul>
 *   <li>a <b>soft halo</b> is grown two pixels outward from the whole icon silhouette
 *       (1 px translucent core + 1 px faint falloff) and drawn at {@code HEAD}, i.e.
 *       under the vanilla row, so it only shows around each cutlet;</li>
 *   <li>a <b>golden crust</b> — the food sprite made one pixel bigger and filled with
 *       gold — plus a <b>translucent gold wash</b> over the meat are drawn at
 *       {@code TAIL}, so the saturated cutlet is visibly golden while the vanilla meat
 *       still shows through the 31 % gold layer.</li>
 * </ul>
 *
 * <p>Because both layers follow the drumstick shape instead of a cell, the result is a
 * golden aura around every cutlet rather than a band: the dark {@code food_empty}
 * silhouette between two icons stays dark, and the grey gaps between cutlets stay
 * visible.
 *
 * <p>One icon owns two saturation points. Saturation is consumed from the left end
 * of the hunger row to the right: the first saturation point fills the left-most
 * cutlet, and the partially saturated cutlet keeps its left-hand part, so the gold
 * grows continuously from the left edge (the {@code food_half} sprite is the left
 * half of the meal). The vanilla hunger sprites themselves are still drawn from the
 * right edge, so the icon index used for the mask lookup is mirrored.
 */
@Mixin(InGameHud.class)
public class InGameHudFoodMixin {
    /** Vanilla hunger row: ten 9x9 icons, 8 px apart (they share one border column). */
    @Unique
    private static final int ICON_COUNT = 10;
    @Unique
    private static final int ICON_SIZE = 9;
    @Unique
    private static final int ICON_STEP = 8;
    @Unique
    private static final float SATURATION_PER_ICON = 2.0f;

    /** Gold #FFC24A with alpha: faint outer halo, golden crust, translucent meat wash. */
    @Unique
    private static final int HALO_SOFT_COLOR = 0x22FFC24A;
    @Unique
    private static final int HALO_CORE_COLOR = 0x5AFFC24A;
    @Unique
    private static final int CRUST_COLOR = 0xB4FFC24A;
    @Unique
    private static final int WASH_COLOR = 0x50FFC24A;

    @Unique
    private static final Identifier FOOD_EMPTY = Identifier.ofVanilla("hud/food_empty");
    @Unique
    private static final Identifier FOOD_EMPTY_HUNGER = Identifier.ofVanilla("hud/food_empty_hunger");
    @Unique
    private static final Identifier FOOD_FULL = Identifier.ofVanilla("hud/food_full");
    @Unique
    private static final Identifier FOOD_FULL_HUNGER = Identifier.ofVanilla("hud/food_full_hunger");
    @Unique
    private static final Identifier FOOD_HALF = Identifier.ofVanilla("hud/food_half");
    @Unique
    private static final Identifier FOOD_HALF_HUNGER = Identifier.ofVanilla("hud/food_half_hunger");

    /** Per-sprite 9x9 alpha masks, invalidated when the atlas reloads. */
    @Unique
    private static final Map<Identifier, boolean[]> MASK_CACHE = new HashMap<>();
    @Unique
    private static final Map<Identifier, Sprite> MASK_SPRITES = new HashMap<>();

    /** Soft golden halo around each saturated icon; drawn under the vanilla row. */
    @Inject(method = "renderFood", at = @At("HEAD"), require = 0)
    private void cheatclient$saturationHalo(DrawContext context, PlayerEntity player, int top, int right,
                                            CallbackInfo info) {
        cheatclient$render(context, player, top, right, false);
    }

    /** Golden crust + translucent wash on the saturated cutlet, over the vanilla icon. */
    @Inject(method = "renderFood", at = @At("TAIL"), require = 0)
    private void cheatclient$saturationGold(DrawContext context, PlayerEntity player, int top, int right,
                                            CallbackInfo info) {
        cheatclient$render(context, player, top, right, true);
    }

    @Unique
    private static void cheatclient$render(DrawContext context, PlayerEntity player, int top, int right,
                                           boolean onTop) {
        if (!HudStats.saturationBarActive() || player == null) {
            return;
        }
        HungerManager hunger = player.getHungerManager();
        float saturation = hunger.getSaturationLevel();
        if (saturation <= 0.0f) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return;
        }
        SpriteAtlasTexture atlas = client.getAtlasManager().getAtlasTexture(Atlases.GUI);
        if (atlas == null) {
            return;
        }
        // Vanilla switches to the *_hunger sprites while the hunger effect is active.
        boolean hungerEffect = player.hasStatusEffect(StatusEffects.HUNGER);
        boolean[] emptyMask = cheatclient$maskOf(atlas, hungerEffect ? FOOD_EMPTY_HUNGER : FOOD_EMPTY);
        if (emptyMask == null) {
            return;
        }
        int foodLevel = hunger.getFoodLevel();
        // Vanilla paints the hunger row from the right edge inwards; saturation fills
        // the same row from left to right, so icon 0 is the left-most slot.
        int rowLeft = right - ICON_SIZE - (ICON_COUNT - 1) * ICON_STEP;

        for (int icon = 0; icon < ICON_COUNT; icon++) {
            float owned = Math.min(SATURATION_PER_ICON, saturation - icon * SATURATION_PER_ICON);
            if (owned <= 0.0f) {
                break;
            }
            int iconX = rowLeft + icon * ICON_STEP;
            // The partially saturated icon keeps only its left-hand part, like food_half.
            int maxLocalX = owned >= SATURATION_PER_ICON
                    ? ICON_SIZE - 1
                    : Math.round(ICON_SIZE * owned / SATURATION_PER_ICON) - 1;
            if (maxLocalX < 0) {
                continue;
            }
            // The sprite at this screen slot is the vanilla icon counted from the right.
            int vanillaIcon = ICON_COUNT - 1 - icon;
            boolean[] foodMask = null;
            if (vanillaIcon * 2 + 1 < foodLevel) {
                foodMask = cheatclient$maskOf(atlas, hungerEffect ? FOOD_FULL_HUNGER : FOOD_FULL);
            } else if (vanillaIcon * 2 + 1 == foodLevel) {
                foodMask = cheatclient$maskOf(atlas, hungerEffect ? FOOD_HALF_HUNGER : FOOD_HALF);
            }
            if (onTop) {
                cheatclient$drawCrust(context, foodMask != null ? foodMask : emptyMask, iconX, top, maxLocalX);
                cheatclient$drawWash(context, foodMask, iconX, top, maxLocalX);
            } else {
                cheatclient$drawHalo(context, emptyMask, foodMask, iconX, top, maxLocalX);
            }
        }
    }

    /**
     * Soft gold aura: the union of the vanilla silhouette grown one and two pixels outward.
     * Drawn before the icons, so the icons themselves stay untouched and only the halo
     * around each cutlet remains visible.
     */
    @Unique
    private static void cheatclient$drawHalo(DrawContext context, boolean[] emptyMask, boolean[] foodMask,
                                             int iconX, int iconY, int maxLocalX) {
        cheatclient$drawRing(context, emptyMask, foodMask, true, iconX, iconY, maxLocalX, 2, HALO_SOFT_COLOR);
        cheatclient$drawRing(context, emptyMask, foodMask, true, iconX, iconY, maxLocalX, 1, HALO_CORE_COLOR);
    }

    /**
     * Golden crust: the meat sprite grown one pixel outward, i.e. the cutlet itself made
     * slightly bigger and filled with gold.
     */
    @Unique
    private static void cheatclient$drawCrust(DrawContext context, boolean[] mask, int iconX, int iconY,
                                              int maxLocalX) {
        cheatclient$drawRing(context, mask, mask, false, iconX, iconY, maxLocalX, 1, CRUST_COLOR);
    }

    /** Translucent gold over the meat, so the vanilla texture shows through. */
    @Unique
    private static void cheatclient$drawWash(DrawContext context, boolean[] foodMask, int iconX, int iconY,
                                             int maxLocalX) {
        if (foodMask == null) {
            return;
        }
        for (int row = 0; row < ICON_SIZE; row++) {
            int runStart = Integer.MIN_VALUE;
            for (int col = 0; col <= maxLocalX; col++) {
                if (cheatclient$isOpaque(foodMask, col, row)) {
                    if (runStart == Integer.MIN_VALUE) {
                        runStart = col;
                    }
                } else if (runStart != Integer.MIN_VALUE) {
                    context.fill(iconX + runStart, iconY + row, iconX + col, iconY + row + 1, WASH_COLOR);
                    runStart = Integer.MIN_VALUE;
                }
            }
            if (runStart != Integer.MIN_VALUE) {
                context.fill(iconX + runStart, iconY + row, iconX + maxLocalX + 1, iconY + row + 1, WASH_COLOR);
            }
        }
    }

    /**
     * Paints every pixel at Chebyshev distance {@code radius} from the mask.
     *
     * @param union when {@code true} both sprite masks define the silhouette, otherwise only
     *              {@code foodMask}
     * @param maxLocalX right-most sprite column that belongs to this icon's share of saturation
     */
    @Unique
    private static void cheatclient$drawRing(DrawContext context, boolean[] emptyMask, boolean[] foodMask,
                                             boolean union, int iconX, int iconY, int maxLocalX, int radius,
                                             int color) {
        for (int row = -radius; row < ICON_SIZE + radius; row++) {
            int runStart = Integer.MIN_VALUE;
            for (int col = -radius; col < ICON_SIZE + radius; col++) {
                boolean inRing = col <= maxLocalX
                        && !cheatclient$isOpaque(emptyMask, foodMask, union, col, row)
                        && cheatclient$distanceToOpaque(emptyMask, foodMask, union, col, row) == radius;
                if (inRing) {
                    if (runStart == Integer.MIN_VALUE) {
                        runStart = col;
                    }
                } else if (runStart != Integer.MIN_VALUE) {
                    context.fill(iconX + runStart, iconY + row, iconX + col, iconY + row + 1, color);
                    runStart = Integer.MIN_VALUE;
                }
            }
            if (runStart != Integer.MIN_VALUE) {
                context.fill(iconX + runStart, iconY + row, iconX + ICON_SIZE + radius, iconY + row + 1, color);
            }
        }
    }

    /** Chebyshev distance from (col, row) to the closest opaque pixel (0 when inside). */
    @Unique
    private static int cheatclient$distanceToOpaque(boolean[] emptyMask, boolean[] foodMask, boolean union,
                                                    int col, int row) {
        if (cheatclient$isOpaque(emptyMask, foodMask, union, col, row)) {
            return 0;
        }
        int best = Integer.MAX_VALUE;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int distance = Math.max(Math.abs(dx), Math.abs(dy));
                if (distance != 0 && distance < best
                        && cheatclient$isOpaque(emptyMask, foodMask, union, col + dx, row + dy)) {
                    best = distance;
                }
            }
        }
        return best;
    }

    @Unique
    private static boolean cheatclient$isOpaque(boolean[] emptyMask, boolean[] foodMask, boolean union,
                                                int col, int row) {
        if (col < 0 || col >= ICON_SIZE || row < 0 || row >= ICON_SIZE) {
            return false;
        }
        int index = row * ICON_SIZE + col;
        return union ? emptyMask[index] || (foodMask != null && foodMask[index]) : foodMask[index];
    }

    @Unique
    private static boolean cheatclient$isOpaque(boolean[] mask, int col, int row) {
        if (col < 0 || col >= ICON_SIZE || row < 0 || row >= ICON_SIZE) {
            return false;
        }
        return mask[row * ICON_SIZE + col];
    }

    /**
     * Alpha mask of one GUI sprite, resampled to the 9x9 icon grid. Cached per
     * identifier and recomputed when the atlas hands out a new {@link Sprite}
     * instance after a resource reload.
     */
    @Unique
    private static boolean[] cheatclient$maskOf(SpriteAtlasTexture atlas, Identifier id) {
        Sprite sprite = atlas.getSprite(id);
        if (sprite == null) {
            return null;
        }
        if (MASK_SPRITES.get(id) == sprite) {
            boolean[] cached = MASK_CACHE.get(id);
            if (cached != null) {
                return cached;
            }
        }
        SpriteContents contents = sprite.getContents();
        if (contents == null) {
            return null;
        }
        int width = Math.max(1, contents.getWidth());
        int height = Math.max(1, contents.getHeight());
        boolean[] mask = new boolean[ICON_SIZE * ICON_SIZE];
        for (int row = 0; row < ICON_SIZE; row++) {
            int sourceY = Math.min(height - 1, row * height / ICON_SIZE);
            for (int col = 0; col < ICON_SIZE; col++) {
                int sourceX = Math.min(width - 1, col * width / ICON_SIZE);
                mask[row * ICON_SIZE + col] = !contents.isPixelTransparent(0, sourceX, sourceY);
            }
        }
        MASK_CACHE.put(id, mask);
        MASK_SPRITES.put(id, sprite);
        return mask;
    }
}
