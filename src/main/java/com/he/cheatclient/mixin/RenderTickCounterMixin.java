package com.he.cheatclient.mixin;

import com.he.cheatclient.module.world.Timer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderTickCounter.Dynamic.class)
public class RenderTickCounterMixin {
    @Shadow
    private float tickProgress;

    /**
     * 1.21.11 returns the number of whole client ticks from beginRenderTick, not
     * a float delta. At 60 FPS that integer is 0 on most frames, so multiplying
     * only the return value would do nothing. Fold the leftover fraction back
     * in, scale the total, then keep the new fraction for the next frame.
     */
    @Inject(method = "beginRenderTick(JZ)I", at = @At("RETURN"), cancellable = true)
    private void cheatclient$scale(long timeMillis, boolean tick, CallbackInfoReturnable<Integer> info) {
        float speed = Timer.speed;
        if (!tick || speed == 1.0f) {
            return;
        }
        float total = info.getReturnValueI() + tickProgress;
        float scaled = total * speed;
        int ticks = (int) scaled;
        if (ticks >= 10) {
            // MinecraftClient.render already clamps to 10 ticks per frame; drop
            // the excess instead of carrying it into the next frame forever.
            ticks = 10;
            tickProgress = 0.0f;
        } else {
            tickProgress = scaled - ticks;
        }
        info.setReturnValue(ticks);
    }
}
