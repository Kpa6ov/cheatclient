package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import org.lwjgl.glfw.GLFW;

/**`n * Movement keys keep working while an inventory or container screen is open.`n *`n * <p>Shift is deliberately NOT forwarded: vanilla reads it straight from the keyboard`n * for shift-click, and forwarding it here made the client send container clicks with a`n * stale shift state, so the server rolled the moved stack back.`n */
public class InventoryMove extends Module {
    public InventoryMove() {
        super("InventoryMove", "Walk, jump and sneak with a container open", Category.MOVEMENT);
    }

    /** Called before vanilla handles the key, while the screen still exists. */
    public void onKey(KeyInput input, int action) {
        if (!(mc.currentScreen instanceof HandledScreen<?>)) {
            return;
        }
        if (action == GLFW.GLFW_REPEAT) {
            return;
        }
        if (mc.currentScreen.getFocused() instanceof TextFieldWidget field && field.isActive()) {
            return;
        }

        boolean pressed = action != GLFW.GLFW_RELEASE;
        setIfMatches(mc.options.forwardKey, input, pressed);
        setIfMatches(mc.options.backKey, input, pressed);
        setIfMatches(mc.options.leftKey, input, pressed);
        setIfMatches(mc.options.rightKey, input, pressed);
        setIfMatches(mc.options.jumpKey, input, pressed);
        setIfMatches(mc.options.sprintKey, input, pressed);
    }

    @Override
    public void onDisable() {
        if (!(mc.currentScreen instanceof HandledScreen<?>)) {
            return;
        }
        release(mc.options.forwardKey);
        release(mc.options.backKey);
        release(mc.options.leftKey);
        release(mc.options.rightKey);
        release(mc.options.jumpKey);
        release(mc.options.sprintKey);
    }

    private static void setIfMatches(KeyBinding binding, KeyInput input, boolean pressed) {
        if (binding.matchesKey(input)) {
            binding.setPressed(pressed);
        }
    }

    private static void release(KeyBinding binding) {
        if (binding.isPressed()) {
            binding.setPressed(false);
        }
    }
}
