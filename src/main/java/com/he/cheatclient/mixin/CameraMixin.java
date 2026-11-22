package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.Freecam;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public class CameraMixin {
    @Inject(method = "getCameraPos", at = @At("RETURN"), cancellable = true)
    private void cheatclient$getPos(CallbackInfoReturnable<Vec3d> info) {
        Freecam freecam = Freecam.INSTANCE;
        if (freecam != null && freecam.isEnabled()) {
            info.setReturnValue(info.getReturnValue().add(freecam.getOffset()));
        }
    }

    /**
     * The local player model is skipped in first person. Reporting third person
     * while freecam is active makes vanilla render the body at its real position,
     * which is the return point.
     */
    @Inject(method = "isThirdPerson", at = @At("HEAD"), cancellable = true)
    private void cheatclient$thirdPerson(CallbackInfoReturnable<Boolean> info) {
        Freecam freecam = Freecam.INSTANCE;
        if (freecam != null && freecam.isEnabled()) {
            info.setReturnValue(true);
        }
    }
}
