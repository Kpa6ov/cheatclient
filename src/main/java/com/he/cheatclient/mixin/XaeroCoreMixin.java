package com.he.cheatclient.mixin;

import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.GameJoinS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Xaero's Minimap keeps one global session rooted in the active player. A
 * background Multiacc login must not end it, or switching back renders into
 * closed textures. Background accounts get their own session on activation.
 * shortcut: targets Xaero 26.x internals, revisit when the mod changes.
 */
@Mixin(targets = "xaero.common.core.XaeroMinimapCore", remap = false)
public class XaeroCoreMixin {
    @Inject(method = "onPlayNetHandler", at = @At("HEAD"), cancellable = true)
    private static void cheatclient$skipBackground(ClientPlayNetworkHandler handler, GameJoinS2CPacket packet,
                                                   CallbackInfo info) {
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (manager == null) {
            return;
        }
        GameSession session = manager.sessionFor(handler);
        if (MultiSessionManager.isBackground() || (session != null && session != manager.active())) {
            info.cancel();
        }
    }
}
