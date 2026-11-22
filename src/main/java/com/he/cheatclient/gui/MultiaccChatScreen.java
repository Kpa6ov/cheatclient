package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.module.misc.Multiacc;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** One chat box that sends the same line from every connected account. */
public class MultiaccChatScreen extends Screen {
    private final MultiSessionManager manager;

    private TextFieldWidget field;
    private String status = "";

    public MultiaccChatScreen() {
        super(Text.literal("Multiacc chat"));
        Multiacc module = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(Multiacc.class);
        this.manager = module == null ? null : module.manager();
    }

    @Override
    protected void init() {
        int fieldWidth = Math.min(400, width - 40);
        field = new TextFieldWidget(textRenderer, (width - fieldWidth) / 2, height - 48, fieldWidth, 18,
                Text.literal("Message"));
        field.setMaxLength(256);
        field.setPlaceholder(Text.literal("message to all accounts"));
        addDrawableChild(field);
        setInitialFocus(field);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0x6A000000);
        int boxWidth = Math.min(400, width - 40);
        int boxX = (width - boxWidth) / 2;
        int boxY = height - 92;
        context.fill(boxX, boxY, boxX + boxWidth, boxY + 64, Theme.BACKGROUND);
        Theme.border(context, boxX, boxY, boxWidth, 64, Theme.BORDER);
        UiFont.TAB_BOLD.draw(context, textRenderer, "Chat from all accounts", boxX + 8, boxY + 8, Theme.TEXT);
        UiFont.SMALL.draw(context, textRenderer, "Enter sends from every connected account",
                boxX + 8, boxY + 23, Theme.TEXT_DIM);
        if (!status.isEmpty()) {
            UiFont.SMALL.draw(context, textRenderer, status, boxX + 8, boxY + 38, Theme.MODULE_ON);
        }
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) {
            String message = field.getText().trim();
            if (message.isEmpty()) {
                return true;
            }
            status = manager == null ? "Multiacc is off" : manager.chat(message, true);
            field.setText("");
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
