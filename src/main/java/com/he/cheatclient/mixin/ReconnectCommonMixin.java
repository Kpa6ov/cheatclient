package com.he.cheatclient.mixin;

import com.he.cheatclient.module.extras.AutoReconnect;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.client.network.CookieStorage;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Vanilla's own calls, after any MultiSessionManager cancellation. Works in PLAY and CONFIGURATION. */
@Mixin(ClientCommonNetworkHandler.class)
public abstract class ReconnectCommonMixin {
    @Shadow @Final protected ClientConnection connection;
    @Shadow @Final protected ServerInfo serverInfo;

    @WrapOperation(method = "onDisconnected", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/MinecraftClient;disconnect(Lnet/minecraft/client/gui/screen/Screen;Z)V"))
    private void cheatclient$failure(MinecraftClient client, Screen screen, boolean transferring, Operation<Void> original) {
        AutoReconnect module = AutoReconnect.instance();
        if (module == null || module.acceptDisconnect(connection, serverInfo, screen)) {
            original.call(client, screen, transferring);
        }
    }

    @WrapOperation(method = "onServerTransfer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/multiplayer/ConnectScreen;connect(Lnet/minecraft/client/gui/screen/Screen;"
                    + "Lnet/minecraft/client/MinecraftClient;Lnet/minecraft/client/network/ServerAddress;"
                    + "Lnet/minecraft/client/network/ServerInfo;ZLnet/minecraft/client/network/CookieStorage;)V"))
    private void cheatclient$transfer(Screen parent, MinecraftClient client, ServerAddress address, ServerInfo info,
                                      boolean quickPlay, CookieStorage cookies, Operation<Void> original) {
        AutoReconnect module = AutoReconnect.instance();
        Runnable forward = () -> original.call(parent, client, address, info, quickPlay, cookies);
        if (module == null) forward.run();
        else module.transfer(connection, forward);
    }
}
