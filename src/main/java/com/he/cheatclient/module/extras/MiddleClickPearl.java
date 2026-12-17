package com.he.cheatclient.module.extras;

import com.he.cheatclient.command.ChatCommands;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.Util;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

public class MiddleClickPearl extends Module {
    private final BoolSetting onGround = add(new BoolSetting("On Ground", true));
    private final BoolSetting onAir = add(new BoolSetting("On Air", true));
    private final BoolSetting onEntity = add(new BoolSetting("On Entity", true));
    private final NumberSetting doubleClickMs = add(new NumberSetting("Double Click", 300, 100, 800, 25));
    private final NumberSetting delay = add(new NumberSetting("Delay", 300, 0, 2000, 10));

    private final MiddleClickGesture<PlayerEntity> gesture = new MiddleClickGesture<>();
    private ClientWorld world;
    private ClientPlayerEntity owner;
    private boolean itemUsed;
    private long lastItemUse;
    private int restoreSlot = -1, usedSlot = -1, restoreTicks;

    public MiddleClickPearl() {
        super("MiddleClick", "Колесо: ветряной заряд, пёрл, друг или цель", Category.COMBAT);
    }

    /** Returns true only for actions owned by this module, including a throttled item use. */
    public boolean onMiddleClick() {
        syncContext();
        PlayerEntity target = target();
        long now = Util.getMeasuringTimeMs();
        updateGesture(target, now, true);
        if (target != null) return true;
        if (!canClick()) return false;
        HitResult hit = mc.crosshairTarget;
        if (onGround.get() && hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK)
            return useItem(Items.WIND_CHARGE, now);
        if (onAir.get() && (hit == null || hit.getType() == HitResult.Type.MISS))
            return useItem(Items.ENDER_PEARL, now);
        return false;
    }

    private boolean canClick() {
        return owner != null && world != null && owner.isAlive() && mc.interactionManager != null
                && mc.currentScreen == null && mc.getOverlay() == null;
    }

    private PlayerEntity target() {
        if (!canClick() || !onEntity.get() || !(mc.crosshairTarget instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof PlayerEntity player) || player == owner
                || player.isRemoved() || !player.isAlive() || world.getEntityById(player.getId()) != player) return null;
        return player;
    }

    private void updateGesture(PlayerEntity target, long now, boolean press) {
        switch (gesture.update(target, now, press, doubleClickMs.get().longValue())) {
            case DOUBLE -> {
                KillAura.setForcedTarget(target);
                ChatCommands.reply("Цель: " + target.getName().getString());
            }
            case SINGLE -> {
                String name = target.getName().getString();
                if (Friends.remove(name)) ChatCommands.reply("Убран из друзей: " + name);
                else if (Friends.add(name)) ChatCommands.reply("В друзьях: " + name);
            }
            default -> { }
        }
    }

    private boolean useItem(Item item, long now) {
        int slot = findSlot(item);
        if (slot < 0) return false;
        if (itemUsed && now - lastItemUse < delay.get().longValue()) return true;
        int previous = owner.getInventory().getSelectedSlot();
        if (previous != usedSlot) clearRestore();
        if (slot != previous) {
            if (restoreSlot < 0) restoreSlot = previous;
            selectSlot(slot);
            usedSlot = slot;
        }
        if (restoreSlot >= 0) restoreTicks = 2;
        itemUsed = true;
        lastItemUse = now;
        mc.interactionManager.interactItem(owner, Hand.MAIN_HAND);
        owner.swingHand(Hand.MAIN_HAND);
        return true;
    }

    @Override public void onTick() {
        syncContext();
        updateGesture(target(), Util.getMeasuringTimeMs(), false);
        if (restoreTicks > 0) {
            if (owner.getInventory().getSelectedSlot() != usedSlot) clearRestore();
            else if (--restoreTicks == 0) restore();
        }
    }

    private void syncContext() {
        if (owner != mc.player || world != mc.world) {
            gesture.clear();
            clearRestore();
            itemUsed = false;
            owner = mc.player;
            world = mc.world;
        }
    }

    @Override public void onDisable() {
        syncContext();
        restore();
        gesture.clear();
        owner = null;
        world = null;
        itemUsed = false;
    }

    private void restore() {
        if (restoreSlot >= 0 && owner != null && owner.getInventory().getSelectedSlot() == usedSlot)
            selectSlot(restoreSlot);
        clearRestore();
    }

    private void clearRestore() {
        restoreSlot = usedSlot = -1;
        restoreTicks = 0;
    }

    private int findSlot(Item item) {
        for (int slot = 0; slot < 9; slot++)
            if (owner.getInventory().getStack(slot).isOf(item)) return slot;
        return -1;
    }

    private void selectSlot(int slot) {
        owner.getInventory().setSelectedSlot(slot);
        if (mc.getNetworkHandler() != null)
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
    }
}
