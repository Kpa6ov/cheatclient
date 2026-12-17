package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.KeybindSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

/** The Center shortcut is distinct from the widget toggle and Fight Tracker gesture. */
public final class StatisticsCenterEntry {
    private static final String SETTING = "Statistics Center Key";
    private StatisticsCenterEntry() {}
    public static KeybindSetting binding() { return new KeybindSetting(SETTING, GLFW.GLFW_KEY_UNKNOWN); }
    public static KeybindSetting binding(Module widget) {
        return widget != null && widget.settings.get(SETTING) instanceof KeybindSetting bind ? bind : null;
    }
    public static boolean handle(MinecraftClient client, Module widget, int key) {
        KeybindSetting bind=binding(widget);
        if(client==null || client.currentScreen!=null || bind==null || !validKey(key) || bind.get()!=key) return false;
        open(client,null);
        return true;
    }
    public static boolean validKey(int key) {
        return key>=GLFW.GLFW_KEY_SPACE && key<=GLFW.GLFW_KEY_LAST
            && key!=GLFW.GLFW_KEY_RIGHT_SHIFT && key!=GLFW.GLFW_KEY_ESCAPE;
    }
    public static void open(MinecraftClient client, Screen previous) {
        if (client!=null && client.currentScreen==previous)
            client.setScreen(new StatisticsCenterScreen(previous));
    }
}
