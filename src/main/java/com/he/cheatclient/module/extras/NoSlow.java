package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ModeSetting;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;

/** Keeps full movement speed while eating, drinking or blocking. */
public class NoSlow extends Module {
    public static NoSlow INSTANCE;

    private final ModeSetting mode = add(new ModeSetting("Mode", "Consumables", "Consumables", "All"));

    public NoSlow() {
        super("NoSlow", "No slowdown while using an item", Category.MOVEMENT);
        INSTANCE = this;
    }

    public static boolean appliesTo(ClientPlayerEntity player) {
        if (INSTANCE == null || !INSTANCE.isEnabled()) {
            return false;
        }
        if (INSTANCE.mode.is("All")) {
            return true;
        }
        return player.getActiveItem().get(DataComponentTypes.CONSUMABLE) != null;
    }
}
