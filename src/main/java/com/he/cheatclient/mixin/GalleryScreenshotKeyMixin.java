package com.he.cheatclient.mixin;

import com.he.cheatclient.gallery.GalleryCapture;
import java.util.function.Consumer;
import net.minecraft.client.Keyboard;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Decorate just the ordinary, remappable screenshot action. Panorama and capture itself stay vanilla. */
@Mixin(Keyboard.class)
public abstract class GalleryScreenshotKeyMixin {
    @ModifyArg(method = "onKey", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/util/ScreenshotRecorder;saveScreenshot(Ljava/io/File;Lnet/minecraft/client/gl/Framebuffer;Ljava/util/function/Consumer;)V"), index = 2)
    private Consumer<Text> cheatclient$galleryCallback(Consumer<Text> vanilla) {
        return GalleryCapture.wrap(vanilla);
    }
}
