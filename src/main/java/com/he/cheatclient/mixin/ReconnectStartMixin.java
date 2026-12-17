package com.he.cheatclient.mixin;

import com.he.cheatclient.module.extras.AutoReconnect;
import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.CookieStorage;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConnectScreen.class)
public abstract class ReconnectStartMixin {
    @Shadow @Final private Screen parent;
    @Shadow private volatile ClientConnection connection;

    @Inject(method = "connect(Lnet/minecraft/client/MinecraftClient;Lnet/minecraft/client/network/ServerAddress;"
            + "Lnet/minecraft/client/network/ServerInfo;Lnet/minecraft/client/network/CookieStorage;)V", at = @At("HEAD"))
    private void cheatclient$recordStart(MinecraftClient client, ServerAddress address, ServerInfo server,
                                          CookieStorage cookies, CallbackInfo ci) {
        AutoReconnect module = AutoReconnect.instance();
        if (module != null && client.isOnThread() && !MultiSessionManager.isBackground()) {
            module.connectionStarted((ConnectScreen) (Object) this, address, server, parent, cookies == null,
                    () -> connection);
        }
    }

    // These are the two Yarn 1.21.11 connector callbacks (DNS failure and socket failure).
    // Both are queued on the client thread; a canceled or replaced attempt must not show
    // its error on top of a new connection, which could bind that error to the wrong server.
    @Mixin(targets = "net.minecraft.client.gui.screen.multiplayer.ConnectScreen$1")
    public abstract static class Connector {
        @Shadow @Final private ConnectScreen field_2416;

        @Inject(method = {"method_36878", "method_36879"}, at = @At("HEAD"), cancellable = true, require = 2)
        private void cheatclient$ignoreObsoleteFailure(CallbackInfo ci) {
            if (MinecraftClient.getInstance().currentScreen != field_2416) ci.cancel();
        }
    }
}
