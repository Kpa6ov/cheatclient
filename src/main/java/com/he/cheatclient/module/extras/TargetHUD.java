package com.he.cheatclient.module.extras;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.RenderUtil;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.hit.EntityHitResult;

import java.util.Locale;

/** Compact panel with the current aura target or the entity under the crosshair. */
public class TargetHUD extends Module {
    private final BoolSetting health = add(new BoolSetting("Health", true));
    private final BoolSetting distance = add(new BoolSetting("Distance", true));
    private final BoolSetting heldItem = add(new BoolSetting("Held Item", true));
    private final ColorSetting color = add(new ColorSetting("Color", 0xFF6BD98A));
    private final NumberSetting offsetX = add(new NumberSetting("Offset X", 0, -300, 300, 1));
    private final NumberSetting offsetY = add(new NumberSetting("Offset Y", 0, -300, 300, 1));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", 92, 20, 100, 1));

    public TargetHUD() {
        super("TargetHUD", "Цель, здоровье, дистанция и предмет в руке", Category.RENDER);
    }

    public int offsetX() {
        return offsetX.get().intValue();
    }

    public int offsetY() {
        return offsetY.get().intValue();
    }

    public void setOffset(int x, int y) {
        offsetX.set((double) Math.max(-400, Math.min(400, x)));
        offsetY.set((double) Math.max(-400, Math.min(400, y)));
    }

    public int panelWidth() {
        return 146;
    }

    public int panelHeight() {
        return 46;
    }

    public void renderHud(DrawContext context) {
        if (mc.player == null) {
            return;
        }
        LivingEntity target = currentTarget();
        if (target == null || target == mc.player || !target.isAlive() || target.isRemoved()) {
            return;
        }

        String name = target.getName().getString();
        float hp = target.getHealth() + target.getAbsorptionAmount();
        float maxHp = Math.max(1.0f, target.getMaxHealth());
        String healthText = health.get() ? String.format(Locale.ROOT, "%.1f HP", hp) : "";
        String distanceText = distance.get()
                ? String.format(Locale.ROOT, "%.1fm", mc.player.distanceTo(target)) : "";
        String itemText = heldItem.get() && !target.getMainHandStack().isEmpty()
                ? target.getMainHandStack().getName().getString() : "";

        int nameWidth = UiFont.BODY.width(mc.textRenderer, name);
        int healthWidth = UiFont.SMALL_BOLD.width(mc.textRenderer, healthText);
        int distanceWidth = UiFont.SMALL.width(mc.textRenderer, distanceText);
        int itemWidth = UiFont.SMALL.width(mc.textRenderer, itemText);
        int rowWidth = nameWidth + (health.get() ? healthWidth + 10 : 0)
                + (distance.get() ? distanceWidth + 6 : 0);
        int width = Math.max(146, Math.max(rowWidth, itemWidth) + 18);
        int height = health.get() ? (itemText.isEmpty() ? 36 : 46) : (itemText.isEmpty() ? 26 : 36);
        int left = mc.getWindow().getScaledWidth() / 2 - width / 2 + offsetX.get().intValue();
        int top = mc.getWindow().getScaledHeight() / 2 + 42 + offsetY.get().intValue();
        int alpha = Math.round(255f * opacity.get().intValue() / 100f);

        Theme.rounded(context, left, top, width, height, 6, (alpha << 24) | 0x0B0C10);
        Theme.border(context, left, top, width, height, 6, 0x33FFFFFF);
        context.fill(left + 1, top + 1, left + 3, top + height - 1, color.get());

        int textY = top + 7;
        UiFont.BODY.drawShadow(context, mc.textRenderer, name, left + 9, textY, color.get());
        int right = left + width - 8;
        if (health.get()) {
            UiFont.SMALL_BOLD.drawRight(context, mc.textRenderer, healthText, right, textY + 1,
                    RenderUtil.healthColor(hp / maxHp));
            right -= healthWidth + 8;
        }
        if (distance.get()) {
            UiFont.SMALL.drawRight(context, mc.textRenderer, distanceText, right, textY + 1,
                    0xFF9A9DA6);
        }
        if (heldItem.get() && !target.getMainHandStack().isEmpty()) {
            context.drawItem(target.getMainHandStack(), left + 7, textY + 11);
        }

        if (health.get()) {
            int barLeft = left + 9;
            int barTop = top + height - 10;
            int barWidth = width - 18;
            context.fill(barLeft, barTop, barLeft + barWidth, barTop + 4, 0x30FFFFFF);
            int filled = Math.round(barWidth * Math.max(0.0f, Math.min(1.0f, hp / maxHp)));
            if (filled > 0) {
                context.fill(barLeft, barTop, barLeft + filled, barTop + 4,
                        RenderUtil.healthColor(hp / maxHp));
            }
        }
    }

    private LivingEntity currentTarget() {
        KillAura aura = CheatClient.MODULES.get(KillAura.class);
        if (aura != null && aura.isEnabled()) {
            LivingEntity target = aura.currentTarget();
            if (target != null && target.isAlive() && !target.isRemoved()) {
                return target;
            }
        }
        if (mc.crosshairTarget instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }
}
