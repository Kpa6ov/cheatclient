package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.Nametags;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntityRenderer.class)
public class PlayerEntityRendererMixin {
    /** Custom Nametags replace the vanilla player label instead of stacking on it. */
    @Inject(method = "hasLabel(Lnet/minecraft/entity/LivingEntity;D)Z",
            at = @At("HEAD"), cancellable = true)
    private void cheatclient$hideVanillaLabel(LivingEntity entity, double distance,
                                              CallbackInfoReturnable<Boolean> info) {
        if (!(entity instanceof PlayerEntity player) || player == MinecraftClient.getInstance().player
                || CheatClient.MODULES == null) {
            return;
        }
        Nametags nametags = CheatClient.MODULES.get(Nametags.class);
        if (nametags != null && nametags.isEnabled() && nametags.hideVanilla()) {
            info.setReturnValue(false);
        }
    }
}
