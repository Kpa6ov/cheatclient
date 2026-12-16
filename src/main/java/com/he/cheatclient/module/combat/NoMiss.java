package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.boss.dragon.EnderDragonPart;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

/** Filters the current manual hit only. Never searches, swings or changes the attack timer. */
public final class NoMiss extends Module {
    private final BoolSetting players = add(new BoolSetting("Players", true));
    private final BoolSetting hostileMobs = add(new BoolSetting("Hostile Mobs", true));
    private final BoolSetting passiveMobs = add(new BoolSetting("Passive Mobs", true));
    private final BoolSetting otherEntities = add(new BoolSetting("Other Entities", true));
    private final BoolSetting blockBreaking = add(new BoolSetting("Block Breaking", true));
    private final BoolSetting weaponOnly = add(new BoolSetting("Weapon Only", false));
    private final BoolSetting swingAnimation = add(new BoolSetting("Swing Animation", false));

    public NoMiss() {
        super("No Miss", "Предотвращает случайные удары по воздуху, если под прицелом нет подходящей цели",
                Category.COMBAT);
    }

    private boolean applies(MinecraftClient client) {
        return isEnabled() && client != null && client.currentScreen == null && client.getOverlay() == null
                && client.player != null && client.world != null && client.interactionManager != null
                && client.player.isAlive() && !client.player.isSpectator()
                && (!weaponOnly.get() || ManualAttackGate.isWeapon(client.player.getMainHandStack()));
    }

    public boolean shouldBlock(MinecraftClient client) {
        return applies(client) && rejects(target(client));
    }

    /** Held mining is a separate vanilla path. Never intercept release or a non-block hit. */
    public boolean blocksBlockBreaking(MinecraftClient client) {
        return !blockBreaking.get() && applies(client) && client.crosshairTarget != null
                && client.crosshairTarget.getType() == HitResult.Type.BLOCK;
    }

    public boolean wantsSwing() {
        return swingAnimation.get();
    }

    enum Target { MISS, BLOCK, PLAYER, HOSTILE, PASSIVE, OTHER }

    boolean rejects(Target target) {
        return switch (target) {
            case MISS -> true;
            case BLOCK -> !blockBreaking.get();
            case PLAYER -> !players.get();
            case HOSTILE -> !hostileMobs.get();
            case PASSIVE -> !passiveMobs.get();
            case OTHER -> !otherEntities.get();
        };
    }

    private static Target target(MinecraftClient client) {
        HitResult hit = client.crosshairTarget;
        // A miss can itself be a BlockHitResult. A stale hit on air falls through to MISS in vanilla.
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            var piercing = client.player.getMainHandStack().get(DataComponentTypes.PIERCING_WEAPON);
            // Vanilla dispatches thrusts before BLOCK: this click would attack rather than mine.
            if (piercing != null && !client.interactionManager.isFlyingLocked()) return Target.MISS;
            return client.world.getBlockState(block.getBlockPos()).isAir() ? Target.MISS : Target.BLOCK;
        }
        if (!(hit instanceof EntityHitResult entityHit)) return Target.MISS;
        Entity entity = entityHit.getEntity();
        if (entity == null || entity == client.player || entity.isRemoved()) return Target.MISS;
        // Dragon parts are not in the world's entity-by-id map. Check the owning mob, not a new target.
        if (entity instanceof EnderDragonPart part) entity = part.owner;
        if (!entity.isAlive() || entity.isRemoved() || entity.isSpectator() || entity.getEntityWorld() != client.world
                || client.world.getEntityById(entity.getId()) != entity) return Target.MISS;
        if (entity instanceof PlayerEntity) return Target.PLAYER;
        if (entity instanceof Monster) return Target.HOSTILE;
        if (entity instanceof MobEntity) return Target.PASSIVE;
        return Target.OTHER;
    }
}
