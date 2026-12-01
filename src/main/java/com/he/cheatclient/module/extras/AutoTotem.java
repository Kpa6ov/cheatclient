package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.item.Items;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;

import java.util.OptionalInt;

/** Keeps a totem in the offhand through the player inventory handler. */
public class AutoTotem extends Module {
    private static final int OFFHAND_SWAP_BUTTON = 40;

    private final ModeSetting mode = add(new ModeSetting("Mode", "Health", "Health", "Always"));
    private final NumberSetting health = add(new NumberSetting("Health", 10, 1, 20, 0.5));
    private final NumberSetting delay = add(new NumberSetting("Delay", 120, 0, 1000, 10));

    private final TimerUtil timer = new TimerUtil();

    public AutoTotem() {
        super("AutoTotem", "Moves a totem of undying to the offhand", Category.COMBAT);
        health.visibleWhen(() -> mode.is("Health"));
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.interactionManager == null || mc.currentScreen != null
                || !mc.player.isAlive()) {
            return;
        }
        if (mc.player.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) {
            return;
        }
        if (mode.is("Health") && health() > health.get()) {
            return;
        }
        if (!timer.hasElapsed(delay.get().longValue())) {
            return;
        }

        int inventorySlot = findTotemSlot();
        if (inventorySlot < 0) {
            return;
        }

        PlayerScreenHandler handler = mc.player.playerScreenHandler;
        OptionalInt screenSlot = handler.getSlotIndex(mc.player.getInventory(), inventorySlot);
        if (screenSlot.isEmpty()) {
            return;
        }
        mc.interactionManager.clickSlot(handler.syncId, screenSlot.getAsInt(),
                OFFHAND_SWAP_BUTTON, SlotActionType.SWAP, mc.player);
    }

    private float health() {
        return mc.player.getHealth() + mc.player.getAbsorptionAmount();
    }

    private int findTotemSlot() {
        for (int slot = 0; slot < 36; slot++) {
            if (mc.player.getInventory().getStack(slot).isOf(Items.TOTEM_OF_UNDYING)) {
                return slot;
            }
        }
        return -1;
    }
}
