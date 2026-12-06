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
    private static long cheatclient$lastAttack;

    /** Head of the attack: the fake fall packets must reach the server before the hit. */
    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void cheatclient$maceSpoof(PlayerEntity player, Entity target, CallbackInfo info) {
        long now = System.nanoTime();
        if (player == MinecraftClient.getInstance().player) {
            com.he.cheatclient.CheatClient.LOGGER.info("[atk] cooldown={} gap={}ms target={}",
                    String.format(java.util.Locale.ROOT, "%.2f", player.getAttackCooldownProgress(0.5f)),
                    cheatclient$lastAttack == 0L ? -1L : (now - cheatclient$lastAttack) / 1_000_000L,
                    target.getType().toString());
            cheatclient$lastAttack = now;
        }
        MaceKiller.onAttack(player);
    }

    /** The local target health is already reduced here, so a lethal hit is known. */
    @Inject(method = "attackEntity", at = @At("RETURN"))
    private void cheatclient$hitMarker(PlayerEntity player, Entity target, CallbackInfo info) {
        if (player == MinecraftClient.getInstance().player) {
            MaceKiller.onAttackReturn(player);
            HitMarker.onAttack(target);
        }
    }
}
