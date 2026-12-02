package com.he.cheatclient.gui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.Click;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Standalone HUD layout screen. The ClickGUI closes and this takes over, so the
 * elements can be dragged without the module list sitting on top of them.
 */
public class HudEditScreen extends Screen {
    private final Screen parent;

    public HudEditScreen(Screen parent) {
        super(Text.literal("HUD"));
        this.parent = parent;
        HudEditor.setOpen(true);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        UiFont.setScale(1f);
        context.fill(0, 0, width, height, 0x8A000000);
        GuiMetrics metrics = GuiMetrics.of(1f);
        UiFont.TAB_BOLD.draw(context, textRenderer, "HUD — расстановка", 16, 14, Theme.TEXT);
        UiFont.SMALL.draw(context, textRenderer,
                "Тяни элементы мышью · Esc — сохранить и выйти · H — вернуть список модулей",
                16, 32, Theme.TEXT_DIM);
        HudEditor.render(context, mouseX, mouseY, metrics);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        HudEditor.click(click.x(), click.y());
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        HudEditor.drag(click.x(), click.y());
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        HudEditor.release();
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_H) {
            HudEditor.setOpen(false);
            HudEditor.release();
            if (com.he.cheatclient.CheatClient.CONFIG != null) {
                com.he.cheatclient.CheatClient.CONFIG.save();
            }
            client.setScreen(null);
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void close() {
        HudEditor.setOpen(false);
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
