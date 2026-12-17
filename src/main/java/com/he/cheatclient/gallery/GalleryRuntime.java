package com.he.cheatclient.gallery;

import com.he.cheatclient.gui.gallery.GalleryScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

import java.util.UUID;

/** Owns the index and shared operations for this Minecraft game directory. */
public final class GalleryRuntime {
    private static GalleryLibrary library;
    private static GalleryActions actions;

    private GalleryRuntime() {}

    public static synchronized GalleryLibrary library() {
        if (library == null) {
            var client = MinecraftClient.getInstance();
            library = new GalleryLibrary(client.runDirectory.toPath());
        }
        return library;
    }

    public static synchronized GalleryActions actions() {
        if (actions == null) actions = new GalleryActions(library());
        return actions;
    }

    public static void open(Screen parent, UUID focus) {
        var client = MinecraftClient.getInstance();
        if (client == null || !client.isOnThread() || client.currentScreen != parent) return;
        client.setScreen(new GalleryScreen(parent, library(), focus));
    }

    public static void reload() { GalleryTextures.reloadAll(); }

    public static synchronized void close() {
        GalleryTextures.closeAll();
        if (actions != null) actions.close();
        actions = null;
        if (library != null) library.close();
        library = null;
    }
}
