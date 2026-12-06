package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.combat.AutoClicker;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.util.StallLogger;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {
    @Shadow
    public ClientWorld world;

    @Inject(method = "tick", at = @At("HEAD"))
    private void cheatclient$tickStart(CallbackInfo info) {
        StallLogger.tickStart();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void cheatclient$tickEnd(CallbackInfo info) {
        StallLogger.tickEnd();
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void cheatclient$renderStart(boolean tick, CallbackInfo info) {
        StallLogger.renderStart();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void cheatclient$renderEnd(boolean tick, CallbackInfo info) {
        StallLogger.renderEnd();
    }

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void cheatclient$doAttack(CallbackInfoReturnable<Boolean> info) {
        if (CheatClient.MODULES == null) {
            return;
        }
        KillAura killAura = CheatClient.MODULES.get(KillAura.class);
        if (killAura != null && killAura.isEnabled() && killAura.ownsClick()) {
            // Only take the click when the aura really hits something. An accepted
            // click with no target used to vanish: no attack packet, no swing.
            if (killAura.onClick()) {
                info.setReturnValue(false);
                return;
            }
        }
        AutoClicker autoClicker = CheatClient.MODULES.get(AutoClicker.class);
        if (autoClicker != null && autoClicker.isEnabled() && autoClicker.ownsClick()) {
            info.setReturnValue(false);
        }
    }

    /** A background join must not replace the renderer's, particles' or camera's world. */
    @Inject(method = "joinWorld", at = @At("HEAD"), cancellable = true)
    private void cheatclient$joinWorld(ClientWorld newWorld, CallbackInfo info) {
        if (MultiSessionManager.isBackground()) {
            this.world = newWorld;
            info.cancel();
        }
    }

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void cheatclient$setScreen(Screen screen, CallbackInfo info) {
        if (MultiSessionManager.isBackground()) {
            info.cancel();
        }
    }

    @Inject(method = "setScreenAndRender", at = @At("HEAD"), cancellable = true)
    private void cheatclient$setScreenAndRender(Screen screen, CallbackInfo info) {
        if (MultiSessionManager.isBackground()) {
            info.cancel();
        }
    }

    @Inject(method = "setCameraEntity", at = @At("HEAD"), cancellable = true)
    private void cheatclient$setCameraEntity(Entity entity, CallbackInfo info) {
        if (MultiSessionManager.isBackground()) {
            info.cancel();
        }
    }
}
