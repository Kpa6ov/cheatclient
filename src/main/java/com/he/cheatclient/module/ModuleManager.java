package com.he.cheatclient.module;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.config.ProfileService;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.gui.ClickGuiScreen;
import com.he.cheatclient.gui.ClientChatScreen;
import com.he.cheatclient.gui.MultiaccChatScreen;
import com.he.cheatclient.gui.MultiaccScreen;
import com.he.cheatclient.module.combat.AimAssist;
import com.he.cheatclient.module.combat.AutoClicker;
import com.he.cheatclient.module.combat.Criticals;
import com.he.cheatclient.module.combat.FullCharge;
import com.he.cheatclient.module.combat.Hitboxes;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.module.combat.MaceKiller;
import com.he.cheatclient.module.combat.NoMiss;
import com.he.cheatclient.module.combat.PerfectDelay;
import com.he.cheatclient.module.combat.Reach;
import com.he.cheatclient.module.combat.SpearSwap;
import com.he.cheatclient.module.combat.Velocity;
import com.he.cheatclient.module.extras.AntiSpam;
import com.he.cheatclient.module.extras.AutoArmor;
import com.he.cheatclient.module.extras.AutoLog;
import com.he.cheatclient.module.extras.AutoReconnect;
import com.he.cheatclient.module.extras.AutoTotem;
import com.he.cheatclient.module.extras.ChatFilter;
import com.he.cheatclient.module.extras.ChatPrefix;
import com.he.cheatclient.module.extras.ChatTimestamp;
import com.he.cheatclient.module.extras.ClientChat;
import com.he.cheatclient.module.misc.AutoUpdate;
import com.he.cheatclient.module.misc.Panic;
import com.he.cheatclient.module.render.AuraWidget;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.StatisticsHud;
import com.he.cheatclient.module.render.FightTracker;
import com.he.cheatclient.gui.statistics.StatisticsCenterEntry;
import com.he.cheatclient.module.render.HudWidget;
import com.he.cheatclient.module.render.CombatWidgets;
import com.he.cheatclient.module.render.SimpleWidgets;
import com.he.cheatclient.module.render.MediaPlayer;
import com.he.cheatclient.module.render.Notifications;
import com.he.cheatclient.module.render.StaffWidget;
import com.he.cheatclient.module.render.WorldWidgets;
import com.he.cheatclient.module.render.NoBlind;
import com.he.cheatclient.module.render.NoWeather;
import com.he.cheatclient.module.extras.DeathCoords;
import com.he.cheatclient.module.extras.HitMarker;
import com.he.cheatclient.module.extras.InventoryMove;
import com.he.cheatclient.module.extras.MiddleClickPearl;
import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.extras.NoHurtCam;
import com.he.cheatclient.module.extras.NoSlow;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.misc.AntiAFK;
import com.he.cheatclient.module.misc.AutoRespawn;
import com.he.cheatclient.module.misc.ChatSpammer;
import com.he.cheatclient.module.misc.DebugShot;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.module.misc.NameProtect;
import com.he.cheatclient.module.misc.PacketLogger;
import com.he.cheatclient.module.misc.ServerProbe;
import com.he.cheatclient.module.movement.Fly;
import com.he.cheatclient.module.movement.Jesus;
import com.he.cheatclient.module.movement.NoFall;
import com.he.cheatclient.module.movement.Speed;
import com.he.cheatclient.module.movement.Spider;
import com.he.cheatclient.module.movement.Sprint;
import com.he.cheatclient.module.movement.Step;
import com.he.cheatclient.module.render.ChestESP;
import com.he.cheatclient.module.render.Crosshair;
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
        register(new NoMiss(), ModuleTag.ATTACK);
        register(new FullCharge(), ModuleTag.ATTACK);
        register(new Reach(), ModuleTag.ATTACK);
        register(new SpearSwap(), ModuleTag.ATTACK);
        register(new PerfectDelay(), ModuleTag.ATTACK);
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
        register(new Crosshair(), ModuleTag.VISION);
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
        register(new ServerProbe(), ModuleTag.UTILITY);
        register(new Multiacc(), ModuleTag.UTILITY);

        register(new AutoTotem(), ModuleTag.UTILITY);
        register(new AutoArmor(), ModuleTag.DEFENSE);
        register(new AutoLog(), ModuleTag.DEFENSE);
        register(new NoSlow(), ModuleTag.MOVEMENT);
        register(new MiddleClickPearl(), ModuleTag.UTILITY);
        register(new TargetHUD(), ModuleTag.VISION);
        register(new Nametags(), ModuleTag.VISION);
        register(new NoHurtCam(), ModuleTag.VISION);
        register(new HitMarker(), ModuleTag.VISION);
        register(new AutoReconnect(), ModuleTag.UTILITY);
        register(new AutoUpdate(), ModuleTag.UTILITY);
        register(new Panic(), ModuleTag.UTILITY);
        register(new DebugShot(), ModuleTag.UTILITY);
        register(new InventoryMove(), ModuleTag.MOVEMENT);
        register(new ChatFilter(), ModuleTag.UTILITY);
        register(new ChatTimestamp(), ModuleTag.UTILITY);
        register(new AntiSpam(), ModuleTag.UTILITY);
        register(new ChatPrefix(), ModuleTag.UTILITY);
        register(new DeathCoords(), ModuleTag.UTILITY);
        register(new ClientChat(), ModuleTag.UTILITY);
        register(new HudStats(), ModuleTag.VISION);
        register(new StatisticsHud(), ModuleTag.VISION);
        register(new FightTracker(), ModuleTag.VISION);
        register(new SimpleWidgets.Coord(), ModuleTag.VISION);
        register(new SimpleWidgets.Fps(), ModuleTag.VISION);
        register(new SimpleWidgets.Tps(), ModuleTag.VISION);
        register(new SimpleWidgets.Speed(), ModuleTag.VISION);
        register(new AuraWidget(), ModuleTag.VISION);
        register(new CombatWidgets.Potions(), ModuleTag.VISION);
        register(new CombatWidgets.Cooldowns(), ModuleTag.VISION);
        register(new CombatWidgets.Keybinds(), ModuleTag.VISION);
        register(new WorldWidgets.PlayerList(), ModuleTag.VISION);
        register(new WorldWidgets.Inventory(), ModuleTag.VISION);
        register(new WorldWidgets.Container(), ModuleTag.VISION);
        register(new StaffWidget(), ModuleTag.VISION);
        register(new Notifications(), ModuleTag.VISION);
        register(new MediaPlayer(), ModuleTag.VISION);
        register(new NoBlind(), ModuleTag.VISION);
        register(new NoWeather(), ModuleTag.VISION);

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
        return modules.stream()
                .filter(module -> module.category == category)
                // Visual HUD elements are laid out in the HUD editor, not toggled from
                // the ClickGUI module list; hiding them here also fixes the category
                // counters, which are derived from this list.
                .filter(module -> !isHudElement(module))
                .toList();
    }

    public List<Module> search(String query) {
        String lowered = query.toLowerCase(Locale.ROOT);
        return modules.stream()
                // The same filter as byCategory: search must not resurrect the readouts
                // the ClickGUI list deliberately hides.
                .filter(module -> !isHudElement(module))
                .filter(module -> module.name.toLowerCase(Locale.ROOT).contains(lowered))
                .toList();
    }

    /**
     * True for the elements that draw themselves on the HUD and are positioned in the
     * HUD editor: every {@link HudWidget} readout plus TargetHUD, HudStats and Nametags.
     * They stay registered as modules (config, offsets, hotkeys, layouts and the live
     * HUD renderer still use them), they are only hidden from the ClickGUI lists.
     */
    public static boolean isHudElement(Module module) {
        return module instanceof HudWidget
                || module instanceof TargetHUD
                || module instanceof HudStats
                || module instanceof Nametags;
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
        // Media keys (volume knobs, mute buttons) arrive as GLFW_KEY_UNKNOWN (-1).
        // They must never match an unbound module, otherwise every module toggles.
        if (action != GLFW.GLFW_PRESS || key <= 0) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        var currentScreen = client == null ? null : client.currentScreen;

        // Reserved even if a bind uses this key: the ClickGUI must remain reachable.
        if (key == GLFW.GLFW_KEY_RIGHT_SHIFT) {
            if (client == null) return;
            if (currentScreen == null) {
                client.setScreen(new ClickGuiScreen());
            } else if (currentScreen instanceof ClickGuiScreen screen) {
                screen.close();
            } else if (currentScreen instanceof TitleScreen) {
                client.setScreen(new ClickGuiScreen(currentScreen));
            }
            return;
        }

        // Resolve the pause key before any other bind, regardless of registration order.
        Panic panic = get(Panic.class);
        if (currentScreen == null && panic != null && panic.bind.get() == key) {
            panic.toggle();
            return;
        }

        // Profiles are a service now, not a module: cycle hotkeys still have to
        // answer before the module bind loop (the service is created after CONFIG).
        ProfileService profiles = ProfileService.INSTANCE;
        if (currentScreen == null && profiles != null && profiles.handleKey(key)) {
            return;
        }
        if (panic != null && panic.isEnabled()) {
            return;
        }

        Multiacc multiacc = get(Multiacc.class);
        if (multiacc != null && multiacc.isEnabled() && currentScreen == null
                && (modifiers & GLFW.GLFW_MOD_ALT) != 0
                && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_5) {
            int index = key - GLFW.GLFW_KEY_1;
            List<String> roster = multiacc.accounts.get();
            if (index < roster.size()) {
                multiacc.manager().message(multiacc.switchAccount(roster.get(index)));
            }
            return;
        }
        if (multiacc != null && multiacc.menuKey.isBound() && multiacc.menuKey.get() == key) {
            if (currentScreen instanceof MultiaccScreen screen) {
                screen.close();
                return;
            }
            if (currentScreen == null && multiacc.isEnabled()) {
                client.setScreen(new MultiaccScreen());
                return;
            }
        }
        if (multiacc != null && multiacc.chatKey.isBound() && multiacc.chatKey.get() == key) {
            if (currentScreen instanceof MultiaccChatScreen) {
                client.setScreen(null);
                return;
            }
            if (currentScreen == null && multiacc.isEnabled()) {
                client.setScreen(new MultiaccChatScreen());
                return;
            }
        }

        if (currentScreen != null) {
            return;
        }

        ClientChat clientChat = get(ClientChat.class);
        if (clientChat != null && clientChat.isEnabled() && clientChat.openKey.isBound()
                && clientChat.openKey.get() == key) {
            client.setScreen(new ClientChatScreen());
            return;
        }

        if (StatisticsCenterEntry.handle(client,get(StatisticsHud.class),key)) return;
        FightTracker fight=get(FightTracker.class);
        if (fight!=null && fight.recordKey(key)) return;

        for (Module module : modules) {
            if (module.bind.isBound() && module.bind.get() == key) {
                module.toggle();
            }
        }
    }
}
