package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.OverheadHud;
import com.he.cheatclient.module.extras.Nametags;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntityRenderer.class)
public class PlayerEntityRendererMixin {
    /** Only hide a vanilla name the live HUD can actually replace. */
    @Inject(method = "hasLabel(Lnet/minecraft/entity/PlayerLikeEntity;D)Z",
            at = @At("HEAD"), cancellable = true)
    private void cheatclient$hideVanillaLabel(PlayerLikeEntity entity, double distance,
                                              CallbackInfoReturnable<Boolean> info) {
        if (!(entity instanceof AbstractClientPlayerEntity player) || CheatClient.MODULES == null) {
            return;
        }
        Nametags nametags = CheatClient.MODULES.get(Nametags.class);
        if (OverheadHud.replacesVanilla(MinecraftClient.getInstance(), nametags, player)) {
            info.setReturnValue(false);
        }
    }
}
