package com.he.cheatclient.mixin;

import com.he.cheatclient.module.combat.PerfectDelay;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyBinding.class)
public abstract class PerfectDelayUseKeyMixin {
    @Inject(method = "setPressed", at = @At("HEAD"))
    private void cheatclient$observeInput(boolean pressed, CallbackInfo info) {
        KeyBinding binding = (KeyBinding) (Object) this;
        if (pressed) {
            PerfectDelay.keyPressed(binding);
        } else {
            PerfectDelay.keyReleased(binding);
        }
    }
}
