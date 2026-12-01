package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.NoHurtCam;
import com.he.cheatclient.util.Projection;
import net.minecraft.client.render.Camera;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void cheatclient$onFrame(RenderTickCounter tickCounter, boolean tick, CallbackInfo info) {
        if (CheatClient.MODULES != null) {
            CheatClient.MODULES.onFrame();
        }
    }

    @Inject(method = "tiltViewWhenHurt", at = @At("HEAD"), cancellable = true)
    private void cheatclient$noHurtCam(MatrixStack matrices, float tickProgress, CallbackInfo info) {
        if (CheatClient.MODULES == null) {
            return;
        }
        NoHurtCam module = CheatClient.MODULES.get(NoHurtCam.class);
        if (module != null && module.isEnabled()) {
            info.cancel();
        }
    }

    /** HUD panels need the same FOV the world was drawn with (sprint/underwater included). */
    @Inject(method = "getFov", at = @At("RETURN"))
    private void cheatclient$captureFov(Camera camera, float tickProgress, boolean changingFov,
                                        CallbackInfoReturnable<Float> info) {
        if (changingFov) {
            Projection.fov = info.getReturnValue();
        }
    }
}
