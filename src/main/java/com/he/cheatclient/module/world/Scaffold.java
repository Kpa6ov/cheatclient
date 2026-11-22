package com.he.cheatclient.module.world;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.PlayerUtil;
import com.he.cheatclient.util.RotationUtil;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public class Scaffold extends Module {
    private final NumberSetting delay = add(new NumberSetting("Delay", 55, 0, 250, 5));
    private final NumberSetting rotation = add(new NumberSetting("Rotation", 0.6, 0.1, 1.0, 0.05));
    private final ModeSetting mode = add(new ModeSetting("Mode", "Tower", "Tower", "Bridge"));

    private final TimerUtil timer = new TimerUtil();

    public Scaffold() {
        super("Scaffold", "Places blocks under and ahead of you", Category.WORLD);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) {
            return;
        }
        if (!timer.hasElapsed(TimerUtil.jitter(delay.get(), 0.2))) {
            return;
        }

        BlockPos target = mc.player.getBlockPos().down();
        if (mode.is("Bridge")) {
            Vec3d velocity = mc.player.getVelocity();
            if (velocity.horizontalLength() > 0.05) {
                Direction direction;
                if (Math.abs(velocity.x) > Math.abs(velocity.z)) {
                    direction = velocity.x > 0 ? Direction.EAST : Direction.WEST;
                } else {
                    direction = velocity.z > 0 ? Direction.SOUTH : Direction.NORTH;
                }
                target = target.offset(direction);
            }
        }

        if (!mc.world.getBlockState(target).isAir()) {
            return;
        }
        BlockPos support = target.down();
        if (mc.world.getBlockState(support).isAir()) {
            return;
        }

        int slot = PlayerUtil.findHotbarBlockSlot();
        if (slot < 0) {
            return;
        }

        int previous = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(slot);

        Vec3d center = Vec3d.ofCenter(support);
        float[] angles = RotationUtil.angles(mc.player.getEyePos(), center);
        mc.player.setYaw(RotationUtil.smooth(mc.player.getYaw(), angles[0], rotation.get().floatValue()));
        mc.player.setPitch(RotationUtil.smooth(mc.player.getPitch(), angles[1], rotation.get().floatValue()));

        mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, new BlockHitResult(center, Direction.UP, support, false));
        mc.player.swingHand(Hand.MAIN_HAND);

        mc.player.getInventory().setSelectedSlot(previous);
    }
}
