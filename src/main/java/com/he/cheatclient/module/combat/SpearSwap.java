package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Hand;

/**
 * Spear swap: hit with any item, then switch to a spear. The lunge goes out on the
 * spear even though its own attack bar was never charged, because the cooldown was
 * already spent by the previous item.
 */
public class SpearSwap extends Module {
    private static SpearSwap INSTANCE;

    private final ModeSetting trigger = add(new ModeSetting("Trigger", "Attack", "Attack", "Use", "Both"));
    private final NumberSetting delay = add(new NumberSetting("Delay", 0, 0, 3, 1));
    private final BoolSetting restore = add(new BoolSetting("Restore Slot", true));
    private final NumberSetting restoreAfter = add(new NumberSetting("Restore After", 2, 1, 10, 1));

    private Entity pendingTarget;
    private int pendingTicks;
    private int restoreSlot = -1;
    private int restoreTicks;
    private boolean running;

    public SpearSwap() {
        super("SpearSwap", "Hits with a spear right after another weapon", Category.COMBAT);
        INSTANCE = this;
    }

    /** Called from the attack hook, after the hit has been sent with the current item. */
    public static void onAttack(PlayerEntity player, Entity target) {
        SpearSwap module = INSTANCE;
        if (module == null || !module.isEnabled() || module.running) {
            return;
        }
        if (player != net.minecraft.client.MinecraftClient.getInstance().player
                || !(target instanceof LivingEntity)) {
            return;
        }
        if (module.heldSpear()) {
            return;
        }
        if (module.spearSlot() < 0) {
            return;
        }
        module.pendingTarget = target;
        module.pendingTicks = module.delay.get().intValue();
    }

    @Override
    public void onTickStart() {
        if (mc.player == null || mc.world == null || mc.interactionManager == null) {
            return;
        }
        if (restoreSlot >= 0) {
            if (--restoreTicks <= 0) {
                mc.player.getInventory().setSelectedSlot(restoreSlot);
                restoreSlot = -1;
            }
        }
        if (pendingTarget == null) {
            return;
        }
        if (pendingTicks-- > 0) {
            return;
        }
        Entity target = pendingTarget;
        pendingTarget = null;
        if (!(target instanceof LivingEntity) || !target.isAlive()) {
            return;
        }
        int slot = spearSlot();
        if (slot < 0) {
            return;
        }
        int previous = mc.player.getInventory().getSelectedSlot();
        running = true;
        try {
            mc.player.getInventory().setSelectedSlot(slot);
            if (trigger.is("Attack") || trigger.is("Both")) {
                mc.interactionManager.attackEntity(mc.player, target);
            }
            if (trigger.is("Use") || trigger.is("Both")) {
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            }
            mc.player.swingHand(Hand.MAIN_HAND);
        } finally {
            running = false;
        }
        if (restore.get()) {
            restoreSlot = previous;
            restoreTicks = restoreAfter.get().intValue();
        }
    }

    @Override
    public void onDisable() {
        pendingTarget = null;
        restoreSlot = -1;
        running = false;
    }

    private boolean heldSpear() {
        ItemStack stack = mc.player.getMainHandStack();
        return !stack.isEmpty() && stack.isIn(ItemTags.SPEARS);
    }

    /** Hotbar slot holding a spear, or -1. */
    private int spearSlot() {
        var inventory = mc.player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isEmpty() && stack.isIn(ItemTags.SPEARS)) {
                return slot;
            }
        }
        return -1;
    }

}
