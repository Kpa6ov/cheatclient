package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.MaceItem;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public class MaceKiller extends Module {
    public static MaceKiller INSTANCE;

    /** Vanilla entity reach, with a margin for the server's tick; 3.0 flags as Reach. */
    private static final double REACH = 2.95;
    /** Vanilla smash threshold: above this fall the server already sees a real smash. */
    private static final double SMASH_FALL = 1.5;

    private final ModeSetting mode = add(new ModeSetting("Mode", "Legit", "Legit", "Force"));
    private final NumberSetting minFall = add(new NumberSetting("MinFall", 2.0, 1.5, 10.0, 0.5));
    private final NumberSetting spoofFall = add(new NumberSetting("SpoofFall", 10.0, 1.5, 40.0, 0.5));
    private final BoolSetting autoSwitch = add(new BoolSetting("AutoSwitch", true));
    private final BoolSetting pauseOnUse = add(new BoolSetting("PauseOnUse", true));
    private final BoolSetting players = add(new BoolSetting("Players", true));
    private final BoolSetting mobs = add(new BoolSetting("Mobs", false));

    public MaceKiller() {
        super("MaceKiller", "Mace smash from real or faked fall distance", Category.COMBAT);
        INSTANCE = this;
    }

    @Override
    public void onTickStart() {
        if (!mode.is("Legit")) {
            return;
        }
        if (mc.player == null || mc.world == null || mc.interactionManager == null
                || mc.currentScreen != null) {
            return;
        }
        ClientPlayerEntity player = mc.player;
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        if (pauseOnUse.get() && player.isUsingItem()) {
            return;
        }
        if (player.isOnGround() || player.fallDistance <= minFall.get()) {
            return;
        }
        LivingEntity target = targetInSight();
        if (target == null) {
            return;
        }
        int slot = maceSlot();
        if (slot < 0) {
            return;
        }
        if (slot != player.getInventory().getSelectedSlot()) {
            selectSlot(slot);
        }
        // Both ways the fall can end this tick: the landing takes the fall distance,
        // or the target drifts out of the reach of the next position.
        if (!willLandNextTick(player) && !leavesReachNextTick(target)) {
            return;
        }
        mc.interactionManager.attackEntity(player, target);
        player.swingHand(Hand.MAIN_HAND);
    }

    /** Runs before the attack packet; Force mode fakes the fall for any mace swing. */
    public static void onAttack(PlayerEntity player) {
        MaceKiller module = INSTANCE;
        if (module == null || !module.isEnabled() || player.isSpectator()
                || !(player instanceof ClientPlayerEntity client)) {
            return;
        }
        if (!module.mode.is("Force")) {
            return;
        }
        if (!(player.getMainHandStack().getItem() instanceof MaceItem)) {
            return;
        }
        if (player.fallDistance > SMASH_FALL) {
            return;
        }
        module.spoofFall(client, module.spoofFall.get());
    }

    /** Legit mode owns the mace hit while falling, so KillAura cannot spend it early. */
    public static boolean holdingMaceHit() {
        MaceKiller module = INSTANCE;
        if (module == null || !module.isEnabled() || !module.mode.is("Legit")) {
            return false;
        }
        ClientPlayerEntity player = module.mc.player;
        if (player == null || module.mc.world == null || module.mc.currentScreen != null
                || player.fallDistance <= 0.0) {
            return false;
        }
        if (module.pauseOnUse.get() && player.isUsingItem()) {
            return false;
        }
        return module.maceSlot() >= 0 && module.targetInSight() != null;
    }

    /** True when this tick's fall ends on a block, so the next tick has no fall left. */
    private boolean willLandNextTick(ClientPlayerEntity player) {
        Vec3d velocity = player.getVelocity();
        if (velocity.y >= 0.0 || player.isOnGround()) {
            return false;
        }
        // Gravity is applied after the move, so this overestimates the drop safely.
        double drop = velocity.y - 0.08;
        Box box = player.getBoundingBox();
        Box swept = new Box(box.minX, box.minY + drop, box.minZ,
                box.maxX, box.minY, box.maxZ);
        return !mc.world.isBlockSpaceEmpty(player, swept);
    }

    /** True when the next position would put the target outside the reach. */
    private boolean leavesReachNextTick(LivingEntity entity) {
        Vec3d eye = mc.player.getEyePos().add(nextMove(mc.player));
        Box box = entity.getBoundingBox().offset(nextMove(entity));
        return reach(eye, box) > REACH - 0.02;
    }

    private static Vec3d nextMove(Entity entity) {
        Vec3d velocity = entity.getVelocity();
        if (entity.isOnGround()) {
            return velocity;
        }
        return new Vec3d(velocity.x, velocity.y - 0.08, velocity.z);
    }

    private double reach(Vec3d eye, Box box) {
        double dx = Math.max(box.minX - eye.x, Math.max(0.0, eye.x - box.maxX));
        double dy = Math.max(box.minY - eye.y, Math.max(0.0, eye.y - box.maxY));
        double dz = Math.max(box.minZ - eye.z, Math.max(0.0, eye.z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * The server adds fall distance only from downward movement, and a drop from the
     * ground position is blocked by its collision. So it is moved up first, then back
     * down: the whole drop counts. A landed smash resets it; a miss costs fall damage.
     */
    private void spoofFall(ClientPlayerEntity player, double blocks) {
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        boolean collision = player.horizontalCollision;
        player.networkHandler.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                x, y + blocks, z, false, collision));
        player.networkHandler.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                x, y, z, false, collision));
    }

    private int maceSlot() {
        PlayerInventory inventory = mc.player.getInventory();
        int selected = inventory.getSelectedSlot();
        if (inventory.getStack(selected).getItem() instanceof MaceItem) {
            return selected;
        }
        if (!autoSwitch.get()) {
            return -1;
        }
        for (int slot = 0; slot < PlayerInventory.getHotbarSize(); slot++) {
            if (inventory.getStack(slot).getItem() instanceof MaceItem) {
                return slot;
            }
        }
        return -1;
    }

    private LivingEntity targetInSight() {
        float yaw = KillAura.sentYaw();
        if (Float.isNaN(yaw)) {
            return null;
        }
        Vec3d eye = mc.player.getEyePos();
        Vec3d end = eye.add(Vec3d.fromPolar(KillAura.sentPitch(), yaw).multiply(REACH + 1.0));
        Box area = mc.player.getBoundingBox().expand(REACH);
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity entity : mc.world.getEntitiesByClass(LivingEntity.class, area, this::isValid)) {
            if (reachTo(entity) > REACH) {
                continue;
            }
            if (entity.getBoundingBox().raycast(eye, end).isEmpty()) {
                continue;
            }
            if (!hasLineOfSight(entity)) {
                continue;
            }
            double distance = mc.player.squaredDistanceTo(entity);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entity;
            }
        }
        return best;
    }

    private boolean hasLineOfSight(LivingEntity entity) {
        Vec3d eye = mc.player.getEyePos();
        return mc.world.raycast(new RaycastContext(eye, entity.getBoundingBox().getCenter(),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player))
                .getType() == HitResult.Type.MISS;
    }

    private double reachTo(LivingEntity entity) {
        return reach(mc.player.getEyePos(), entity.getBoundingBox());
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

    /** Only the inventory slot: the attack packet syncs it, a manual packet duplicates it. */
    private void selectSlot(int slot) {
        mc.player.getInventory().setSelectedSlot(slot);
    }
}
