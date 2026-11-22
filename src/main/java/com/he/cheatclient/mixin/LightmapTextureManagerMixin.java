package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.Fullbright;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.SimpleOption;
import net.minecraft.client.render.LightmapTextureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LightmapTextureManager.class)
public class LightmapTextureManagerMixin {
    /**
     * Gamma is a [0,1] option, but the lightmap shader handles much larger
     * factors. Override only the value read for brightness, so the stored
     * option stays valid and options.txt does not log save errors.
     */
    @Redirect(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/option/SimpleOption;getValue()Ljava/lang/Object;"))
    private Object cheatclient$brightness(SimpleOption<?> option) {
        Fullbright fullbright = Fullbright.INSTANCE;
        MinecraftClient client = MinecraftClient.getInstance();
        if (fullbright != null && fullbright.isEnabled() && client.options != null
                && option == client.options.getGamma()) {
            return fullbright.gammaValue();
        }
        return option.getValue();
    }
}
