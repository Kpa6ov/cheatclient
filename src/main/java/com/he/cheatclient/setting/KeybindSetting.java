package com.he.cheatclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class KeybindSetting extends Setting<Integer> {
    public KeybindSetting(String name, int defaultKey) {
        super(name, defaultKey);
    }

    public boolean isBound() {
        // GLFW_KEY_UNKNOWN is -1; 0 is not a valid keyboard key either.
        return value > 0;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement json) {
        value = json.getAsInt();
    }

    @Override
    public String displayValue() {
        if (!isBound()) {
            return "None";
        }
        return InputUtil.fromKeyCode(new KeyInput(value, 0, 0)).getLocalizedText().getString();
    }
}
