package com.he.cheatclient.module.extras;

import com.he.cheatclient.command.ChatCommands;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

/**
 * One middle click, three jobs: a block gives a wind charge, thin air gives a pearl,
 * a body gives either a friend (single) or the aura's priority target (double).
 */
public class MiddleClickPearl extends Module {
    private final BoolSetting onGround = add(new BoolSetting("On Ground", true));
    private final BoolSetting onAir = add(new BoolSetting("On Air", true));
    private final BoolSetting onEntity = add(new BoolSetting("On Entity", true));
    private final NumberSetting doubleClickMs = add(new NumberSetting("Double Click", 300, 100, 800, 25));
    private final NumberSetting delay = add(new NumberSetting("Delay", 300, 0, 2000, 10));

    private final TimerUtil timer = new TimerUtil();

    private int restoreSlot = -1;
    private int usedSlot = -1;
    private int restoreTicks;

    private LivingEntity pendingFriend;
    private long pendingFriendAt;

    public MiddleClickPearl() {
        super("MiddleClickPearl", "ПКМ колесом: ветряной заряд, пёрл или цель", Category.COMBAT);
    }

    /** Returns true when the click must not reach vanilla pick-block. */
    public boolean onMiddleClick() {
        if (mc.player == null || mc.interactionManager == null || mc.currentScreen != null) {
            return false;
        }
        if (!timer.hasElapsed(delay.get().longValue())) {
            return true;
        }
        HitResult hit = mc.crosshairTarget;
        if (onEntity.get() && hit instanceof EntityHitResult entityHit
                && entityHit.getEntity() instanceof LivingEntity living) {
            handleEntity(living);
            return true;
        }
        if (onGround.get() && hit instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
            return useItem(Items.WIND_CHARGE);
        }
        if (onAir.get() && (hit == null || hit.getType() == HitResult.Type.MISS)) {
            return useItem(Items.ENDER_PEARL);
        }
        return false;
    }

    /** First click marks a friend, a quick second click makes the entity the target. */
    private void handleEntity(LivingEntity entity) {
        long now = System.currentTimeMillis();
        if (pendingFriend == entity && now - pendingFriendAt < doubleClickMs.get().longValue()) {
            pendingFriend = null;
            KillAura.setForcedTarget(entity);
            ChatCommands.reply("Цель: " + entity.getName().getString());
            return;
        }
        if (entity instanceof PlayerEntity player) {
            String name = player.getName().getString();
            if (Friends.contains(name)) {
                Friends.remove(name);
                ChatCommands.reply("Убран из друзей: " + name);
                return;
            }
            pendingFriend = entity;
            pendingFriendAt = now;
        }
    }

    /** Uses the first stack of the given item from the hotbar, then restores the slot. */
    private boolean useItem(net.minecraft.item.Item item) {
        int slot = findSlot(item);
        if (slot < 0) {
            return false;
        }
        int previous = mc.player.getInventory().getSelectedSlot();
        if (slot != previous) {
            selectSlot(slot);
            restoreSlot = previous;
            usedSlot = slot;
            restoreTicks = 2;
        }
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        mc.player.swingHand(Hand.MAIN_HAND);
        return true;
    }

    @Override
    public void onTick() {
        if (pendingFriend != null
                && System.currentTimeMillis() - pendingFriendAt >= doubleClickMs.get().longValue()) {
            LivingEntity entity = pendingFriend;
            pendingFriend = null;
            if (entity instanceof PlayerEntity player && Friends.add(player.getName().getString())) {
                ChatCommands.reply("В друзьях: " + player.getName().getString());
            }
        }
        if (restoreTicks <= 0) {
            return;
        }
        if (--restoreTicks > 0) {
            return;
        }
        // The player may have switched slots manually; do not fight that choice.
        if (mc.player != null && mc.player.getInventory().getSelectedSlot() == usedSlot) {
            selectSlot(restoreSlot);
        }
        restoreSlot = -1;
        usedSlot = -1;
    }

    @Override
    public void onDisable() {
        if (restoreSlot >= 0 && mc.player != null
                && mc.player.getInventory().getSelectedSlot() == usedSlot) {
            selectSlot(restoreSlot);
        }
        restoreSlot = -1;
        usedSlot = -1;
        restoreTicks = 0;
        pendingFriend = null;
    }

    private int findSlot(net.minecraft.item.Item item) {
        for (int slot = 0; slot < 9; slot++) {
            if (mc.player.getInventory().getStack(slot).isOf(item)) {
                return slot;
            }
        }
        return -1;
    }

    private void selectSlot(int slot) {
        if (slot < 0) {
            return;
        }
        mc.player.getInventory().setSelectedSlot(slot);
        if (mc.getNetworkHandler() != null) {
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
        }
    }
}
