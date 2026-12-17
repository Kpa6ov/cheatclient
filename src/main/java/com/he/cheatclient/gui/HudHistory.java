// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.render.MediaPlayer;
import com.he.cheatclient.setting.Setting;
import com.google.gson.JsonElement;
import java.util.*;

final class HudHistory {
    private static final Set<String> FIELDS = Set.of(HudAnchor.SETTING, "Offset X", "Offset Y", "Widget Scale",
            "Scale", "Position Lock", "Panel Zoom", "Panel Color", "Panel Opacity", "Opacity", "Panel Radius", "Panel Border");

    // Exclude the media bridge, key bindings and app filter: restoring an editor
    // change must not send playback commands or rewrite user input settings.
    static List<Setting<?>> fields(Module owner) {
        List<Setting<?>> media = owner instanceof MediaPlayer player ? player.mediaSettings() : List.of();
        return owner.settings.all().stream().filter(s -> FIELDS.contains(s.name) || media.contains(s)
                || owner instanceof com.he.cheatclient.module.render.StatisticsHud stats
                    && (s == stats.layout || s == stats.currentOnly || Arrays.asList(stats.rows).contains(s))
                || owner instanceof com.he.cheatclient.module.render.FightTracker fight
                    && (s == fight.layout || s == fight.swapped || s == fight.heads || s == fight.names
                        || s == fight.time || s == fight.selfColor || s == fight.opponentColor
                        || s == fight.totemColor || Arrays.asList(fight.rows).contains(s)))
                .toList();
    }

    private record State(Module owner, boolean enabled, Map<Setting<?>, JsonElement> values) {
        State(Module owner) {
            this(owner, owner.isEnabled(), new LinkedHashMap<>());
            for (Setting<?> s : fields(owner)) values.put(s, s.toJson());
        }

        void restore() {
            values.forEach((s, value) -> {
                if (!value.equals(s.toJson())) s.fromJson(value);
            });
            owner.setEnabled(enabled);
        }
    }

    private final List<Module> elements;
    private final List<State> original;
    private final Deque<List<State>> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private List<State> before;

    HudHistory(List<Module> elements) {
        this.elements = elements;
        original = capture();
    }
    private List<State> capture() { return elements.stream().map(State::new).toList(); }
    void begin() { if (before == null) before = capture(); }
    void end() {
        if (before != null && !before.equals(capture())) {
            if (undo.size() >= 80) undo.removeLast();
            undo.push(before);
            redo.clear();
        }
        before = null;
    }
    void edit(Runnable action) {
        begin();
        action.run();
        end();
    }
    void reset() { edit(() -> original.forEach(State::restore)); }
    void step(boolean forward) {
        end();
        var from = forward ? redo : undo;
        if (from.isEmpty()) return;
        (forward ? undo : redo).push(capture());
        from.pop().forEach(State::restore);
    }
}
