package com.he.cheatclient.mixin;

import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.util.StallLogger;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.PacketApplyBatcher;
import net.minecraft.network.listener.PacketListener;
import net.minecraft.network.packet.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies background packets with their own session's world/player installed. */
@Mixin(targets = "net.minecraft.network.PacketApplyBatcher$Entry")
public abstract class PacketApplyBatcherEntryMixin {
    @Unique
    private long cheatclient$applyStart;

    @Shadow
    public abstract PacketListener listener();

    @Shadow
    public abstract Packet<?> packet();

    @Inject(method = "apply", at = @At("HEAD"))
    private void cheatclient$startApply(CallbackInfo info) {
        cheatclient$applyStart = System.nanoTime();
    }

    @Inject(method = "apply", at = @At("RETURN"))
    private void cheatclient$endApply(CallbackInfo info) {
        StallLogger.report("packet " + packet().getPacketType().id(), cheatclient$applyStart, 100);
    }

    @Inject(method = "apply", at = @At("HEAD"), cancellable = true)
    private void cheatclient$applyForSession(CallbackInfo info) {
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (manager == null || !(listener() instanceof ClientCommonNetworkHandler handler)) {
            return;
        }
        GameSession session = manager.sessionFor(handler);
        if (handler instanceof ClientPlayNetworkHandler
                && !((ClientCommonNetworkHandlerAccessor) handler).cheatclient$getConnection().isOpen()) {
            // Packets still queued on a dropped connection must never reach the active world:
            // vanilla looks the entity up there, NPEs, and disconnects the whole client.
            info.cancel();
            return;
        }
        if (session == null || session == manager.active()) {
            return;
        }
        info.cancel();
        if (listener().accepts(packet())) {
            manager.applyBackground(session, handler, () -> applyPacket(manager, session));
        }
    }

    /** Same contract as the vanilla entry, but a bad background packet costs only that account. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void applyPacket(MultiSessionManager manager, GameSession session) {
        long started = System.nanoTime();
        try {
            ((Packet) packet()).apply((PacketListener) listener());
        } catch (Exception exception) {
            manager.failBackground(session, exception);
        } finally {
            StallLogger.report("packet " + packet().getPacketType().id() + " @" + session.name, started, 100);
        }
    }
}
