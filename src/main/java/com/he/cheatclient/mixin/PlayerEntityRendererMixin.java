package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.Nametags;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntityRenderer.class)
public class PlayerEntityRendererMixin {
    /**
     * The custom Nametags plate replaces the vanilla player label, so the vanilla label
     * is cancelled whenever the module is enabled (the module has no separate toggle).
     * <p>
     * 1.21.11 routes labels through {@code EntityRenderer.updateRenderState}, which calls
     * {@code hasLabel(Entity, double)}. {@code PlayerEntityRenderer} declares
     * {@code hasLabel(Entity, double)} and {@code hasLabel(LivingEntity, double)} only as
     * compiler bridges that forward to the real {@code hasLabel(PlayerLikeEntity, double)}
     * method, so a HEAD injection into a bridge never runs. Cancelling the real method
     * covers every bridge and every call site.
     */
    @Inject(method = "hasLabel(Lnet/minecraft/entity/PlayerLikeEntity;D)Z",
            at = @At("HEAD"), cancellable = true)
    private void cheatclient$hideVanillaLabel(PlayerLikeEntity entity, double distance,
                                              CallbackInfoReturnable<Boolean> info) {
        if (!(entity instanceof PlayerEntity player) || player == MinecraftClient.getInstance().player
                || CheatClient.MODULES == null) {
            return;
        }
        Nametags nametags = CheatClient.MODULES.get(Nametags.class);
        if (nametags != null && nametags.isEnabled()) {
            info.setReturnValue(false);
        }
    }
}
