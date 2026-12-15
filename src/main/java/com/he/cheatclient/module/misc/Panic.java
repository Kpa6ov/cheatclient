package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.util.SilentAim;
import net.minecraft.text.Text;

import java.util.List;

/** Global pause. Remember only module identities, not settings, input or transient state. */
public final class Panic extends Module {
    private List<Module> resume = List.of();

    public Panic() {
        super("Panic", "Пауза всех модулей. Нажмите ещё раз, чтобы вернуть включённые модули.", Category.MISC);
    }

    /** Immutable, in registration order. A profile can replace its part while paused. */
    public List<Module> resumeModules() {
        return resume;
    }

    public void replaceResume(List<Module> modules) {
        if (isEnabled()) {
            resume = modules.stream().filter(module -> module != this).toList();
        }
    }

    @Override
    public void onEnable() {
        // Complete the snapshot before the first onDisable callback can change another module.
        resume = CheatClient.MODULES == null ? List.of() : CheatClient.MODULES.all().stream()
                .filter(module -> module != this && module.isEnabled()).toList();
        for (Module module : resume) {
            module.setEnabled(false);
        }
        SilentAim.clear();
        KillAura.setForcedTarget(null);
        message("Пауза. Отключено модулей: " + resume.size());
    }

    @Override
    public void onDisable() {
        List<Module> restore = resume;
        resume = List.of();
        for (Module module : restore) {
            module.setEnabled(true);
        }
        message("Пауза снята. Восстановлено модулей: " + restore.size());
    }

    private void message(String text) {
        if (mc != null && mc.player != null) {
            mc.player.sendMessage(Text.literal("[Panic] " + text), true);
        }
    }
}
