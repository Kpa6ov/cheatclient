package com.he.cheatclient.mixin;

import com.he.cheatclient.statistics.Statistics;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.DeathMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.HealthUpdateS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TAIL runs after vanilla's main-thread dispatch. These callbacks never cancel or modify packets. */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class StatisticsPacketMixin {
    @Inject(method="onEntityDamage",at=@At("TAIL"))
    private void cheatclient$statsDamage(EntityDamageS2CPacket packet,CallbackInfo ci) {
        Statistics.packet((ClientPlayNetworkHandler)(Object)this,packet);
    }
    @Inject(method="onEntityStatus",at=@At("TAIL"))
    private void cheatclient$statsStatus(EntityStatusS2CPacket packet,CallbackInfo ci) {
        Statistics.packet((ClientPlayNetworkHandler)(Object)this,packet);
    }
    @Inject(method="onDeathMessage",at=@At("TAIL"))
    private void cheatclient$statsDeath(DeathMessageS2CPacket packet,CallbackInfo ci) {
        Statistics.packet((ClientPlayNetworkHandler)(Object)this,packet);
    }
    @Inject(method="onGameMessage",at=@At("TAIL"))
    private void cheatclient$statsKill(GameMessageS2CPacket packet,CallbackInfo ci) {
        Statistics.packet((ClientPlayNetworkHandler)(Object)this,packet);
    }
    @Inject(method="onHealthUpdate",at=@At("TAIL"))
    private void cheatclient$statsHealth(HealthUpdateS2CPacket packet,CallbackInfo ci) {
        Statistics.packet((ClientPlayNetworkHandler)(Object)this,packet);
    }
    @Inject(method="onEntityTrackerUpdate",at=@At("TAIL"))
    private void cheatclient$statsTracker(EntityTrackerUpdateS2CPacket packet,CallbackInfo ci) {
        Statistics.tracked((ClientPlayNetworkHandler)(Object)this,packet.id());
    }
}
