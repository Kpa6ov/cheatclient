package com.he.cheatclient.module.movement;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ModeSetting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class Jesus extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "Solid", "Solid", "Bobbing"));

    public Jesus() {
        super("Jesus", "Walk on liquids", Category.MOVEMENT);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) {
            return;
        }
        BlockPos below = mc.player.getBlockPos().down();
        boolean liquidBelow = !mc.world.getBlockState(below).getFluidState().isEmpty();
        if (!liquidBelow && !mc.player.isTouchingWater()) {
            return;
        }

        Vec3d velocity = mc.player.getVelocity();
        if (mode.is("Solid")) {
            mc.player.setVelocity(velocity.x, 0.08, velocity.z);
            mc.player.setOnGround(true);
        } else if (mc.player.isTouchingWater()) {
            mc.player.setVelocity(velocity.x, 0.12, velocity.z);
        }
    }
}
