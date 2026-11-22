package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.module.misc.Multiacc;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Account roster: add nicknames, connect, switch, disconnect. */
public class MultiaccScreen extends Screen {
    private static final int CARD_W = 284;
    private static final int CARD_H = 232;
    private static final int ROW_H = 16;
    private static final int MAX_ROWS = 5;
    private static final int MENU_ROW_H = 14;

    private final Multiacc module;
    private final MultiSessionManager manager;
    private final Screen parent;

    private int cardX;
    private int cardY;
    private int listY;

    private TextFieldWidget serverField;
    private TextFieldWidget nameField;

    private String status = "";

    private String menuName;
    private int menuX;
    private int menuY;
    private int menuWidth;
    private final List<String> menuLabels = new ArrayList<>();
    private final List<Runnable> menuActions = new ArrayList<>();

    public MultiaccScreen() {
        this(null);
    }

    public MultiaccScreen(Screen parent) {
        super(Text.literal("Multiacc"));
        this.parent = parent;
        this.module = CheatClient.MODULES.get(Multiacc.class);
        this.manager = module == null ? null : module.manager();
    }

    @Override
    protected void init() {
        if (module == null) {
            return;
        }
        cardX = (width - CARD_W) / 2;
        cardY = Math.max(6, (height - CARD_H) / 2);

        serverField = new TextFieldWidget(textRenderer, cardX + 52, cardY + 26, CARD_W - 60, 16, Text.literal("Server"));
        serverField.setMaxLength(128);
        serverField.setText(module.server.get());
        serverField.setPlaceholder(Text.literal("host:port (empty = current server)"));
        serverField.setChangedListener(text -> module.server.set(text.trim()));
        addDrawableChild(serverField);

        addDrawableChild(ButtonWidget.builder(Text.literal("Connect all"), button -> connectAll())
                .dimensions(cardX + 8, cardY + 48, 100, 16).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Stop all"), button -> stopAll())
                .dimensions(cardX + 114, cardY + 48, 80, 16).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Chat all"), button -> client.setScreen(new MultiaccChatScreen()))
                .dimensions(cardX + 200, cardY + 48, 76, 16).build());

        listY = cardY + 76;

        nameField = new TextFieldWidget(textRenderer, cardX + 8, cardY + CARD_H - 48, CARD_W - 64, 16, Text.literal("Nickname"));
        nameField.setMaxLength(16);
        nameField.setPlaceholder(Text.literal("nickname"));
        addDrawableChild(nameField);

        addDrawableChild(ButtonWidget.builder(Text.literal("Add"), button -> addAccount())
                .dimensions(cardX + CARD_W - 52, cardY + CARD_H - 48, 44, 16).build());
    }

    private void connectAll() {
        if (!module.isEnabled()) {
            status = "Enable Multiacc first (left-click it in the ClickGUI)";
            return;
        }
        status = module.connect("all");
    }

    private void stopAll() {
        if (manager == null) {
            return;
        }
        manager.stopAll();
        status = "All accounts stopped";
    }

    private void addAccount() {
        if (!module.isEnabled()) {
            status = "Enable Multiacc first (left-click it in the ClickGUI)";
            return;
        }
        String result = module.addAccount(nameField.getText().trim());
        status = result;
        if (result.startsWith("Added")) {
            nameField.setText("");
        }
    }

    private List<String> roster() {
        return module == null ? List.of() : module.accounts.get();
    }

    private int accountAt(double mouseX, double mouseY) {
        List<String> roster = roster();
        for (int index = 0; index < Math.min(roster.size(), MAX_ROWS); index++) {
            int rowY = listY + index * ROW_H;
            if (mouseX >= cardX + 6 && mouseX < cardX + CARD_W - 6 && mouseY >= rowY && mouseY < rowY + ROW_H) {
                return index;
            }
        }
        return -1;
    }

    private String statusOf(GameSession session) {
        if (session == null) {
            return "offline";
        }
        if (!session.playable()) {
            return "loading";
        }
        if (session == manager.active()) {
            return "active";
        }
        return module.colorOf(session) == Multiacc.OTHER_SERVER_COLOR ? "other server" : "online";
    }

    private void openMenu(String name, double mouseX, double mouseY) {
        menuName = name;
        menuLabels.clear();
        menuActions.clear();

        GameSession session = manager.find(name);
        if (!module.isEnabled()) {
            menu(Text.literal("Enable Multiacc first"), null);
        } else if (session == null) {
            menu(Text.literal("Connect & switch"), () -> status = module.connectAndSwitch(name));
            menu(Text.literal("Connect in background"), () -> status = module.connect(name));
        } else {
            if (!session.playable()) {
                menu(Text.literal("Switch when ready"), () -> status = module.connectAndSwitch(name));
            } else if (session != manager.active()) {
                menu(Text.literal("Switch to account"), () -> switchTo(name));
            }
            menu(Text.literal("Disconnect from server"), () -> status = manager.stop(name));
        }
        if (session == null && module.isEnabled()) {
            menu(Text.literal("Delete account"), () -> status = module.removeAccount(name));
        }

        menuWidth = 0;
        for (String label : menuLabels) {
            menuWidth = Math.max(menuWidth, UiFont.BODY.width(textRenderer, label));
        }
        menuWidth += 16;
        int menuHeight = menuLabels.size() * MENU_ROW_H + 4;
        menuX = (int) Math.max(2, Math.min(mouseX, width - menuWidth - 2));
        menuY = (int) Math.max(2, Math.min(mouseY, height - menuHeight - 2));
    }

    private void menu(Text label, Runnable action) {
        menuLabels.add(label.getString());
        menuActions.add(action);
    }

    private void switchTo(String name) {
        GameSession target = manager.find(name);
        if (target == null || !target.playable()) {
            status = name + " is still loading";
            return;
        }
        if (target == manager.active()) {
            status = name + " is already active";
            return;
        }
        manager.switchTo(name);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0x6A000000);
        if (module == null) {
            return;
        }

        context.fill(cardX, cardY, cardX + CARD_W, cardY + CARD_H, Theme.BACKGROUND);
        Theme.border(context, cardX, cardY, CARD_W, CARD_H, Theme.BORDER);
        UiFont.TAB_BOLD.draw(context, textRenderer, "Multiacc", cardX + 8, cardY + 7, Theme.TEXT);
        UiFont.BODY.draw(context, textRenderer, "Server", cardX + 8, cardY + 30, Theme.TEXT_DIM);

        super.render(context, mouseX, mouseY, delta);

        List<String> roster = roster();
        if (roster.isEmpty()) {
            UiFont.SMALL.draw(context, textRenderer, "No accounts yet, add a nickname below",
                    cardX + 10, listY + 3, Theme.TEXT_DIM);
        }
        for (int index = 0; index < Math.min(roster.size(), MAX_ROWS); index++) {
            String name = roster.get(index);
            GameSession session = manager.find(name);
            int color = module.colorOf(session);
            int rowY = listY + index * ROW_H;
            boolean hovered = mouseX >= cardX + 6 && mouseX < cardX + CARD_W - 6 && mouseY >= rowY && mouseY < rowY + ROW_H;
            if (hovered) {
                context.fill(cardX + 6, rowY, cardX + CARD_W - 6, rowY + ROW_H - 1, Theme.MODULE_HOVER);
            }
            context.fill(cardX + 10, rowY + 5, cardX + 16, rowY + 11, color);
            UiFont.BODY.draw(context, textRenderer, name, cardX + 22, rowY + 4, color);

            String statusText = statusOf(session);
            int statusWidth = UiFont.SMALL.width(textRenderer, statusText);
            UiFont.SMALL.draw(context, textRenderer, statusText,
                    cardX + CARD_W - 12 - statusWidth, rowY + 4, Theme.TEXT_DIM);
        }

        UiFont.BODY.draw(context, textRenderer, "Add account", cardX + 8, cardY + CARD_H - 64, Theme.TEXT_DIM);

        String hint = module.isEnabled()
                ? "Left-click: connect & switch   Right-click: actions"
                : "Enable Multiacc first (left-click it in the ClickGui)";
        UiFont.SMALL.draw(context, textRenderer, hint, cardX + 8, cardY + CARD_H - 24, Theme.TEXT_DIM);
        if (!status.isEmpty()) {
            UiFont.SMALL.draw(context, textRenderer, status, cardX + 8, cardY + CARD_H - 12, Theme.MODULE_ON);
        }

        renderMenu(context, mouseX, mouseY);
    }

    private void renderMenu(DrawContext context, int mouseX, int mouseY) {
        if (menuName == null) {
            return;
        }
        int menuHeight = menuLabels.size() * MENU_ROW_H + 4;
        context.fill(menuX, menuY, menuX + menuWidth, menuY + menuHeight, Theme.BACKGROUND);
        Theme.border(context, menuX, menuY, menuWidth, menuHeight, Theme.BORDER);
        for (int index = 0; index < menuLabels.size(); index++) {
            int rowY = menuY + 2 + index * MENU_ROW_H;
            boolean hovered = mouseX >= menuX && mouseX < menuX + menuWidth && mouseY >= rowY && mouseY < rowY + MENU_ROW_H;
            if (hovered) {
                context.fill(menuX + 1, rowY, menuX + menuWidth - 1, rowY + MENU_ROW_H, Theme.MODULE_HOVER);
            }
            UiFont.BODY.draw(context, textRenderer, menuLabels.get(index), menuX + 7, rowY + 3,
                    menuActions.get(index) == null ? Theme.TEXT_DIM : Theme.TEXT);
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (menuName != null) {
            int index = menuIndexAt(click.x(), click.y());
            Runnable action = index < 0 ? null : menuActions.get(index);
            menuName = null;
            menuLabels.clear();
            menuActions.clear();
            if (action != null) {
                action.run();
            }
            return true;
        }
        if (super.mouseClicked(click, doubled)) {
            return true;
        }
        int index = accountAt(click.x(), click.y());
        if (index < 0) {
            return false;
        }
        String name = roster().get(index);
        GameSession session = manager.find(name);
        if (click.button() == 1 || (session != null && session == manager.active())) {
            openMenu(name, click.x(), click.y());
        } else if (session == null) {
            status = module.isEnabled()
                    ? module.connectAndSwitch(name)
                    : "Enable Multiacc first (left-click it in the ClickGUI)";
        } else if (!session.playable()) {
            openMenu(name, click.x(), click.y());
        } else {
            switchTo(name);
        }
        return true;
    }

    private int menuIndexAt(double mouseX, double mouseY) {
        if (mouseX < menuX || mouseX >= menuX + menuWidth) {
            return -1;
        }
        for (int index = 0; index < menuLabels.size(); index++) {
            int rowY = menuY + 2 + index * MENU_ROW_H;
            if (mouseY >= rowY && mouseY < rowY + MENU_ROW_H) {
                return index;
            }
        }
        return -1;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ESCAPE && menuName != null) {
            menuName = null;
            menuLabels.clear();
            menuActions.clear();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void close() {
        CheatClient.CONFIG.save();
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
