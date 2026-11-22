package com.he.cheatclient.module;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.gui.ClickGuiScreen;
import com.he.cheatclient.gui.MultiaccChatScreen;
import com.he.cheatclient.gui.MultiaccScreen;
import com.he.cheatclient.module.combat.AimAssist;
import com.he.cheatclient.module.combat.AutoClicker;
import com.he.cheatclient.module.combat.Criticals;
import com.he.cheatclient.module.combat.Hitboxes;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.module.combat.MaceKiller;
import com.he.cheatclient.module.combat.Reach;
import com.he.cheatclient.module.combat.Velocity;
import com.he.cheatclient.module.misc.AntiAFK;
import com.he.cheatclient.module.misc.AutoRespawn;
import com.he.cheatclient.module.misc.ChatSpammer;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.module.misc.NameProtect;
import com.he.cheatclient.module.misc.PacketLogger;
import com.he.cheatclient.module.movement.Fly;
import com.he.cheatclient.module.movement.Jesus;
import com.he.cheatclient.module.movement.NoFall;
import com.he.cheatclient.module.movement.Speed;
import com.he.cheatclient.module.movement.Spider;
import com.he.cheatclient.module.movement.Sprint;
import com.he.cheatclient.module.movement.Step;
import com.he.cheatclient.module.render.ChestESP;
import com.he.cheatclient.module.render.Freecam;
import com.he.cheatclient.module.render.Fullbright;
import com.he.cheatclient.module.render.HUD;
import com.he.cheatclient.module.render.PlayerESP;
import com.he.cheatclient.module.render.StorageESP;
import com.he.cheatclient.module.render.Tracers;
import com.he.cheatclient.module.world.AutoTool;
import com.he.cheatclient.module.world.FastPlace;
import com.he.cheatclient.module.world.Nuker;
import com.he.cheatclient.module.world.Scaffold;
import com.he.cheatclient.module.world.Timer;
import com.he.cheatclient.module.world.XRay;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ModuleManager {
    private final List<Module> modules = new ArrayList<>();

    public void init() {
        register(new KillAura(), ModuleTag.ATTACK);
        register(new MaceKiller(), ModuleTag.ATTACK);
        register(new Hitboxes(), ModuleTag.ATTACK);
        register(new AimAssist(), ModuleTag.ATTACK);
        register(new AutoClicker(), ModuleTag.ATTACK);
        register(new Reach(), ModuleTag.ATTACK);
        register(new Criticals(), ModuleTag.ATTACK);
        register(new Velocity(), ModuleTag.DEFENSE);

        register(new Sprint(), ModuleTag.MOVEMENT);
        register(new Fly(), ModuleTag.MOVEMENT);
        register(new Speed(), ModuleTag.MOVEMENT);
        register(new NoFall(), ModuleTag.DEFENSE);
        register(new Step(), ModuleTag.MOVEMENT);
        register(new Jesus(), ModuleTag.MOVEMENT);
        register(new Spider(), ModuleTag.MOVEMENT);

        register(new HUD(), ModuleTag.VISION);
        register(new PlayerESP(), ModuleTag.VISION);
        register(new ChestESP(), ModuleTag.VISION);
        register(new StorageESP(), ModuleTag.VISION);
        register(new Tracers(), ModuleTag.VISION);
        register(new Freecam(), ModuleTag.VISION);
        register(new Fullbright(), ModuleTag.VISION);

        register(new Scaffold(), ModuleTag.WORLD);
        register(new AutoTool(), ModuleTag.UTILITY);
        register(new Nuker(), ModuleTag.WORLD);
        register(new FastPlace(), ModuleTag.UTILITY);
        register(new Timer(), ModuleTag.UTILITY);
        register(new XRay(), ModuleTag.VISION);

        register(new AntiAFK(), ModuleTag.UTILITY);
        register(new AutoRespawn(), ModuleTag.UTILITY);
        register(new ChatSpammer(), ModuleTag.UTILITY);
        register(new NameProtect(), ModuleTag.VISION);
        register(new PacketLogger(), ModuleTag.UTILITY);
        register(new Multiacc(), ModuleTag.UTILITY);

        CheatClient.EVENTS.subscribe(PacketEvent.class, this::onPacket);
    }

    private void register(Module module, ModuleTag tag) {
        module.tag = tag;
        modules.add(module);
    }

    public List<Module> all() {
        return modules;
    }

    public List<Module> byCategory(Category category) {
        return modules.stream().filter(module -> module.category == category).toList();
    }

    public List<Module> search(String query) {
        String lowered = query.toLowerCase(Locale.ROOT);
        return modules.stream().filter(module -> module.name.toLowerCase(Locale.ROOT).contains(lowered)).toList();
    }

    public <T extends Module> T get(Class<T> type) {
        for (Module module : modules) {
            if (type.isInstance(module)) {
                return type.cast(module);
            }
        }
        return null;
    }

    public void onTick() {
        for (Module module : modules) {
            if (module.isEnabled()) {
                module.onTick();
            }
        }
    }

    public void onTickStart() {
        for (Module module : modules) {
            if (module.isEnabled()) {
                module.onTickStart();
            }
        }
    }

    public void onFrame() {
        for (Module module : modules) {
            if (module.isEnabled()) {
                module.onFrame();
            }
        }
    }

    public void onRender(WorldRenderContext context) {
        for (Module module : modules) {
            if (module.isEnabled()) {
                module.onRender(context);
            }
        }
    }

    private void onPacket(PacketEvent event) {
        for (Module module : modules) {
            if (module.isEnabled()) {
                module.onPacket(event);
            }
        }
    }

    public void onKey(int key, int action, int modifiers) {
        if (action != GLFW.GLFW_PRESS) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();

        if (key == GLFW.GLFW_KEY_RIGHT_SHIFT) {
            if (client.currentScreen == null) {
                client.setScreen(new ClickGuiScreen());
            } else if (client.currentScreen instanceof ClickGuiScreen screen) {
                screen.close();
            } else if (client.currentScreen instanceof TitleScreen) {
                client.setScreen(new ClickGuiScreen(client.currentScreen));
            }
            return;
        }

        Multiacc multiacc = get(Multiacc.class);
        if (multiacc != null && multiacc.isEnabled() && client.currentScreen == null
                && (modifiers & GLFW.GLFW_MOD_ALT) != 0
                && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_5) {
            int index = key - GLFW.GLFW_KEY_1;
            List<String> roster = multiacc.accounts.get();
            if (index < roster.size()) {
                multiacc.manager().message(multiacc.switchAccount(roster.get(index)));
            }
            return;
        }
        if (multiacc != null && multiacc.menuKey.get() == key) {
            if (client.currentScreen instanceof MultiaccScreen screen) {
                screen.close();
                return;
            }
            if (client.currentScreen == null && multiacc.isEnabled()) {
                client.setScreen(new MultiaccScreen());
                return;
            }
        }
        if (multiacc != null && multiacc.chatKey.get() == key) {
            if (client.currentScreen instanceof MultiaccChatScreen) {
                client.setScreen(null);
                return;
            }
            if (client.currentScreen == null && multiacc.isEnabled()) {
                client.setScreen(new MultiaccChatScreen());
                return;
            }
        }

        if (client.currentScreen != null) {
            return;
        }

        for (Module module : modules) {
            if (module.bind.get() == key) {
                module.toggle();
            }
        }
    }
}
