package com.he.cheatclient.mixin;

import com.he.cheatclient.module.world.Timer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderTickCounter.Dynamic.class)
public class RenderTickCounterMixin {
    @Inject(method = "beginRenderTick", at = @At("RETURN"), cancellable = true)
    private void cheatclient$scale(long timeMillis, boolean tick, CallbackInfoReturnable<Float> info) {
        float speed = Timer.speed;
        if (speed != 1.0f) {
            info.setReturnValue(info.getReturnValue() * speed);
        }
    }
}
