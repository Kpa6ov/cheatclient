package com.he.cheatclient.gui;

import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.setting.SpearItemsSetting;
import com.he.cheatclient.setting.StringListSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/** One module setting, drawn as a mockup-style row. */
final class SettingRow {
    private static final int[] CHANNEL_COLORS = {0xFFE05A5A, 0xFF6BD98A, 0xFF5A8CE0, 0xFFE8E8EC};

    private final com.he.cheatclient.module.Module owner;
    private final Setting<?> setting;
    private int x;
    private int y;
    private int w;
    private int baseH;
    private int labelW;
    private int valueW;
    private int trackX;
    private int trackY;
    private int trackW;
    private final int[] channelX = new int[4];
    private final int[] channelY = new int[4];
    private final int[] channelW = new int[4];
    private final Anim hover = new Anim(0f, 120f);
    private final Anim check = new Anim(0f, 160f);
    private GuiMetrics m = GuiMetrics.of(1f);

    private boolean colorOpen;
    private boolean numberDrag;
    private int dragChannel = -1;
    private boolean listening;
    private boolean editing;
    private final StringBuilder editBuffer = new StringBuilder();
    private boolean editReplaceAll;
    private static SettingRow activeEditor;

    SettingRow(com.he.cheatclient.module.Module owner, Setting<?> setting) {
        this.owner = owner;
        this.setting = setting;
    }

    Setting<?> setting() {
        return setting;
    }

    /** Top edge of this row, used to place a group header above it. */
    int top() {
        return y;
    }

    /** Hint for the row under the cursor, or null when the cursor is elsewhere. */
    SettingHints.Hint hintAt(double mouseX, double mouseY) {
        if (editing || !inside(mouseX, mouseY, x, y, w, baseH)) {
            return null;
        }
        String text = SettingHints.of(owner, setting.name);
        return text == null ? null : new SettingHints.Hint(setting.name, text);
    }

    void layout(int x, int y, int w, GuiMetrics m) {
        this.m = m;
        this.x = x;
        this.y = y;
        this.w = w;
        this.baseH = m.rowH;
        this.labelW = GuiMetrics.clamp(Math.round(w * 0.36f), m.dp(54), m.dp(106));
        this.valueW = m.dp(30);
        this.trackX = x + labelW + m.dp(9);
        this.trackW = Math.max(m.dp(20), w - labelW - valueW - m.dp(18));
        this.trackY = y + baseH / 2 - m.dp(3) / 2;
        int channelH = channelHeight();
        for (int i = 0; i < 4; i++) {
            channelX[i] = x + m.dp(12);
            channelW[i] = Math.max(m.dp(18), w - m.dp(12) - valueW - m.dp(9));
            channelY[i] = y + baseH + i * channelH + channelH / 2 - m.dp(1);
        }
    }

    private int channelHeight() {
        return Math.max(m.dp(11), m.rowH - m.dp(2));
    }

    /**
     * Numbers and RGBA values keep the compact 30 dp column so sliders stay
     * put; words (mode names, keybinds, string lists) may use the free row
     * width up to the label.
     */
    private int textValueW() {
        return Math.max(valueW, w - labelW - m.dp(9));
    }

    int height(GuiMetrics m) {
        if (setting instanceof ColorSetting && colorOpen) {
            return baseH + 4 * channelHeight() + m.dp(2);
        }
        return baseH;
    }

    void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        boolean hovered = inside(mouseX, mouseY, x, y, w, baseH);
        hover.target(hovered ? 1f : 0f);
        float hoverValue = hover.value();
        if (hoverValue > 0.01f) {
            int baseAlpha = (Theme.MODULE_HOVER >>> 24) & 0xFF;
            Theme.rounded(context, x, y, w, baseH, m.radius(2),
                    Theme.alpha(Theme.MODULE_HOVER, Math.round(baseAlpha * hoverValue)));
        }

        var chat = clientChat();
        String shownLabel = SettingHints.label(owner, setting.name);
        if (chat != null) {
            if (setting == chat.soundFile) shownLabel = "Свой звук";
            else if (setting == chat.soundMode) shownLabel = "Звук уведомлений";
            else if (setting == chat.soundVolume) shownLabel = "Громкость";
            else if (setting == chat.showServer) shownLabel = "Показывать сервер";
            else if (setting == chat.openKey) shownLabel = "Открыть ClientChat";
        }
        String label = UiFont.BODY.trim(textRenderer, shownLabel, labelW);
        int textBaseline = UiFont.BODY.baselineInBox(y, baseH);

        if (setting instanceof BoolSetting bool) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            int checkSize = m.dp(13);
            check.target(bool.get() ? 1f : 0f);
            float checkValue = check.value();
            drawCheck(context, x + w - checkSize, y + (baseH - checkSize) / 2, checkSize, checkValue);
            return;
        }
        if (setting instanceof NumberSetting number) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            drawSlider(context, trackX, trackY, trackW, number.ratio());
            if (editing) {
                // The value itself breathes: a soft sine pulse on the text colour.
                // No caret, no underline, no background flash — the row stays put.
                int valueRight = x + w;
                double phase = (System.currentTimeMillis() % 900L) / 900.0;
                float pulse = (float) (0.5 + 0.5 * Math.sin(phase * Math.PI * 2.0));
                int alpha = 150 + Math.round(105f * pulse);
                String typed = editBuffer.toString();
                String shown = UiFont.BODY.trim(textRenderer, typed, valueW);
                drawRight(context, textRenderer, shown, valueRight, textBaseline,
                        Theme.alpha(Theme.ACCENT, alpha));
            } else {
                String value = UiFont.BODY.trim(textRenderer, numberValue(number), valueW);
                drawRight(context, textRenderer, value, x + w, textBaseline,
                        hovered && mouseX >= trackX + trackW ? Theme.ACCENT : Theme.TEXT);
            }
            return;
        }
        if (setting instanceof ModeSetting mode) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            String selected = mode.displayValue();
            if (chat != null && setting == chat.soundMode) {
                selected = switch (selected) {
                    case "Off" -> "Выкл";
                    case "Custom" -> "Свой";
                    default -> selected;
                };
            }
            String value = UiFont.BODY.trim(textRenderer, selected, textValueW());
            drawRight(context, textRenderer, value, x + w, textBaseline,
                    hovered ? Theme.ACCENT : Theme.TEXT);
            return;
        }
        if (setting instanceof KeybindSetting bind) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            String value = UiFont.BODY.trim(textRenderer,
                    listening ? "..." : bind.displayValue(), textValueW());
            drawRight(context, textRenderer, value, x + w, textBaseline,
                    listening ? Theme.ACCENT : Theme.TEXT);
            return;
        }
        if (setting instanceof ColorSetting color) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            int swatchW = m.dp(13);
            int swatchH = m.dp(9);
            int swatchX = x + w - swatchW;
            int swatchY = y + (baseH - swatchH) / 2;
            Theme.rounded(context, swatchX, swatchY, swatchW, swatchH, m.radius(2), Theme.BORDER);
            Theme.rounded(context, swatchX + 1, swatchY + 1, swatchW - 2, swatchH - 2,
                    m.radius(1), color.get());
            if (colorOpen) {
                renderChannels(context, textRenderer, color, mouseX, mouseY);
            }
            return;
        }

        UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
        String value = chat != null && setting == chat.soundFile ? "WAV / OGG…"
                : setting instanceof SpearItemsSetting items
                ? "Выбрано: " + items.get().size()
                : setting instanceof StringListSetting list
                ? list.get().size() + " записей"
                : chat != null && setting == chat.key ? "••••••" : setting.displayValue();
        value = UiFont.BODY.trim(textRenderer, value, textValueW());
        drawRight(context, textRenderer, value, x + w, textBaseline,
                hovered && (setting instanceof TextSetting
                        || setting instanceof StringListSetting list && list.editable())
                        ? Theme.ACCENT : Theme.TEXT_DIM);
    }

    private void renderChannels(DrawContext context, TextRenderer textRenderer, ColorSetting color, int mouseX, int mouseY) {
        String[] names = {"R", "G", "B", "A"};
        int channelH = channelHeight();
        for (int i = 0; i < 4; i++) {
            int top = y + baseH + i * channelH;
            int channelBaseline = UiFont.SMALL.baselineInBox(top, channelH);
            UiFont.SMALL.drawBaseline(context, textRenderer, names[i], x + m.dp(2), channelBaseline,
                    CHANNEL_COLORS[i] == 0xFFE8E8EC ? Theme.TEXT_DIM : CHANNEL_COLORS[i]);
            int value = channelValue(color, i);
            float ratio = value / 255f;
            drawSlider(context, channelX[i], channelY[i], channelW[i], ratio);
            if (dragChannel == i) {
                int halo = m.dp(7);
                Theme.rounded(context, channelX[i] + Math.round(channelW[i] * ratio) - m.dp(1),
                        channelY[i] - m.dp(2), halo, halo, m.radius(3), Theme.alpha(Theme.ACCENT, 40));
            }
            drawRight(context, textRenderer, String.valueOf(value), x + w, channelBaseline, Theme.TEXT);
        }
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!inside(mouseX, mouseY, x, y, w, heightForClick())) {
            return false;
        }
        if (setting instanceof ColorSetting color && colorOpen) {
            for (int i = 0; i < 4; i++) {
                if (inside(mouseX, mouseY, channelX[i], channelY[i] - m.dp(4), channelW[i], m.dp(9))) {
                    dragChannel = i;
                    setColorChannel(color, i, mouseX);
                    return true;
                }
            }
        }
        if (mouseY >= y + baseH) {
            return true;
        }
        if (setting instanceof StringListSetting list) {
            if (button == 0 && list.editable()) {
                MinecraftClient client = MinecraftClient.getInstance();
                client.setScreen(list instanceof SpearItemsSetting items
                        ? new ItemPickerScreen(client.currentScreen, items)
                        : new StringListScreen(client.currentScreen, list));
                Theme.uiSound();
            }
            return true;
        }
        if (setting instanceof TextSetting text) {
            if (button == 0) {
                MinecraftClient client = MinecraftClient.getInstance();
                if (text instanceof CrosshairSettingsLink) {
                    if (CrosshairSettingsLink.open(client)) Theme.uiSound();
                    return true;
                }
                if (text instanceof OverheadSettingsLink) {
                    if (OverheadSettingsLink.open(client)) Theme.uiSound();
                    return true;
                }
                var sound = soundOwner();
                client.setScreen(sound == null
                        ? new TextInputScreen(client.currentScreen, text)
                        : new ClientChatSoundScreen(client.currentScreen, sound));
                Theme.uiSound();
            }
            return true;
        }
        if (setting instanceof BoolSetting bool) {
            if (button == 0) {
                bool.toggle();
                Theme.uiSound();
            }
            return true;
        }
        if (setting instanceof NumberSetting number) {
            if (button == 0) {
                if (mouseX >= trackX + trackW) {
                    beginEdit(number);
                    return true;
                }
                if (editing) {
                    editing = false;
                }
                numberDrag = true;
                setNumber(number, mouseX);
            }
            return true;
        }
        if (setting instanceof ModeSetting mode) {
            if (button == 0) {
                mode.cycle();
                Theme.uiSound();
            } else if (button == 1) {
                String[] modes = mode.modes();
                mode.set(modes[(mode.index() + modes.length - 1) % modes.length]);
                Theme.uiSound();
            }
            return true;
        }
        if (setting instanceof KeybindSetting) {
            if (button == 0) {
                listening = !listening;
                Theme.uiSound();
            }
            return true;
        }
        if (setting instanceof ColorSetting) {
            if (button == 0) {
                colorOpen = !colorOpen;
                Theme.uiSound();
            }
            return true;
        }
        return true;
    }

    boolean mouseDragged(double mouseX, double mouseY) {
        if (setting instanceof NumberSetting number && numberDrag) {
            setNumber(number, mouseX);
            return true;
        }
        if (setting instanceof ColorSetting color && dragChannel >= 0) {
            setColorChannel(color, dragChannel, mouseX);
            return true;
        }
        return false;
    }

    void mouseReleased() {
        numberDrag = false;
        dragChannel = -1;
    }

    boolean visible() {
        return setting.visible();
    }

    private static com.he.cheatclient.module.extras.ClientChat clientChat() {
        var modules = com.he.cheatclient.CheatClient.MODULES;
        return modules == null ? null : modules.get(com.he.cheatclient.module.extras.ClientChat.class);
    }

    private com.he.cheatclient.module.extras.ClientChat soundOwner() {
        var chat = clientChat();
        return chat != null && chat.soundFile == setting ? chat : null;
    }

    /** A File row opens the list in the editor instead of renaming the file. */
    private boolean openFileIfFileRow() {
        if (!(setting instanceof com.he.cheatclient.setting.TextSetting text)) {
            return false;
        }
        if (!text.name.equalsIgnoreCase("File")) {
            return false;
        }
        try {
            java.nio.file.Path path = java.nio.file.Path.of(text.get());
            if (!path.isAbsolute()) {
                path = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve(path);
            }
            if (java.nio.file.Files.notExists(path)) {
                java.nio.file.Files.createDirectories(path.getParent());
                java.nio.file.Files.writeString(path, "# one line per entry`n", java.nio.charset.StandardCharsets.UTF_8);
            }
            java.awt.Desktop.getDesktop().open(path.toFile());
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    boolean keyPressed(KeyInput input) {
        if (editing) {
            int key = input.key();
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commitEdit();
                return true;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                editing = false;
                if (activeEditor == this) {
                    activeEditor = null;
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (editBuffer.length() > 0) {
                    editBuffer.setLength(editBuffer.length() - 1);
                }
                editReplaceAll = false;
                return true;
            }
            return true;
        }
        if (!listening || !(setting instanceof KeybindSetting bind)) {
            return false;
        }
        listening = false;
        int key = input.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            return true;
        }
        bind.set(key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE
                ? GLFW.GLFW_KEY_UNKNOWN
                : key);
        Theme.uiSound();
        return true;
    }

    private void beginEdit(NumberSetting number) {
        // Only one row may edit at a time; the previous one closes without saving.
        SettingRow active = activeEditor;
        if (active != null && active != this) {
            active.cancelEdit();
        }
        activeEditor = this;
        editing = true;
        editReplaceAll = true;
        editBuffer.setLength(0);
        editBuffer.append(numberValue(number));
        Theme.uiSound();
    }

    /** Closes the editor and drops whatever was typed. */
    private void cancelEdit() {
        editing = false;
        Theme.uiSound();
    }

    /** Typed digits go straight into the row; the first one clears the old value. */
    boolean charTyped(net.minecraft.client.input.CharInput input) {
        if (!editing) {
            return false;
        }
        String typed = input.asString();
        if (typed.isEmpty()) {
            return true;
        }
        char c = typed.charAt(0);
        if (c == ',') {
            c = '.';
        }
        if (!Character.isDigit(c) && c != '.' && c != '-') {
            return true;
        }
        if (editReplaceAll) {
            editBuffer.setLength(0);
            editReplaceAll = false;
        }
        editBuffer.append(c);
        return true;
    }

    private void commitEdit() {
        if (setting instanceof NumberSetting number) {
            try {
                String raw = editBuffer.toString().trim();
                if (!raw.isEmpty() && !raw.equals("-") && !raw.equals(".")) {
                    number.set(Double.parseDouble(raw));
                    if (com.he.cheatclient.CheatClient.CONFIG != null) {
                        com.he.cheatclient.CheatClient.CONFIG.save();
                    }
                }
            } catch (NumberFormatException ignored) {
                // Garbage keeps the previous value rather than writing NaN.
            }
        }
        editing = false;
        if (activeEditor == this) {
            activeEditor = null;
        }
        Theme.uiSound();
    }

    boolean isEditing() {
        return editing;
    }

    void cancelInteractions() {
        listening = false;
        numberDrag = false;
        dragChannel = -1;
        editing = false;
        if (activeEditor == this) {
            activeEditor = null;
        }
    }

    boolean isListening() {
        return listening;
    }

    private int heightForClick() {
        if (setting instanceof ColorSetting && colorOpen) {
            return baseH + 4 * channelHeight() + m.dp(2);
        }
        return baseH;
    }

    private void setNumber(NumberSetting number, double mouseX) {
        float ratio = (float) Math.max(0, Math.min(1, (mouseX - trackX) / (double) trackW));
        number.set(number.min + ratio * (number.max - number.min));
    }

    private void setColorChannel(ColorSetting color, int channel, double mouseX) {
        float ratio = (float) Math.max(0, Math.min(1,
                (mouseX - channelX[channel]) / (double) channelW[channel]));
        color.setChannel(channel, Math.round(ratio * 255));
    }

    private static int channelValue(ColorSetting color, int channel) {
        return switch (channel) {
            case 0 -> color.red();
            case 1 -> color.green();
            case 2 -> color.blue();
            default -> color.alpha();
        };
    }

    private void drawSlider(DrawContext context, int x, int y, int width, float ratio) {
        int thickness = Math.max(1, m.dp(3));
        int radius = m.radius(1);
        Theme.rounded(context, x, y, width, thickness, radius, Theme.SLIDER_BG);
        int filled = Math.round(width * Math.max(0, Math.min(1, ratio)));
        if (filled > 2) {
            Theme.rounded(context, x, y, filled, thickness, radius, Theme.ACCENT);
        }
        int knobSize = m.dp(14);
        float knobRadius = knobSize / 2f;
        float knobX = Math.max(x + knobRadius, Math.min(x + width - knobRadius, x + filled));
        Theme.knob(context, Math.round(knobX), y + thickness / 2, knobSize, Theme.ACCENT);
    }

    private void drawCheck(DrawContext context, int x, int y, int size, float value) {
        int radius = m.radius(Theme.RADIUS <= 2 ? 1 : 3);
        Theme.rounded(context, x, y, size, size, radius,
                Theme.mix(Theme.SLIDER_BG, Theme.ACCENT, value));
        if (value < 0.99f) {
            Theme.border(context, x, y, size, size, radius,
                    Theme.alpha(Theme.TEXT_DIM, Math.round(80f * (1f - value))));
        }
        Theme.check(context, x + 1, y + 1, Math.max(1, size - 2),
                Theme.alpha(0xFF0B0C0F, Math.round(255f * value)));
    }

    private static String numberValue(NumberSetting number) {
        if (number.step >= 1) {
            return String.valueOf(Math.round(number.get()));
        }
        return String.format(Locale.ROOT, number.step >= 0.1 ? "%.1f" : "%.2f", number.get());
    }

    private static void drawRight(DrawContext context, TextRenderer textRenderer, String value,
                                  int right, float baselineY, int color) {
        UiFont.BODY.drawRightBaseline(context, textRenderer, value, right, baselineY, color);
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }
}
