package com.he.cheatclient.mixin;

import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.client.network.ClientConfigurationNetworkHandler;
import net.minecraft.network.DisconnectionInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The configuration handler overrides onDisconnected and calls client.onDisconnected()
 * after super, so a base-class cancel cannot stop it; a background kick here needs its
 * own HEAD inject or it would tear down the active world.
 */
@Mixin(ClientConfigurationNetworkHandler.class)
public class ClientConfigurationNetworkHandlerMixin {
    @Inject(method = "onDisconnected", at = @At("HEAD"), cancellable = true)
    private void cheatclient$onDisconnected(DisconnectionInfo info, CallbackInfo callback) {
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (manager == null) {
            return;
        }
        GameSession session = manager.sessionFor((ClientCommonNetworkHandler) (Object) this);
        if (session == null || session == manager.active()) {
            return;
        }
        callback.cancel();
        manager.loginFailed(session, info.reason().getString());
    }
}
