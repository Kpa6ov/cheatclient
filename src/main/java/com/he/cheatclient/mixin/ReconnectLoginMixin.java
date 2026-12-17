package com.he.cheatclient.mixin;

import com.he.cheatclient.module.extras.AutoReconnect;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientLoginNetworkHandler;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** LOGIN failures use setScreen directly, before a play handler ever exists. */
@Mixin(ClientLoginNetworkHandler.class)
public abstract class ReconnectLoginMixin {
    @Shadow @Final private ClientConnection connection;
    @Shadow @Final private ServerInfo serverInfo;

    @WrapOperation(method = "onDisconnected", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/MinecraftClient;setScreen(Lnet/minecraft/client/gui/screen/Screen;)V"), require = 2)
    private void cheatclient$loginFailure(MinecraftClient client, Screen screen, Operation<Void> original) {
        AutoReconnect module = AutoReconnect.instance();
        if (module == null || module.acceptDisconnect(connection, serverInfo, screen)) original.call(client, screen);
    }
}
