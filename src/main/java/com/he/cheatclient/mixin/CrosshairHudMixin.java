package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.Crosshair;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(InGameHud.class)
public abstract class CrosshairHudMixin {
    @Shadow @Final private static Identifier CROSSHAIR_TEXTURE;
    @Shadow @Final private static Identifier CROSSHAIR_ATTACK_INDICATOR_FULL_TEXTURE;
    @Shadow @Final private static Identifier CROSSHAIR_ATTACK_INDICATOR_BACKGROUND_TEXTURE;
    @Shadow @Final private static Identifier CROSSHAIR_ATTACK_INDICATOR_PROGRESS_TEXTURE;

    // Vanilla already checked F1, perspective, spectator eligibility and the 3D debug reticle.
    @WrapOperation(method = "renderCrosshair", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/util/Identifier;IIII)V"))
    private void cheatclient$crosshair(DrawContext context, RenderPipeline pipeline, Identifier id,
                                       int x, int y, int width, int height, Operation<Void> original) {
        Crosshair module = Crosshair.active();
        if (module != null) {
            if (id == CROSSHAIR_TEXTURE && module.draw(context)) return;
            if (id == CROSSHAIR_ATTACK_INDICATOR_FULL_TEXTURE) {
                // Distinct ready-on-target signal: visible top seven rows in the vanilla 16×16 sprite.
                y += module.vanillaOffset(x, y, 7);
            } else if (id == CROSSHAIR_ATTACK_INDICATOR_BACKGROUND_TEXTURE) {
                if (module.replacesCharge()) return;
                y += module.vanillaOffset(x, y, height);
            }
        }
        original.call(context, pipeline, id, x, y, width, height);
    }

    @WrapOperation(method = "renderCrosshair", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/util/Identifier;IIIIIIII)V"))
    private void cheatclient$progress(DrawContext context, RenderPipeline pipeline, Identifier id,
                                     int tw, int th, int u, int v, int x, int y, int w, int h, Operation<Void> original) {
        Crosshair module = Crosshair.active();
        if (module != null && id == CROSSHAIR_ATTACK_INDICATOR_PROGRESS_TEXTURE) {
            if (module.replacesCharge()) return;
            y += module.vanillaOffset(x, y, h);
        }
        original.call(context, pipeline, id, tw, th, u, v, x, y, w, h);
    }
}
