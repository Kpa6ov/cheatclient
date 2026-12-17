package com.he.cheatclient.mixin;

import java.io.IOException;
import java.nio.channels.WritableByteChannel;
import net.minecraft.client.texture.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Vanilla STB PNG encoder; only requested by an explicit ordinary screenshot receipt. */
@Mixin(NativeImage.class)
public interface GalleryNativeImageInvoker {
    @Invoker("write")
    boolean cheatclient$writeGalleryPng(WritableByteChannel channel) throws IOException;
}
