package com.he.cheatclient.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Background worlds share the active world's renderer; their block updates must not touch it. */
@Mixin(ClientWorld.class)
public class ClientWorldRenderGuardMixin {
    @Inject(method = {"onChunkUnload", "updateListeners", "scheduleBlockRerenderIfNeeded",
            "scheduleBlockRenders", "scheduleChunkRenders", "setBlockBreakingInfo"},
            at = @At("HEAD"), cancellable = true)
    private void cheatclient$skipRenderUpdatesForBackgroundWorld(CallbackInfo info) {
        if (MinecraftClient.getInstance().world != (Object) this) {
            info.cancel();
        }
    }
}
