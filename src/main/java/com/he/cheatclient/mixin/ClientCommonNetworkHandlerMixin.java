package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.util.SilentAim;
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
    /**
     * Silent aim rides inside the movement packet itself. A separate look packet
     * per attack is exactly the pattern aura checks look for, so the rotation is
     * replaced here instead: one packet, already smooth from SilentAim.follow.
     */
    @Inject(method = "sendPacket", at = @At("HEAD"), cancellable = true)
    private void cheatclient$silentLook(Packet<?> packet, CallbackInfo info) {
        if (!SilentAim.active || !(packet instanceof PlayerMoveC2SPacket move)
                || !move.changesLook()) {
            return;
        }
        float yaw = SilentAim.yaw;
        float pitch = SilentAim.pitch;
        // The vanilla client accumulates yaw without normalising it (values like
        // 7041 are normal). Sending a wrapped -27 in the middle of that stream is a
        // 7000 degree jump and Vulcan reads it as a rotation snap (dYaw=373). Shift
        // the spoofed angle into the same turn of the circle as the packet's own.
        yaw = move.getYaw(0.0f) + net.minecraft.util.math.MathHelper.wrapDegrees(
                yaw - move.getYaw(0.0f));
        if (move.getYaw(0.0f) == yaw && move.getPitch(0.0f) == pitch) {
            return;
        }
        ClientCommonNetworkHandler self = (ClientCommonNetworkHandler) (Object) this;

        // Grim AimDuplicateLook: a look packet that repeats the previous rotation.
        // When the spoofed angle has not moved, send position only, so the server
        // keeps the rotation it already has instead of seeing a no-op look update.
        if (SilentAim.sentValid && SilentAim.sentYaw == yaw && SilentAim.sentPitch == pitch) {
            net.minecraft.client.network.ClientPlayerEntity player =
                    MinecraftClient.getInstance().player;
            if (player != null) {
                info.cancel();
                self.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                        player.getX(), player.getY(), player.getZ(),
                        move.isOnGround(), move.horizontalCollision()));
            }
            return;
        }

        PlayerMoveC2SPacket replacement = move.changesPosition()
                ? new PlayerMoveC2SPacket.Full(move.getX(0.0), move.getY(0.0), move.getZ(0.0),
                        yaw, pitch, move.isOnGround(), move.horizontalCollision())
                : new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch,
                        move.isOnGround(), move.horizontalCollision());
        info.cancel();
        self.sendPacket(replacement);
        SilentAim.rewritten++;
        SilentAim.sentYaw = yaw;
        SilentAim.sentPitch = pitch;
        SilentAim.sentValid = true;
        KillAura.onLookSent(yaw, pitch);
    }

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
