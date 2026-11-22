package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.network.DisconnectionInfo;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonNetworkHandler.class)
public class ClientCommonNetworkHandlerMixin {
    @Inject(method = "sendPacket", at = @At("HEAD"))
    private void cheatclient$send(Packet<?> packet, CallbackInfo info) {
        if (MultiSessionManager.isBackground()) {
            return;
        }
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (manager != null) {
            ClientCommonNetworkHandler self = (ClientCommonNetworkHandler) (Object) this;
            GameSession session = manager.sessionFor(self);
            if (session != null && session != manager.active()) {
                return;
            }
        }
        if (packet instanceof PlayerMoveC2SPacket move && move.changesLook()) {
            KillAura.onLookSent(move.getYaw(1.0f), move.getPitch(1.0f));
        }
        CheatClient.EVENTS.post(new PacketEvent(packet, true));
    }

    /** Background disconnects must not tear down the active world. */
    @Inject(method = "onDisconnected", at = @At("HEAD"), cancellable = true)
    private void cheatclient$onDisconnected(DisconnectionInfo info, CallbackInfo callback) {
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (manager == null) {
            return;
        }
        ClientCommonNetworkHandler self = (ClientCommonNetworkHandler) (Object) this;
        GameSession session = manager.sessionFor(self);
        if (session == null) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        String reason = info.reason().getString();

        if (session != manager.active()) {
            callback.cancel();
            client.execute(() -> manager.drop(session, reason));
            return;
        }
        if (manager.hasPlayableExcept(session)) {
            callback.cancel();
            client.execute(() -> {
                GameSession replacement = manager.firstPlayableExcept(session);
                if (replacement != null) {
                    manager.activate(replacement);
                }
                manager.drop(session, reason);
            });
            return;
        }
        manager.forget(session);
    }
}
