package com.he.cheatclient.gui.crosshair;

import net.minecraft.util.Identifier;

/** Borrowed render-thread texture; lifetime belongs to CrosshairStore. */
public record CrosshairImage(Identifier texture, int width, int height) {
    public CrosshairImage {
        if (texture == null || width < 1 || height < 1) throw new IllegalArgumentException("PNG");
    }
}
