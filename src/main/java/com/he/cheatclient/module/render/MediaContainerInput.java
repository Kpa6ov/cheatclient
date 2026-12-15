package com.he.cheatclient.module.render;

import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screen.Screen;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Claim a complete gesture before a container subclass can interpret it as a slot,
 * recipe or creative-tab interaction. Called on the client thread only. */
final class MediaContainerInput {
    // Fabric rebuilds screen listeners on resize; keep the press until its matching
    // release, without keeping any closed screen alive.
    private static final Map<Screen, MediaContainerInput> INPUTS = new WeakHashMap<>();
    private final Set<Integer> captured = new HashSet<>();

    static void register(Screen screen, MediaPlayer player) {
        MediaContainerInput input = INPUTS.computeIfAbsent(screen, ignored -> new MediaContainerInput());
        ScreenMouseEvents.allowMouseClick(screen).register((current, click) ->
                input.allowPress(click.button(), player.handleClick(click.x(), click.y(), click.button())));
        ScreenMouseEvents.allowMouseDrag(screen).register((current, click, dx, dy) ->
                input.allowDrag(click.button()));
        ScreenMouseEvents.allowMouseRelease(screen).register((current, click) ->
                input.allowRelease(click.button()));
    }

    static boolean active(Screen screen) {
        MediaContainerInput input = INPUTS.get(screen);
        return input != null && input.active();
    }

    boolean active() {
        return !captured.isEmpty();
    }

    boolean allowPress(int button, boolean handled) {
        if (handled) captured.add(button);
        else captured.remove(button); // A new press supersedes a release lost on focus change.
        return !handled;
    }

    boolean allowDrag(int button) {
        return !captured.contains(button);
    }

    boolean allowRelease(int button) {
        return !captured.remove(button);
    }
}
