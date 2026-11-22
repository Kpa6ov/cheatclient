package com.he.cheatclient.mixin;

import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.client.gui.screen.world.LevelLoadingScreen;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public class ClientPlayNetworkHandlerMixin {
    /** Background sessions must not open the loading screen or wait on the active renderer. */
    @Inject(method = "startWorldLoading", at = @At("HEAD"), cancellable = true)
    private void cheatclient$skipBackgroundLoading(ClientPlayerEntity player, ClientWorld world,
                                                   LevelLoadingScreen.WorldEntryReason reason, CallbackInfo info) {
        if (MultiSessionManager.isBackground()) {
            info.cancel();
        }
    }
}
