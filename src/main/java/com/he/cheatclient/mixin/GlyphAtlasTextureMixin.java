package com.he.cheatclient.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.font.GlyphAtlasTexture;
import net.minecraft.client.font.TextRenderLayerSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Supplier;

/**
 * The vanilla atlas forces NEAREST sampling, which drops or doubles columns
 * whenever a TTF glyph lands on a fractional pixel. Linear filtering smooths
 * that; the bundled font is rasterized at the current GUI scale, so it stays
 * sharp instead of turning into a blurry bitmap.
 */
@Mixin(GlyphAtlasTexture.class)
public abstract class GlyphAtlasTextureMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void cheatclient$smoothFont(Supplier<String> supplier, TextRenderLayerSet layers,
                                        boolean colored, CallbackInfo info) {
        if (supplier.get().startsWith("cheatclient:")) {
            ((AbstractTextureAccessor) this).cheatclient$setSampler(
                    RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR));
        }
    }
}
