package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.NoBlind;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.entity.effect.StatusEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** NoBlind: hides the effects that black out or blur the player's own screen. */
@Mixin(LivingEntity.class)
public class LivingEntityEffectMixin {
    @Inject(method = "getStatusEffect", at = @At("HEAD"), cancellable = true)
    private void cheatclient$hideBlinding(RegistryEntry<StatusEffect> effect,
                                          CallbackInfoReturnable<StatusEffectInstance> info) {
        if (!NoBlind.active()) {
            return;
        }
        if ((Object) this != MinecraftClient.getInstance().player) {
            return;
        }
        StatusEffect type = effect.value();
        if (type == StatusEffects.BLINDNESS.value()
                || type == StatusEffects.DARKNESS.value()
                || type == StatusEffects.NAUSEA.value()) {
            info.setReturnValue(null);
        }
    }
}
