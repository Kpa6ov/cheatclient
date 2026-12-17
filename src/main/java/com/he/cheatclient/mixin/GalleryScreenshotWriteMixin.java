package com.he.cheatclient.mixin;

import com.he.cheatclient.gallery.GalleryCapture;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ScreenshotRecorder.class)
public abstract class GalleryScreenshotWriteMixin {
    /** Supply the in-memory reservation; vanilla never needs its pre-write exists() scan for this keypress. */
    @org.spongepowered.asm.mixin.injection.ModifyArgs(
        method="saveScreenshot(Ljava/io/File;Lnet/minecraft/client/gl/Framebuffer;Ljava/util/function/Consumer;)V",
        at=@At(value="INVOKE",target="Lnet/minecraft/client/util/ScreenshotRecorder;saveScreenshot(Ljava/io/File;Ljava/lang/String;Lnet/minecraft/client/gl/Framebuffer;ILjava/util/function/Consumer;)V"))
    private static void cheatclient$preferredName(org.spongepowered.asm.mixin.injection.invoke.arg.Args args) {
        if(args.get(4) instanceof GalleryCapture.Receipt receipt && args.get(1)==null)
            args.set(1,receipt.preferredName());
    }

    /** This worker is already inside vanilla's try/catch and owns the image for exactly one encode. */
    @WrapOperation(method="method_22691",at=@At(value="INVOKE",target=
        "Lnet/minecraft/client/texture/NativeImage;writeTo(Ljava/io/File;)V"))
    private static void cheatclient$publishScreenshot(NativeImage image,File file,Operation<Void> original,
            @Local(argsOnly=true) Consumer<Text> receiver) throws IOException {
        if(receiver instanceof GalleryCapture.Receipt receipt) {
            receipt.write(file,channel -> ((GalleryNativeImageInvoker)(Object)image).cheatclient$writeGalleryPng(channel));
        } else original.call(image,file);
    }
}
