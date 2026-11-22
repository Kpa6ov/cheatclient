package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.common.ClientOptionsC2SPacket;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientConnection.class)
public class ClientConnectionMixin {
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/packet/Packet;)V", at = @At("HEAD"))
    private void cheatclient$receive(io.netty.channel.ChannelHandlerContext context, Packet<?> packet, CallbackInfo info) {
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (manager != null) {
            GameSession session = manager.sessionForConnection((ClientConnection) (Object) this);
            if (session != null && session != manager.active()) {
                return;
            }
        }
        CheatClient.EVENTS.post(new PacketEvent(packet, false));
    }

    /** Background accounts ask the server for a shorter view distance than the active one. */
    @Inject(method = "send(Lnet/minecraft/network/packet/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void cheatclient$rewriteOptions(Packet<?> packet, CallbackInfo info) {
        if (!(packet instanceof ClientOptionsC2SPacket options)) {
            return;
        }
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (manager == null) {
            return;
        }
        ClientConnection self = (ClientConnection) (Object) this;
        GameSession session = manager.sessionForConnection(self);
        int distance = manager.backgroundViewDistance();
        SyncedClientOptions synced = options.options();
        if (session == null || session == manager.active() || synced.viewDistance() <= distance) {
            return;
        }
        info.cancel();
        self.send(new ClientOptionsC2SPacket(new SyncedClientOptions(
                synced.language(),
                distance,
                synced.chatVisibility(),
                synced.chatColorsEnabled(),
                synced.playerModelParts(),
                synced.mainArm(),
                synced.filtersText(),
                synced.allowsServerListing(),
                synced.particleStatus())));
    }
}
