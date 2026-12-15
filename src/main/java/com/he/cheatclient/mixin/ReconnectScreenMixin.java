package com.he.cheatclient.mixin;

import com.he.cheatclient.module.extras.AutoReconnect;
import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public abstract class ReconnectScreenMixin {
    @Inject(method = "setScreen", at = @At("HEAD"))
    private void cheatclient$trackScreen(Screen next, CallbackInfo ci) {
        MinecraftClient client = (MinecraftClient) (Object) this;
        AutoReconnect module = AutoReconnect.instance();
        if (module != null && client.isOnThread() && !MultiSessionManager.isBackground()) module.screenChanged(client.currentScreen, next);
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screen/Screen;ZZ)V", at = @At("HEAD"))
    private void cheatclient$trackPlayFailure(Screen next, boolean transferring, boolean stopSounds, CallbackInfo ci) {
        MinecraftClient client = (MinecraftClient) (Object) this;
        AutoReconnect module = AutoReconnect.instance();
        if (module != null && !transferring && client.isOnThread() && !MultiSessionManager.isBackground() && next instanceof DisconnectedScreen failure
                && client.getNetworkHandler() != null) {
            module.playDisconnected(failure, client.getCurrentServerEntry());
        }
    }
}
