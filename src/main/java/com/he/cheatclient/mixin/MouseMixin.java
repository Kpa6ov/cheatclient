package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.MiddleClickPearl;
import net.minecraft.client.Mouse;
import net.minecraft.client.input.MouseInput;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public class MouseMixin {
    @Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
    private void cheatclient$middleClick(long window, MouseInput input, int action, CallbackInfo info) {
        if (action == GLFW.GLFW_PRESS && input.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            com.he.cheatclient.module.combat.SpearSwap.onClick();
            return;
        }
        if (action != GLFW.GLFW_PRESS || input.button() != GLFW.GLFW_MOUSE_BUTTON_MIDDLE
                || CheatClient.MODULES == null) {
            return;
        }
        MiddleClickPearl pearl = CheatClient.MODULES.get(MiddleClickPearl.class);
        if (pearl != null && pearl.isEnabled() && pearl.onMiddleClick()) {
            info.cancel();
        }
    }
}
