package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;

/** Middle click throws a pearl from the offhand or hotbar and restores the slot. */
public class MiddleClickPearl extends Module {
    private final NumberSetting delay = add(new NumberSetting("Delay", 300, 0, 2000, 10));

    private final TimerUtil timer = new TimerUtil();

    private int restoreSlot = -1;
    private int pearlSlot = -1;
    private int restoreTicks;

    public MiddleClickPearl() {
        super("MiddleClickPearl", "Throws an ender pearl on middle click", Category.COMBAT);
    }

    /** Returns true when the click must not reach vanilla pick-block. */
    public boolean onMiddleClick() {
        if (mc.player == null || mc.interactionManager == null || mc.currentScreen != null) {
            return false;
        }

        boolean offhand = mc.player.getOffHandStack().isOf(Items.ENDER_PEARL);
        int hotbar = offhand ? -1 : findPearlSlot();
        if (!offhand && hotbar < 0) {
            return false;
        }
        if (!timer.hasElapsed(delay.get().longValue())) {
            return true;
        }

        if (offhand) {
            mc.interactionManager.interactItem(mc.player, Hand.OFF_HAND);
            mc.player.swingHand(Hand.OFF_HAND);
            return true;
        }

        int previous = mc.player.getInventory().getSelectedSlot();
        if (hotbar != previous) {
            selectSlot(hotbar);
            restoreSlot = previous;
            pearlSlot = hotbar;
            restoreTicks = 2;
        }
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        mc.player.swingHand(Hand.MAIN_HAND);
        return true;
    }

    @Override
    public void onTick() {
        if (restoreTicks <= 0) {
            return;
        }
        if (--restoreTicks > 0) {
            return;
        }
        // The player may have switched slots manually; do not fight that choice.
        if (mc.player != null && mc.player.getInventory().getSelectedSlot() == pearlSlot) {
            selectSlot(restoreSlot);
        }
        restoreSlot = -1;
        pearlSlot = -1;
    }

    @Override
    public void onDisable() {
        if (restoreSlot >= 0 && mc.player != null
                && mc.player.getInventory().getSelectedSlot() == pearlSlot) {
            selectSlot(restoreSlot);
        }
        restoreSlot = -1;
        pearlSlot = -1;
        restoreTicks = 0;
    }

    private int findPearlSlot() {
        for (int slot = 0; slot < 9; slot++) {
            if (mc.player.getInventory().getStack(slot).isOf(Items.ENDER_PEARL)) {
                return slot;
            }
        }
        return -1;
    }

    private void selectSlot(int slot) {
        if (slot < 0) {
            return;
        }
        mc.player.getInventory().setSelectedSlot(slot);
        if (mc.getNetworkHandler() != null) {
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
        }
    }
}
