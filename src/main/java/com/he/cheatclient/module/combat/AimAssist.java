package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.AimUtil;
import com.he.cheatclient.util.Friends;
import com.he.cheatclient.util.RotationUtil;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public class AimAssist extends Module {
    private final NumberSetting fov = add(new NumberSetting("FOV", 35, 5, 180, 5));
    private final NumberSetting range = add(new NumberSetting("Range", 8, 1, 32, 1));
    private final NumberSetting speed = add(new NumberSetting("Speed", 0.12, 0.01, 0.5, 0.01));
    private final BoolSetting players = add(new BoolSetting("Players", true));
    private final BoolSetting mobs = add(new BoolSetting("Mobs", false));

    public AimAssist() {
        super("AimAssist", "Gently pulls the crosshair toward targets", Category.COMBAT);

        // With an active aura the target comes from KillAura, so the manual
        // target filters have no effect and should not clutter the card.
        fov.visibleWhen(this::manualTargeting);
        range.visibleWhen(this::manualTargeting);
        players.visibleWhen(this::manualTargeting);
        mobs.visibleWhen(this::manualTargeting);
    }

    private boolean manualTargeting() {
        return KillAura.INSTANCE == null || !KillAura.INSTANCE.isEnabled();
    }

    /**
     * Runs at tick start so the rotation is in the movement packet the server
     * receives; KillAura then attacks at the end of the same tick.
     */
    @Override
    public void onTickStart() {
        if (mc.player == null || mc.world == null || mc.currentScreen != null) {
            return;
        }
        LivingEntity target = findTarget();
        if (target == null) {
            return;
        }

        float[] angles = RotationUtil.angles(mc.player.getEyePos(),
                AimUtil.aimPoint(target, mc.player.getEyePos(), mc.player.getRotationVec(1.0f)));
        float yaw = RotationUtil.smooth(mc.player.getYaw(), angles[0], speed.get().floatValue());
        float pitch = RotationUtil.smooth(mc.player.getPitch(), angles[1], speed.get().floatValue());
        mc.player.setYaw(yaw);
        mc.player.setPitch(MathHelper.clamp(pitch, -90.0f, 90.0f));
    }

    private LivingEntity findTarget() {
        KillAura aura = KillAura.INSTANCE;
        if (aura != null && aura.isEnabled()) {
            // Aura owns target selection; AimAssist only carries the crosshair
            // to that target. Do not pull somewhere the aura will not attack.
            LivingEntity auraTarget = aura.currentTarget();
            return auraTarget != null && auraTarget.isAlive() && !auraTarget.isRemoved()
                    ? auraTarget
                    : null;
        }

        double maxAngle = fov.get();
        LivingEntity best = null;
        double bestAngle = maxAngle;

        for (LivingEntity entity : mc.world.getEntitiesByClass(LivingEntity.class,
                mc.player.getBoundingBox().expand(range.get()), this::isValid)) {
            if (mc.player.distanceTo(entity) > range.get()) {
                continue;
            }
            float[] angles = RotationUtil.angles(mc.player.getEyePos(), entity.getBoundingBox().getCenter());
            double angle = Math.hypot(
                    MathHelper.wrapDegrees(angles[0] - mc.player.getYaw()),
                    angles[1] - mc.player.getPitch());
            if (angle < bestAngle) {
                bestAngle = angle;
                best = entity;
            }
        }
        return best;
    }

    private boolean isValid(LivingEntity entity) {
        if (entity == mc.player || entity instanceof ArmorStandEntity || !entity.isAlive()) {
            return false;
        }
        if (entity instanceof PlayerEntity) {
            return players.get() && !entity.isSpectator()
                    && !Friends.contains(entity.getName().getString());
        }
        return mobs.get() && entity instanceof MobEntity;
    }
}
