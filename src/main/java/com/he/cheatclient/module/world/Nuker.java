package com.he.cheatclient.module.world;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.block.BlockState;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class Nuker extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", 4.5, 3.0, 4.5, 0.1));
    private final NumberSetting delay = add(new NumberSetting("Delay", 80, 20, 400, 10));

    private final TimerUtil timer = new TimerUtil();

    public Nuker() {
        super("Nuker", "Breaks the block under your crosshair", Category.WORLD);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null || mc.interactionManager == null) {
            return;
        }
        if (!mc.options.attackKey.isPressed() || !(mc.crosshairTarget instanceof BlockHitResult hit)) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        Vec3d eye = mc.player.getEyePos();
        if (eye.distanceTo(Vec3d.ofCenter(pos)) > range.get()) {
            return;
        }
        BlockState state = mc.world.getBlockState(pos);
        if (state.isAir() || state.getHardness(mc.world, pos) < 0) {
            return;
        }
        if (!timer.hasElapsed(TimerUtil.jitter(delay.get(), 0.25))) {
            return;
        }

        mc.interactionManager.updateBlockBreakingProgress(pos, hit.getSide());
        mc.player.swingHand(Hand.MAIN_HAND);
    }
}
