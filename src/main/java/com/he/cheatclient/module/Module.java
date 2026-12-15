package com.he.cheatclient.module;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.module.misc.Panic;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.setting.Settings;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

public abstract class Module {
    public final String name;
    public final String description;
    public final Category category;
    public ModuleTag tag = ModuleTag.UTILITY;
    public final Settings settings = new Settings();
    public final KeybindSetting bind = settings.add(new KeybindSetting("Bind", GLFW.GLFW_KEY_UNKNOWN));

    protected final MinecraftClient mc = MinecraftClient.getInstance();

    private boolean enabled;

    protected Module(String name, String description, Category category) {
        this.name = name;
        this.description = description;
        this.category = category;
    }

    protected <S extends Setting<?>> S add(S setting) {
        return settings.add(setting);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean value) {
        // Loading a config or a layout sets the same state again; no toast for that.
        if (enabled == value) {
            return;
        }
        // All enable paths, including ClickGUI, the HUD editor and direct calls.
        if (value && CheatClient.MODULES != null) {
            Panic panic = CheatClient.MODULES.get(Panic.class);
            if (panic != null && panic.isEnabled() && panic != this) {
                return;
            }
        }
        // Toasts for every toggle; the widget decides whether it is visible.
        try {
            com.he.cheatclient.module.render.Notifications.push(
                    name + (value ? " включён" : " выключен"));
        } catch (Throwable ignored) {
        }
        enabled = value;
        if (value) {
            onEnable();
        } else {
            onDisable();
        }
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    /** Right-click on the module row in the ClickGUI. True means the click is consumed. */
    public boolean onModuleRightClick() {
        return false;
    }

    public void onEnable() {
    }

    public void onDisable() {
    }

    public void onTick() {
    }

    /** Runs before the client sends its movement packet; attacks must go here. */
    public void onTickStart() {
    }

    public void onFrame() {
    }

    public void onRender(WorldRenderContext context) {
    }

    public void onPacket(PacketEvent event) {
    }
}
