package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.HudStats;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.texture.SpriteContents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ConsumableComponent;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.HungerManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.consume.ApplyEffectsConsumeEffect;
import net.minecraft.item.consume.ConsumeEffect;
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
 * AppleSkin-style saturation readout plus held-food previews on top of the vanilla
 * hunger and health rows.
 *
 * <p><b>Vanilla order.</b> The vanilla hunger row numbers its ten 9x9 icons from the
 * right edge inwards: icon {@code 0} is the right-most one, and the food level fills
 * the row from the right to the left. The gold saturation readout follows exactly the
 * same order — saturation point {@code p} belongs to icon {@code p / 2} counted from
 * the right — so the gold grows from the right edge leftwards just like the hunger
 * icons do.
 *
 * <p><b>Partial icons.</b> A partially saturated icon is filled from its outer edge —
 * the edge that faces the already saturated neighbours to the right — and the cut is a
 * straight vertical column, so the gold of the partial icon and the gold of the fully
 * saturated icon to its right meet with no gap and no doubled pixel. The same helper
 * is used for the previews, which makes the flashing preview continue the current
 * bar with exactly the same seam.
 *
 * <p><b>Rendering.</b> A vanilla hunger icon is two layered sprites — {@code hud/food_empty}
 * (dark silhouette) is drawn first and {@code hud/food_full} is painted on top — so a
 * plain rectangle behind or a tinted sprite would not read as gold. The gold is
 * therefore painted from the sprite's own alpha mask read out of the GUI atlas:
 * <ul>
 *   <li>a soft halo is grown one and two pixels outward from the icon silhouette and
 *       drawn at {@code HEAD}, under the vanilla row, so it only shows around each
 *       cutlet;</li>
 *   <li>a golden crust (the food sprite grown one pixel outward) plus a translucent
 *       gold wash over the meat are drawn at {@code TAIL}, over the vanilla icon.</li>
 * </ul>
 *
 * <p><b>Held-food previews.</b> While food that can actually be eaten right now is held
 * and {@link HudStats#saturationBarActive()} is on, three previews blink together with
 * the same phase:
 * <ul>
 *   <li>green ghost food icons on the hunger row for the food points the meal will
 *       restore ({@link FoodComponent#nutrition()}), starting at the current food
 *       level;</li>
 *   <li>gold ghost food icons for the saturation points it will restore, starting at
 *       the current saturation level — {@link FoodComponent#saturation()} already
 *       returns the final saturation points (the component builder stores
 *       {@code nutrition * saturationModifier * 2}), and the result is capped by the
 *       new food level;</li>
 *   <li>red ghost hearts on the health row for the health the meal will let the player
 *       regenerate — fast/slow natural regeneration simulated from the resulting food
 *       level and saturation (like AppleSkin estimates it), plus the health of the
 *       meal's own Regeneration effect (golden apple, golden carrot, ...).</li>
 * </ul>
 * No preview is drawn when nothing can be eaten: at a full hunger bar normal food
 * (steak, bread, carrot, ...) is not edible and shows nothing, while always-edible items
 * (golden apple, enchanted golden apple, chorus fruit, honey bottle, ...) still show
 * their saturation/health preview. A held item without a food component never shows a
 * preview.
 *
 * <p>The blink is a 600 ms sine between alpha {@code 0x40} and {@code 0x90}; the current
 * (non-preview) bars never blink.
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
    /** One icon owns two food points and two saturation points. */
    @Unique
    private static final float POINTS_PER_ICON = 2.0f;
    @Unique
    private static final int MAX_FOOD = 20;

    /** Gold #FFC24A with alpha: faint outer halo, golden crust, translucent meat wash. */
    @Unique
    private static final int HALO_SOFT_COLOR = 0x22FFC24A;
    @Unique
    private static final int HALO_CORE_COLOR = 0x5AFFC24A;
    @Unique
    private static final int CRUST_COLOR = 0xB4FFC24A;
    @Unique
    private static final int WASH_COLOR = 0x50FFC24A;

    /** Preview blink: ~600 ms sine between alpha 0x40 and 0x90. */
    @Unique
    private static final long PREVIEW_BLINK_PERIOD_MS = 600L;
    @Unique
    private static final int PREVIEW_ALPHA_MIN = 0x40;
    @Unique
    private static final int PREVIEW_ALPHA_MAX = 0x90;
    /** Preview colours without alpha: green/white hunger, gold saturation, red hearts. */
    @Unique
    private static final int HUNGER_PREVIEW_RGB = 0x8CFF8C;
    @Unique
    private static final int SATURATION_PREVIEW_RGB = 0xFFC24A;
    @Unique
    private static final int HEALTH_PREVIEW_RGB = 0xFF3B3B;

    /** Natural regeneration tuning (see HungerConstants / HungerManager#update). */
    @Unique
    private static final float REGEN_EXHAUSTION_PER_HITPOINT = 6.0f;
    @Unique
    private static final float MAX_EXHAUSTION = 4.0f;

    @Unique
    private static final Identifier FOOD_EMPTY = Identifier.ofVanilla("hud/food_empty");
    @Unique
    private static final Identifier FOOD_EMPTY_HUNGER = Identifier.ofVanilla("hud/food_empty_hunger");
    @Unique
    private static final Identifier FOOD_FULL = Identifier.ofVanilla("hud/food_full");
    @Unique
    private static final Identifier FOOD_FULL_HUNGER = Identifier.ofVanilla("hud/food_full_hunger");
    @Unique
    private static final Identifier HEART_FULL = Identifier.ofVanilla("hud/heart/full");

    @Unique
    private static final Map<Identifier, boolean[]> MASK_CACHE = new HashMap<>();
    @Unique
    private static final Map<Identifier, Sprite> MASK_SPRITES = new HashMap<>();

    /** Soft golden halo around each saturated icon; drawn under the vanilla row. */
    @Inject(method = "renderFood", at = @At("HEAD"), require = 0)
    private void cheatclient$saturationHalo(DrawContext context, PlayerEntity player, int top, int right,
                                            CallbackInfo info) {
        cheatclient$renderSaturation(context, player, top, right, true);
    }

    /** Golden crust + translucent wash on the saturated cutlets, then the food previews. */
    @Inject(method = "renderFood", at = @At("TAIL"), require = 0)
    private void cheatclient$saturationGold(DrawContext context, PlayerEntity player, int top, int right,
                                            CallbackInfo info) {
        cheatclient$renderSaturation(context, player, top, right, false);
        cheatclient$renderFoodPreview(context, player, top, right);
    }

    /** Red ghost hearts for the health the held food will let the player regenerate. */
    @Inject(method = "renderHealthBar", at = @At("TAIL"), require = 0)
    private void cheatclient$healthPreview(DrawContext context, PlayerEntity player, int x, int y, int lines,
                                           int regeneratingHeartIndex, float maxHealth, int lastHealth, int health,
                                           int absorption, boolean blinking, CallbackInfo info) {
        cheatclient$renderHealthPreview(context, player, x, y, maxHealth, absorption);
    }

    // ------------------------------------------------------------------
    // Saturation readout
    // ------------------------------------------------------------------

    @Unique
    private static void cheatclient$renderSaturation(DrawContext context, PlayerEntity player, int top, int right,
                                                     boolean halo) {
        if (!HudStats.saturationBarActive() || player == null) {
            return;
        }
        float saturation = player.getHungerManager().getSaturationLevel();
        if (saturation <= 0.0f) {
            return;
        }
        SpriteAtlasTexture atlas = cheatclient$guiAtlas();
        if (atlas == null) {
            return;
        }
        // Vanilla switches to the *_hunger sprites while the hunger effect is active.
        boolean hungerEffect = player.hasStatusEffect(StatusEffects.HUNGER);
        boolean[] emptyMask = cheatclient$maskOf(atlas, hungerEffect ? FOOD_EMPTY_HUNGER : FOOD_EMPTY);
        boolean[] fullMask = cheatclient$maskOf(atlas, hungerEffect ? FOOD_FULL_HUNGER : FOOD_FULL);
        if (emptyMask == null || fullMask == null) {
            return;
        }
        // Icons are numbered from the right: icon 0 is the right-most slot and owns
        // saturation points 0..2, icon 1 owns 2..4 and so on.
        for (int icon = 0; icon < ICON_COUNT; icon++) {
            float owned = Math.min(POINTS_PER_ICON, saturation - icon * POINTS_PER_ICON);
            if (owned <= 0.0f) {
                break;
            }
            int iconX = right - ICON_SIZE - icon * ICON_STEP;
            // Straight vertical cut: a partial icon is filled from its outer (right)
            // edge, so its gold meets the fully saturated neighbour without a gap.
            int minCol = cheatclient$filledFromRightMinCol(owned);
            if (halo) {
                cheatclient$drawRing(context, emptyMask, fullMask, iconX, top, minCol, 2, HALO_SOFT_COLOR);
                cheatclient$drawRing(context, emptyMask, fullMask, iconX, top, minCol, 1, HALO_CORE_COLOR);
            } else {
                cheatclient$drawRing(context, fullMask, fullMask, iconX, top, minCol, 1, CRUST_COLOR);
                cheatclient$fillMaskColumns(context, fullMask, iconX, top, minCol, ICON_SIZE - 1, WASH_COLOR);
            }
        }
    }

    // ------------------------------------------------------------------
    // Held-food previews
    // ------------------------------------------------------------------

    @Unique
    private static void cheatclient$renderFoodPreview(DrawContext context, PlayerEntity player, int top, int right) {
        if (!HudStats.saturationBarActive() || player == null) {
            return;
        }
        ItemStack held = cheatclient$heldFoodStack(player);
        FoodComponent food = cheatclient$foodOf(held);
        if (food == null) {
            return;
        }
        SpriteAtlasTexture atlas = cheatclient$guiAtlas();
        if (atlas == null) {
            return;
        }
        boolean hungerEffect = player.hasStatusEffect(StatusEffects.HUNGER);
        boolean[] fullMask = cheatclient$maskOf(atlas, hungerEffect ? FOOD_FULL_HUNGER : FOOD_FULL);
        if (fullMask == null) {
            return;
        }
        HungerManager hunger = player.getHungerManager();
        int foodLevel = hunger.getFoodLevel();
        float saturation = hunger.getSaturationLevel();
        int nutrition = food.nutrition();
        // FoodComponent#saturation() is already the final saturation amount in points:
        // the component builder stores HungerConstants.calculateSaturation(nutrition,
        // saturationModifier) == nutrition * saturationModifier * 2. The gain must not be
        // multiplied again; saturation still cannot exceed the new food level.
        float saturationGain = food.saturation();
        int newFoodLevel = Math.min(MAX_FOOD, foodLevel + nutrition);
        float newSaturation = Math.min(saturation + saturationGain, (float) newFoodLevel);

        int alpha = cheatclient$blinkAlpha();
        int gold = (alpha << 24) | SATURATION_PREVIEW_RGB;
        int green = (alpha << 24) | HUNGER_PREVIEW_RGB;

        // Restored saturation continues the gold readout...
        cheatclient$fillSegmentFromRight(context, fullMask, top, right, saturation, newSaturation, gold);
        // ...and restored hunger continues the food row, painted after the gold so the
        // green and the gold previews stay distinguishable while they overlap.
        cheatclient$fillSegmentFromRight(context, fullMask, top, right, foodLevel, newFoodLevel, green);
    }

    @Unique
    private static void cheatclient$renderHealthPreview(DrawContext context, PlayerEntity player, int left, int top,
                                                        float maxHealth, int absorption) {
        if (!HudStats.saturationBarActive() || player == null) {
            return;
        }
        // Ghost hearts are placed on the single first row only, like the vanilla HUD.
        if (maxHealth > MAX_FOOD || absorption > 0) {
            return;
        }
        ItemStack held = cheatclient$heldFoodStack(player);
        FoodComponent food = cheatclient$foodOf(held);
        if (food == null) {
            return;
        }
        HungerManager hunger = player.getHungerManager();
        if (player.hasStatusEffect(StatusEffects.POISON) || player.hasStatusEffect(StatusEffects.WITHER)
                || player.hasStatusEffect(StatusEffects.REGENERATION)) {
            return;
        }
        if (!player.canFoodHeal()) {
            return;
        }
        int nutrition = food.nutrition();
        int newFoodLevel = Math.min(MAX_FOOD, hunger.getFoodLevel() + nutrition);
        float newSaturation = Math.min(hunger.getSaturationLevel() + food.saturation(), (float) newFoodLevel);
        // Natural regeneration from the restored food/saturation, plus the health the
        // meal's own Regeneration effect will restore (golden apple, golden carrot, ...).
        float increment = cheatclient$estimateHealthIncrement(newFoodLevel, newSaturation)
                + cheatclient$foodRegenerationHealth(held);
        if (increment <= 0.0f) {
            return;
        }
        float currentHealth = player.getHealth();
        float modifiedHealth = Math.min(currentHealth + increment, maxHealth);
        if (modifiedHealth - currentHealth <= 0.0001f) {
            return;
        }
        SpriteAtlasTexture atlas = cheatclient$guiAtlas();
        if (atlas == null) {
            return;
        }
        boolean[] heartMask = cheatclient$maskOf(atlas, HEART_FULL);
        if (heartMask == null) {
            return;
        }
        int alpha = cheatclient$blinkAlpha();
        int red = (alpha << 24) | HEALTH_PREVIEW_RGB;
        cheatclient$fillSegmentFromLeft(context, heartMask, top, left, currentHealth, modifiedHealth, red);
    }

    /**
     * Held item that can be eaten right now (main hand first, then off hand), or
     * {@link ItemStack#EMPTY} when there is nothing edible. The previews are only drawn
     * for food that is actually edible: with a full hunger bar normal food cannot be
     * eaten and draws no preview at all, while always-edible items (golden apple,
     * enchanted golden apple, chorus fruit, honey bottle, ...) keep their preview.
     * Non-food items never produce a preview.
     */
    @Unique
    private static ItemStack cheatclient$heldFoodStack(PlayerEntity player) {
        ItemStack main = player.getMainHandStack();
        if (cheatclient$isEdibleFood(player, main)) {
            return main;
        }
        ItemStack off = player.getOffHandStack();
        if (cheatclient$isEdibleFood(player, off)) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    @Unique
    private static boolean cheatclient$isEdibleFood(PlayerEntity player, ItemStack stack) {
        FoodComponent food = cheatclient$foodOf(stack);
        return food != null && player.canConsume(food.canAlwaysEat());
    }

    @Unique
    private static FoodComponent cheatclient$foodOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return stack.get(DataComponentTypes.FOOD);
    }

    /**
     * Health the meal's own Regeneration effect will restore, e.g. golden apple grants
     * Regeneration II for 100 ticks. Vanilla applies one healing tick every
     * {@code 50 >> amplifier} ticks, so the restored health is
     * {@code floor(duration / (50 >> amplifier))} per effect, weighted by its probability.
     */
    @Unique
    private static float cheatclient$foodRegenerationHealth(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0.0f;
        }
        ConsumableComponent consumable = stack.get(DataComponentTypes.CONSUMABLE);
        if (consumable == null) {
            return 0.0f;
        }
        float health = 0.0f;
        for (ConsumeEffect consumeEffect : consumable.onConsumeEffects()) {
            if (!(consumeEffect instanceof ApplyEffectsConsumeEffect applyEffects)) {
                continue;
            }
            float probability = Math.max(0.0f, Math.min(1.0f, applyEffects.probability()));
            for (StatusEffectInstance instance : applyEffects.effects()) {
                if (!StatusEffects.REGENERATION.equals(instance.getEffectType())) {
                    continue;
                }
                int amplifier = instance.getAmplifier();
                int duration = instance.getDuration();
                health += (float) Math.floor(duration / Math.max(50 >> amplifier, 1)) * probability;
            }
        }
        return health;
    }

    // ------------------------------------------------------------------
    // Segment clipping
    // ------------------------------------------------------------------

    /**
     * Left-most icon column that belongs to a bar segment of {@code points} points that
     * fills the icon from its outer (right) edge. A full icon starts at column 0.
     */
    @Unique
    private static int cheatclient$filledFromRightMinCol(float points) {
        float clamped = Math.max(0.0f, Math.min(POINTS_PER_ICON, points));
        int width = Math.max(1, Math.round(ICON_SIZE * clamped / POINTS_PER_ICON));
        return Math.max(0, ICON_SIZE - width);
    }

    /**
     * Paints the part of the right-aligned hunger/saturation bar that lies inside one
     * icon, e.g. the ghost icons of a preview. {@code from}/{@code to} are bar points,
     * where the row fills from the right edge leftwards.
     */
    @Unique
    private static void cheatclient$fillSegmentFromRight(DrawContext context, boolean[] mask, int top, int right,
                                                         float from, float to, int color) {
        if (to - from <= 0.0001f) {
            return;
        }
        for (int icon = 0; icon < ICON_COUNT; icon++) {
            float iconLow = icon * POINTS_PER_ICON;
            float localFrom = Math.max(from, iconLow) - iconLow;
            float localTo = Math.min(to, iconLow + POINTS_PER_ICON) - iconLow;
            if (localTo - localFrom <= 0.0001f) {
                continue;
            }
            int minCol = cheatclient$filledFromRightMinCol(localTo);
            int maxCol = cheatclient$filledFromRightMinCol(localFrom) - 1;
            maxCol = Math.min(maxCol, ICON_SIZE - 1);
            if (maxCol < minCol) {
                continue;
            }
            int iconX = right - ICON_SIZE - icon * ICON_STEP;
            cheatclient$fillMaskColumns(context, mask, iconX, top, minCol, maxCol, color);
        }
    }

    /**
     * Paints the part of the left-aligned health bar that lies inside one heart, e.g.
     * the ghost hearts of the health preview.
     */
    @Unique
    private static void cheatclient$fillSegmentFromLeft(DrawContext context, boolean[] mask, int top, int left,
                                                        float from, float to, int color) {
        if (to - from <= 0.0001f) {
            return;
        }
        for (int icon = 0; icon < ICON_COUNT; icon++) {
            float iconLow = icon * POINTS_PER_ICON;
            float localFrom = Math.max(from, iconLow) - iconLow;
            float localTo = Math.min(to, iconLow + POINTS_PER_ICON) - iconLow;
            if (localTo - localFrom <= 0.0001f) {
                continue;
            }
            int minCol = Math.round(ICON_SIZE * localFrom / POINTS_PER_ICON);
            int maxCol = Math.round(ICON_SIZE * localTo / POINTS_PER_ICON) - 1;
            minCol = Math.max(0, minCol);
            maxCol = Math.min(maxCol, ICON_SIZE - 1);
            if (maxCol < minCol) {
                continue;
            }
            int iconX = left + icon * ICON_STEP;
            cheatclient$fillMaskColumns(context, mask, iconX, top, minCol, maxCol, color);
        }
    }

    // ------------------------------------------------------------------
    // Mask painting
    // ------------------------------------------------------------------

    /** Fills the opaque pixels of one 9x9 sprite mask inside an inclusive column range. */
    @Unique
    private static void cheatclient$fillMaskColumns(DrawContext context, boolean[] mask, int iconX, int iconY,
                                                    int minCol, int maxCol, int color) {
        int from = Math.max(0, minCol);
        int to = Math.min(ICON_SIZE - 1, maxCol);
        if (to < from) {
            return;
        }
        for (int row = 0; row < ICON_SIZE; row++) {
            int runStart = Integer.MIN_VALUE;
            for (int col = from; col <= to; col++) {
                if (cheatclient$isOpaque(mask, col, row)) {
                    if (runStart == Integer.MIN_VALUE) {
                        runStart = col;
                    }
                } else if (runStart != Integer.MIN_VALUE) {
                    context.fill(iconX + runStart, iconY + row, iconX + col, iconY + row + 1, color);
                    runStart = Integer.MIN_VALUE;
                }
            }
            if (runStart != Integer.MIN_VALUE) {
                context.fill(iconX + runStart, iconY + row, iconX + to + 1, iconY + row + 1, color);
            }
        }
    }

    /**
     * Paints every pixel at Chebyshev distance {@code radius} from the union of both
     * sprite silhouettes, skipping pixels left of {@code minCol}.
     */
    @Unique
    private static void cheatclient$drawRing(DrawContext context, boolean[] silhouetteA, boolean[] silhouetteB,
                                             int iconX, int iconY, int minCol, int radius, int color) {
        int min = -radius;
        int max = ICON_SIZE - 1 + radius;
        for (int row = min; row <= max; row++) {
            int runStart = Integer.MIN_VALUE;
            for (int col = min; col <= max; col++) {
                boolean inRing = col >= minCol
                        && !cheatclient$isOpaque(silhouetteA, silhouetteB, col, row)
                        && cheatclient$distanceToOpaque(silhouetteA, silhouetteB, col, row) == radius;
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
                context.fill(iconX + runStart, iconY + row, iconX + max + 1, iconY + row + 1, color);
            }
        }
    }

    /** Chebyshev distance from (col, row) to the closest opaque pixel (0 when inside). */
    @Unique
    private static int cheatclient$distanceToOpaque(boolean[] silhouetteA, boolean[] silhouetteB, int col, int row) {
        if (cheatclient$isOpaque(silhouetteA, silhouetteB, col, row)) {
            return 0;
        }
        int best = Integer.MAX_VALUE;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int distance = Math.max(Math.abs(dx), Math.abs(dy));
                if (distance != 0 && distance < best
                        && cheatclient$isOpaque(silhouetteA, silhouetteB, col + dx, row + dy)) {
                    best = distance;
                }
            }
        }
        return best;
    }

    @Unique
    private static boolean cheatclient$isOpaque(boolean[] silhouetteA, boolean[] silhouetteB, int col, int row) {
        return cheatclient$isOpaque(silhouetteA, col, row)
                || (silhouetteB != null && cheatclient$isOpaque(silhouetteB, col, row));
    }

    @Unique
    private static boolean cheatclient$isOpaque(boolean[] mask, int col, int row) {
        if (mask == null || col < 0 || col >= ICON_SIZE || row < 0 || row >= ICON_SIZE) {
            return false;
        }
        return mask[row * ICON_SIZE + col];
    }

    // ------------------------------------------------------------------
    // Shared helpers
    // ------------------------------------------------------------------

    /** Current blink alpha of the previews, 0x40..0x90 with a ~600 ms sine. */
    @Unique
    private static int cheatclient$blinkAlpha() {
        double phase = (System.currentTimeMillis() % PREVIEW_BLINK_PERIOD_MS) / (double) PREVIEW_BLINK_PERIOD_MS;
        double wave = 0.5 + 0.5 * Math.sin(phase * Math.PI * 2.0);
        return (int) Math.round(PREVIEW_ALPHA_MIN + (PREVIEW_ALPHA_MAX - PREVIEW_ALPHA_MIN) * wave);
    }

    /**
     * Estimates the health that natural regeneration will restore from a given food
     * level and saturation, simulating {@link HungerManager#update} the same way
     * AppleSkin does. Exhaustion is assumed to be zero, which is the common case for a
     * player who is about to eat.
     */
    @Unique
    private static float cheatclient$estimateHealthIncrement(int foodLevelIn, float saturationIn) {
        int foodLevel = foodLevelIn;
        float saturation = saturationIn;
        float exhaustion = 0.0f;
        float health = 0.0f;
        for (int guard = 0; guard < 512 && foodLevel >= 18; guard++) {
            while (exhaustion > MAX_EXHAUSTION) {
                exhaustion -= MAX_EXHAUSTION;
                if (saturation > 0.0f) {
                    saturation = Math.max(saturation - 1.0f, 0.0f);
                } else {
                    foodLevel -= 1;
                }
            }
            if (foodLevel >= 20 && Float.compare(saturation, Float.MIN_NORMAL) > 0) {
                // Fast regeneration: every 10 ticks min(saturation, 6) saturation is
                // converted into that many sixth of a heart and spent as exhaustion.
                float limitedSaturation = Math.min(saturation, REGEN_EXHAUSTION_PER_HITPOINT);
                float exhaustionUntilAboveMax = Math.nextUp(MAX_EXHAUSTION) - exhaustion;
                int iterations = Math.max(1, (int) Math.ceil(exhaustionUntilAboveMax / limitedSaturation));
                health += (limitedSaturation / REGEN_EXHAUSTION_PER_HITPOINT) * iterations;
                exhaustion += limitedSaturation * iterations;
            } else if (foodLevel >= 18) {
                // Slow regeneration (food level 18 or 19, or no saturation left).
                health += 1.0f;
                exhaustion += REGEN_EXHAUSTION_PER_HITPOINT;
            }
        }
        return health;
    }

    @Unique
    private static SpriteAtlasTexture cheatclient$guiAtlas() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return null;
        }
        return client.getAtlasManager().getAtlasTexture(Atlases.GUI);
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
