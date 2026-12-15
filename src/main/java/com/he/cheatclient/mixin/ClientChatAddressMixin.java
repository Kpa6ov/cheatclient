package com.he.cheatclient.mixin;

import com.he.cheatclient.relay.ClientChatAddress;
import net.minecraft.client.network.Address;
import net.minecraft.client.network.AllowedAddressResolver;
import net.minecraft.client.network.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(AllowedAddressResolver.class)
public abstract class ClientChatAddressMixin {
    @Inject(method = "resolve", at = @At("HEAD"), cancellable = true)
    private void cheatclient$verifiedChatAddress(ServerAddress address, CallbackInfoReturnable<Optional<Address>> ci) {
        if ((Object) this != AllowedAddressResolver.DEFAULT) return;
        Optional<Address> pin = ClientChatAddress.consume(address);
        if (pin != null) ci.setReturnValue(pin);
    }
}
