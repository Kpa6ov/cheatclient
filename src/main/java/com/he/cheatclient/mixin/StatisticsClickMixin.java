package com.he.cheatclient.mixin;

import com.he.cheatclient.statistics.Statistics;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe real vanilla dispatch, not a held key, preview frame or synthetic swing. */
@Mixin(MinecraftClient.class)
public abstract class StatisticsClickMixin {
    @Inject(method="doAttack", at=@At(value="INVOKE",
            target="Lnet/minecraft/client/network/ClientPlayerInteractionManager;attackEntity(Lnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/entity/Entity;)V"))
    private void cheatclient$armManual(CallbackInfoReturnable<Boolean> ci) {
        Statistics.arm((MinecraftClient)(Object)this);
    }

    @Inject(method="doAttack", at=@At(value="INVOKE",
            target="Lnet/minecraft/client/network/ClientPlayerEntity;resetTicksSince()V"))
    private void cheatclient$airMiss(CallbackInfoReturnable<Boolean> ci) {
        Statistics.miss((MinecraftClient)(Object)this);
    }
}
