package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.NoWeather;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** NoWeather: the client never sees rain or thunder gradients. */
@Mixin(World.class)
public class WorldWeatherMixin {
    @Inject(method = "getRainGradient", at = @At("HEAD"), cancellable = true)
    private void cheatclient$rain(float delta, CallbackInfoReturnable<Float> info) {
        if (NoWeather.active()) {
            info.setReturnValue(0.0f);
        }
    }

    @Inject(method = "getThunderGradient", at = @At("HEAD"), cancellable = true)
    private void cheatclient$thunder(float delta, CallbackInfoReturnable<Float> info) {
        if (NoWeather.active()) {
            info.setReturnValue(0.0f);
        }
    }
}
