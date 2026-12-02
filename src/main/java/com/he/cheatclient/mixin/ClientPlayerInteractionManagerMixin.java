package com.he.cheatclient.mixin;

import com.he.cheatclient.module.combat.MaceKiller;
import com.he.cheatclient.module.extras.HitMarker;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public class ClientPlayerInteractionManagerMixin {
    /** Head of the attack: the fake fall packets must reach the server before the hit. */
    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void cheatclient$maceSpoof(PlayerEntity player, Entity target, CallbackInfo info) {
        MaceKiller.onAttack(player);
    }

    /** The local target health is already reduced here, so a lethal hit is known. */
    @Inject(method = "attackEntity", at = @At("RETURN"))
    private void cheatclient$hitMarker(PlayerEntity player, Entity target, CallbackInfo info) {
        if (player == MinecraftClient.getInstance().player) {
            HitMarker.onAttack(target);
            com.he.cheatclient.module.combat.SpearSwap.onAttack(player, target);
        }
    }
}
