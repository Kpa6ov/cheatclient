package com.he.cheatclient.module.world;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.util.PlayerUtil;
import net.minecraft.block.BlockState;
import net.minecraft.util.hit.BlockHitResult;

public class AutoTool extends Module {
    public AutoTool() {
        super("AutoTool", "Selects the best tool for the targeted block", Category.WORLD);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null || !mc.options.attackKey.isPressed()) {
            return;
        }
        if (!(mc.crosshairTarget instanceof BlockHitResult hit)) {
            return;
        }
        BlockState state = mc.world.getBlockState(hit.getBlockPos());
        int slot = PlayerUtil.bestToolSlot(state);
        if (slot >= 0 && slot != mc.player.getInventory().getSelectedSlot()) {
            mc.player.getInventory().setSelectedSlot(slot);
        }
    }
}
