package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import net.minecraft.client.Keyboard;
import net.minecraft.client.input.KeyInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
public class KeyboardMixin {
    @Inject(method = "onKey", at = @At("HEAD"))
    private void cheatclient$onKey(long window, int action, KeyInput input, CallbackInfo info) {
        if (CheatClient.MODULES != null) {
            CheatClient.MODULES.onKey(input.key(), action, input.modifiers());
        }
    }
}
