package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.Crosshair;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class CrosshairDamageMixin {
    // Runs after vanilla's main-thread dispatch and entity lookup, never on a Netty reader.
    @Inject(method = "onEntityDamage", at = @At("TAIL"))
    private void cheatclient$crosshairDamage(EntityDamageS2CPacket packet, CallbackInfo info) {
        Crosshair module = Crosshair.active();
        if (module != null) module.damage((ClientPlayNetworkHandler) (Object) this, packet);
    }
}
