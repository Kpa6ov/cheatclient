package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;

public class AutoClicker extends Module {
    private final NumberSetting cpsMin = add(new NumberSetting("CPSMin", 8, 1, 20, 0.5));
    private final NumberSetting cpsMax = add(new NumberSetting("CPSMax", 12, 1, 20, 0.5));

    private long nextAttack;

    public AutoClicker() {
        super("AutoClicker", "Clicks at a configurable rate", Category.COMBAT);
    }

    /** Tick start keeps the attack before the movement packet, as vanilla does. */
    @Override
    public void onTickStart() {
        if (mc.player == null || mc.world == null) {
            return;
        }
        if (!mc.options.attackKey.isPressed()) {
            return;
        }
        if (System.currentTimeMillis() < nextAttack) {
            return;
        }
        if (!(mc.crosshairTarget instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity living)) {
            return;
        }
        if (!living.isAlive() || living == mc.player) {
            return;
        }

        Criticals.onAttack(true);
        mc.interactionManager.attackEntity(mc.player, living);
        mc.player.swingHand(Hand.MAIN_HAND);

        double low = Math.min(cpsMin.get(), cpsMax.get());
        double high = Math.max(cpsMin.get(), cpsMax.get());
        double rate = low + Math.random() * (high - low);
        nextAttack = System.currentTimeMillis() + (long) (1000.0 / Math.max(0.1, rate));
    }

    /** Keeps vanilla from firing a second attack while we own the click rate. */
    public boolean ownsClick() {
        return mc.crosshairTarget instanceof EntityHitResult;
    }
}
