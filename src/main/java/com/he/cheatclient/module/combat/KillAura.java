package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import com.he.cheatclient.util.AttackTimer;
import com.he.cheatclient.util.RotationUtil;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class KillAura extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "Normal", "Normal", "Legit"));
    private final ModeSetting profile = add(new ModeSetting("Profile", "None", "None", "Vulcan", "Grim", "Polar", "Solar"));
    private final ModeSetting rotate = add(new ModeSetting("Rotate", "Smooth", "Smooth", "None"));
    private final NumberSetting turnSpeed = add(new NumberSetting("TurnSpeed", 25, 5, 90, 5));
    private final NumberSetting range = add(new NumberSetting("Range", 3.0, 2.0, 6.0, 0.1));
    private final NumberSetting fov = add(new NumberSetting("FOV", 360, 0, 360, 5));
    private final NumberSetting cps = add(new NumberSetting("CPS", 8, 1, 20, 0.5));
    private final BoolSetting oldDelay = add(new BoolSetting("Old Delay", false));
    private final NumberSetting hitChance = add(new NumberSetting("HitChance", 100, 0, 100, 1));
    private final NumberSetting reaction = add(new NumberSetting("Reaction", 120, 0, 500, 10));
    private final NumberSetting rhythm = add(new NumberSetting("Rhythm", 30, 0, 60, 5));
    private final ModeSetting sort = add(new ModeSetting("Sort", "Distance", "Distance", "Health", "Angle"));
    private final BoolSetting shieldBreak = add(new BoolSetting("ShieldBreak", true));
    private final BoolSetting pauseOnUse = add(new BoolSetting("PauseOnUse", true));
    private final BoolSetting players = add(new BoolSetting("Players", true));
    private final BoolSetting mobs = add(new BoolSetting("Mobs", false));

    private LivingEntity target;
    private long lockUntil;
    private float appliedYaw = Float.NaN;
    private float appliedPitch = Float.NaN;
    private int rotateTicks;
    private final AttackTimer attackTimer = new AttackTimer();

    // Rotation the server actually knows: vanilla sends it with its own movement
    // packet, so a killaura must aim with these values, not the just-set camera.
    private static volatile float sentYaw = Float.NaN;
    private static volatile float sentPitch;

    public static void onLookSent(float yaw, float pitch) {
        sentYaw = yaw;
        sentPitch = pitch;
    }

    public static float sentYaw() {
        return sentYaw;
    }

    public static float sentPitch() {
        return sentPitch;
    }

    public KillAura() {
        super("KillAura", "Attacks nearby entities", Category.COMBAT);
    }

    /** Before the movement packet: Vulcan's Kill Aura A flags attacks sent after it. */
    @Override
    public void onTickStart() {
        if (mc.player == null || mc.world == null || mc.currentScreen != null) {
            target = null;
            attackTimer.reset();
            return;
        }
        if (!mc.player.isAlive() || mc.player.isSpectator()) {
            target = null;
            attackTimer.reset();
            return;
        }
        if (pauseOnUse.get() && mc.player.isUsingItem()) {
            target = null;
            attackTimer.reset();
            return;
        }

        target = findTarget();
        if (target == null) {
            attackTimer.ready(null, System.currentTimeMillis(), 0, false);
            return;
        }
        if (!profile.is("None") && !hasLineOfSight(target)) {
            attackTimer.ready(null, System.currentTimeMillis(), 0, false);
            return;
        }
        rotateToward(target);
        attackIfReady();
    }

    private void attackIfReady() {
        long now = System.currentTimeMillis();
        LivingEntity entity = target;
        if (entity == null || mc.player == null || mc.world == null || mc.currentScreen != null) {
            return;
        }
        if (pauseOnUse.get() && mc.player.isUsingItem()) {
            attackTimer.reset();
            return;
        }
        // Legit mace timing needs the last tick of the fall; a normal aura swing spends it early.
        if (MaceKiller.holdingMaceHit()) {
            return;
        }
        long reactionDelay = Math.round(reaction.get()
                * (0.7 + ThreadLocalRandom.current().nextDouble() * 0.6));
        if (!attackTimer.ready(canAttack(entity) ? entity : null, now, reactionDelay,
                oldDelay.get() || mc.player.getAttackCooldownProgress(0.5f) >= 1.0f)) {
            return;
        }

        if (ThreadLocalRandom.current().nextInt(100) >= hitChance.get()) {
            attackTimer.schedule(now, interval());
            return;
        }

        attack(entity);
        attackTimer.schedule(now, interval());
    }

    @Override
    public void onDisable() {
        target = null;
        appliedYaw = Float.NaN;
        appliedPitch = Float.NaN;
        attackTimer.reset();
    }

    private boolean canAttack(LivingEntity entity) {
        if (!isValid(entity) || reachTo(entity) > effectiveReach()) {
            return false;
        }
        if (Criticals.shouldWaitForFall(mc)) {
            return false;
        }
        if (!profile.is("None") && !hasLineOfSight(entity)) {
            return false;
        }
        if (mode.is("Legit") && !crosshairOn(entity)) {
            return false;
        }
        // Grim judges every attack against the look direction it received, so the
        // ray must be inside the box even in Normal mode with Rotate None.
        return lookingAt(entity);
    }

    private void rotateToward(LivingEntity entity) {
        if (rotate.is("None")) {
            return;
        }
        float currentYaw = mc.player.getYaw();
        float currentPitch = mc.player.getPitch();
        float[] angles = RotationUtil.angles(mc.player.getEyePos(), aimPoint(entity));
        float yawDiff = MathHelper.wrapDegrees(angles[0] - currentYaw);
        float pitchDiff = angles[1] - currentPitch;

        if (Math.abs(yawDiff) < 0.5f && Math.abs(pitchDiff) < 0.5f) {
            appliedYaw = currentYaw;
            appliedPitch = currentPitch;
            return;
        }

        // The player's own mouse step since the rotation we applied last tick.
        float mouseYaw = Float.isNaN(appliedYaw)
                ? 0.0f : MathHelper.wrapDegrees(currentYaw - appliedYaw);
        float mousePitch = Float.isNaN(appliedPitch) ? 0.0f : currentPitch - appliedPitch;

        float gcd = RotationUtil.gcd();
        rotateTicks++;
        // A constant speed reads as a robot and per-tick randomness reads as a twitch;
        // a slow wave keeps the turn uneven without shaking the camera.
        float limit = turnSpeed.get().floatValue()
                * (0.85f + 0.15f * MathHelper.sin(rotateTicks * 0.09f));
        float ease = 0.30f + 0.10f * MathHelper.sin(rotateTicks * 0.13f + 1.0f);
        float yawStep = MathHelper.clamp(yawDiff * ease, -limit, limit);
        float pitchStep = MathHelper.clamp(pitchDiff * ease, -limit, limit);

        // Aim assist, not takeover: help the hand while it moves toward the target,
        // add nothing on an axis it is pulling away from.
        if (mouseYaw != 0.0f && Math.signum(mouseYaw) != Math.signum(yawDiff)) {
            yawStep = 0.0f;
        }
        if (mousePitch != 0.0f && Math.signum(mousePitch) != Math.signum(pitchDiff)) {
            pitchStep = 0.0f;
        }

        // Never step past the target: an overshoot is what makes the head bounce.
        float yaw = currentYaw + RotationUtil.snapStep(
                Math.copySign(Math.min(Math.abs(yawStep), Math.abs(yawDiff)), yawStep), gcd);
        float pitch = MathHelper.clamp(currentPitch + RotationUtil.snapStep(
                Math.copySign(Math.min(Math.abs(pitchStep), Math.abs(pitchDiff)), pitchStep), gcd),
                -90.0f, 90.0f);
        mc.player.setYaw(yaw);
        mc.player.setPitch(pitch);
        appliedYaw = yaw;
        appliedPitch = pitch;
    }

    /** Fixed chest point: stable across ticks, and always inside the hitbox. */
    private Vec3d aimPoint(LivingEntity entity) {
        Box box = entity.getBoundingBox();
        return new Vec3d((box.minX + box.maxX) / 2.0, box.minY + (box.maxY - box.minY) * 0.65,
                (box.minZ + box.maxZ) / 2.0);
    }

    private boolean lookingAt(LivingEntity entity) {
        if (Float.isNaN(sentYaw)) {
            return false;
        }
        Vec3d eye = mc.player.getEyePos();
        Vec3d look = Vec3d.fromPolar(sentPitch, sentYaw);
        return entity.getBoundingBox()
                .raycast(eye, eye.add(look.multiply(effectiveReach() + 1.0)))
                .isPresent();
    }

    /** 1.8 has no attack cooldown, so CPS sets the pace there; 1.9+ already waits for the weapon. */
    private long interval() {
        if (!oldDelay.get()) {
            return 0L;
        }
        return TimerUtil.humanDelay(1000.0 / effectiveCps(), rhythm.get() / 100.0);
    }

    private void attack(LivingEntity entity) {
        int axe = shieldBreak.get() && profile.is("None") && entity.isBlocking() ? findAxeSlot() : -1;
        if (axe < 0) {
            hit(entity);
            return;
        }
        int previous = mc.player.getInventory().getSelectedSlot();
        selectSlot(axe);
        hit(entity);
        selectSlot(previous);
    }

    /** Vanilla order is interaction packet, then arm swing. */
    private void hit(LivingEntity entity) {
        Criticals.onAttack(profile.is("None"));
        mc.interactionManager.attackEntity(mc.player, entity);
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    /** An axe in the hotbar disables the target's shield for a few seconds. */
    private int findAxeSlot() {
        PlayerInventory inventory = mc.player.getInventory();
        for (int slot = 0; slot < PlayerInventory.getHotbarSize(); slot++) {
            if (Registries.ITEM.getId(inventory.getStack(slot).getItem()).getPath().endsWith("_axe")) {
                return slot;
            }
        }
        return -1;
    }

    /** Only the inventory slot: the attack packet syncs it, a manual packet duplicates it. */
    private void selectSlot(int slot) {
        mc.player.getInventory().setSelectedSlot(slot);
    }

    private double effectiveReach() {
        double reach = range.get();
        if (mode.is("Legit") || !profile.is("None")) {
            // Grim flags the first hit past 3.0; the margin covers the target moving
            // between the client's view and the server's tick.
            reach = Math.min(reach, 2.98);
        }
        return reach;
    }

    private double effectiveCps() {
        if (profile.is("None")) {
            return Math.max(1.0, cps.get());
        }
        return Math.max(1.0, Math.min(cps.get(), 10.0));
    }

    private boolean crosshairOn(LivingEntity entity) {
        return mc.crosshairTarget instanceof EntityHitResult hit && hit.getEntity() == entity;
    }

    private boolean hasLineOfSight(LivingEntity entity) {
        Vec3d eye = mc.player.getEyePos();
        return mc.world.raycast(new RaycastContext(eye, aimPoint(entity),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player))
                .getType() == HitResult.Type.MISS;
    }

    private double reachTo(LivingEntity entity) {
        Box box = entity.getBoundingBox();
        Vec3d eye = mc.player.getEyePos();
        double dx = Math.max(box.minX - eye.x, Math.max(0.0, eye.x - box.maxX));
        double dy = Math.max(box.minY - eye.y, Math.max(0.0, eye.y - box.maxY));
        double dz = Math.max(box.minZ - eye.z, Math.max(0.0, eye.z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Holds a target briefly so the aim does not flip between entities. */
    private LivingEntity findTarget() {
        long now = System.currentTimeMillis();
        if (fov.get() > 0.0 && target != null && now < lockUntil && target.isAlive()
                && isValid(target) && reachTo(target) <= effectiveReach()) {
            return target;
        }
        LivingEntity found = pickTarget();
        if (found != target) {
            target = found;
            lockUntil = now + 400L + ThreadLocalRandom.current().nextInt(400);
        }
        return found;
    }

    private LivingEntity pickTarget() {
        double reach = effectiveReach();
        if (fov.get() <= 0.0) {
            return mc.crosshairTarget instanceof EntityHitResult hit
                    && hit.getEntity() instanceof LivingEntity living
                    && isValid(living) && reachTo(living) <= reach ? living : null;
        }

        Box area = mc.player.getBoundingBox().expand(reach);
        List<LivingEntity> candidates = mc.world.getEntitiesByClass(LivingEntity.class, area, this::isValid)
                .stream()
                .filter(entity -> reachTo(entity) <= reach)
                .filter(entity -> angleTo(entity) <= fov.get())
                .toList();
        if (candidates.isEmpty()) {
            return null;
        }

        Comparator<LivingEntity> comparator = switch (sort.index()) {
            case 1 -> Comparator.comparingDouble(LivingEntity::getHealth);
            case 2 -> Comparator.comparingDouble(this::angleTo);
            default -> Comparator.comparingDouble(mc.player::distanceTo);
        };
        return candidates.stream().min(comparator).orElse(null);
    }

    private double angleTo(LivingEntity entity) {
        float[] angles = RotationUtil.angles(mc.player.getEyePos(), entity.getBoundingBox().getCenter());
        return Math.hypot(MathHelper.wrapDegrees(angles[0] - mc.player.getYaw()),
                angles[1] - mc.player.getPitch());
    }

    private boolean isValid(LivingEntity entity) {
        if (entity == mc.player || entity instanceof ArmorStandEntity || !entity.isAlive()) {
            return false;
        }
        if (entity instanceof PlayerEntity player) {
            return players.get() && !Friends.contains(player.getName().getString());
        }
        return mobs.get() && entity instanceof MobEntity;
    }
}
