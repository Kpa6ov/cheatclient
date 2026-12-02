package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.setting.KeybindSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Combat-side readouts in the shared pill style: potions, cooldowns, keybinds. */
public final class CombatWidgets {
    private CombatWidgets() {
    }

    private static int row(DrawContext context, int x, int y, int width, HudStyle.Icon icon,
                           String label, String value, int labelColor, int valueColor) {
        HudStyle.begin(context, x, y, width, icon, Theme.ACCENT);
        UiFont.SMALL.draw(context, MinecraftClient.getInstance().textRenderer, label,
                x + HudStyle.PADDING + HudStyle.ICON + 2, y + 4, labelColor);
        HudStyle.end(context, x, y, width, value, valueColor);
        return y + HudStyle.HEIGHT + 2;
    }

    /** Active effects with a coloured square and a timer. */
    public static final class Potions extends HudWidget {
        public Potions() {
            super("PotionsWidget", "Активные эффекты и их таймеры", -170, 30);
        }

        public int widgetWidth() {
            return 150;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                row(context, x, y, 150, HudStyle.Icon.POTION, "Speed II", "1:24", Theme.TEXT, Theme.ACCENT);
                row(context, x, y + HudStyle.HEIGHT + 2, 150, HudStyle.Icon.POTION, "Strength",
                        "0:41", Theme.TEXT, Theme.ACCENT);
                setRows(2);
                return;
            }
            int rowY = y;
            int shown = 0;
            for (StatusEffectInstance effect : mc.player.getStatusEffects()) {
                if (shown > 5) {
                    break;
                }
                int seconds = effect.getDuration() / 20;
                String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
                HudStyle.begin(context, x, rowY, 150, HudStyle.Icon.POTION, Theme.ACCENT);
                int color = effect.getEffectType().value().getColor();
                Theme.rounded(context, x + HudStyle.PADDING, rowY + 4, 8, 8, 2, 0xFF000000 | color);
                UiFont.SMALL.draw(context, mc.textRenderer,
                        effect.getEffectType().value().getName().getString(),
                        x + HudStyle.PADDING + HudStyle.ICON + 6, rowY + 4, Theme.TEXT);
                HudStyle.end(context, x, rowY, 150, time,
                        effect.isAmbient() ? 0xFF9A9DA6 : Theme.ACCENT);
                rowY += HudStyle.HEIGHT + 2;
                shown++;
            }
            setRows(shown);
        }
    }

    /** Hotbar items that are still on cooldown. */
    public static final class Cooldowns extends HudWidget {
        public Cooldowns() {
            super("CooldownsWidget", "Кулдауны предметов в хотбаре", -170, 110);
        }

        public int widgetWidth() {
            return 150;
        }

        public int widgetHeight() {
            return Math.max(HudStyle.HEIGHT, dynamicHeight);
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                row(context, x, y, 150, HudStyle.Icon.CHEST, "Ender Pearl", "3.2s", Theme.TEXT, 0xFFE0C05A);
                row(context, x, y + HudStyle.HEIGHT + 2, 150, HudStyle.Icon.CHEST, "Wind Charge",
                        "0.8s", Theme.TEXT, 0xFFE0C05A);
                return;
            }
            var manager = mc.player.getItemCooldownManager();
            int rowY = y;
            int shown = 0;
            for (int slot = 0; slot < 9 && shown < 6; slot++) {
                ItemStack stack = mc.player.getInventory().getStack(slot);
                if (stack.isEmpty() || !manager.isCoolingDown(stack)) {
                    continue;
                }
                float progress = manager.getCooldownProgress(stack, 0.0f);
                net.minecraft.component.type.UseCooldownComponent use =
                        stack.get(net.minecraft.component.DataComponentTypes.USE_COOLDOWN);
                float total = use == null ? 1.0f : use.seconds();
                String time = String.format(Locale.ROOT, "%.1fs", progress * total);
                row(context, x, rowY, 150, HudStyle.Icon.CHEST, stack.getName().getString(), time,
                        Theme.TEXT, 0xFFE0C05A);
                rowY += HudStyle.HEIGHT + 2;
                shown++;
            }
            setRows(shown);
        }
    }

    /** Enabled modules that answer to a key. */
    public static final class Keybinds extends HudWidget {
        public Keybinds() {
            super("KeybindsWidget", "Клавиши включённых модулей", -170, 190);
        }

        public int widgetWidth() {
            return 150;
        }

        public int widgetHeight() {
            return Math.max(HudStyle.HEIGHT, dynamicHeight);
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                row(context, x, y, 150, HudStyle.Icon.LIST, "KillAura", "R", Theme.TEXT, Theme.ACCENT);
                row(context, x, y + HudStyle.HEIGHT + 2, 150, HudStyle.Icon.LIST, "SpearSwap",
                        "V", Theme.TEXT, Theme.ACCENT);
                return;
            }
            if (CheatClient.MODULES == null) {
                return;
            }
            List<String[]> entries = new ArrayList<>();
            for (var module : CheatClient.MODULES.all()) {
                if (!module.isEnabled()) {
                    continue;
                }
                for (var setting : module.settings.all()) {
                    if (setting instanceof KeybindSetting bind && bind.get() != GLFW.GLFW_KEY_UNKNOWN) {
                        entries.add(new String[]{module.name, keyName(bind.get())});
                    }
                }
            }
            int rowY = y;
            int shown = 0;
            for (String[] entry : entries) {
                if (shown > 6) {
                    break;
                }
                row(context, x, rowY, 150, HudStyle.Icon.KEY, entry[0], entry[1], Theme.TEXT, Theme.ACCENT);
                rowY += HudStyle.HEIGHT + 2;
                shown++;
            }
        }

        private static String keyName(int key) {
            String name = GLFW.glfwGetKeyName(key, 0);
            if (name == null || name.isBlank()) {
                name = switch (key) {
                    case GLFW.GLFW_KEY_LEFT_SHIFT -> "LSHIFT";
                    case GLFW.GLFW_KEY_RIGHT_SHIFT -> "RSHIFT";
                    case GLFW.GLFW_KEY_LEFT_CONTROL -> "LCTRL";
                    case GLFW.GLFW_KEY_RIGHT_CONTROL -> "RCTRL";
                    case GLFW.GLFW_KEY_LEFT_ALT -> "LALT";
                    case GLFW.GLFW_KEY_RIGHT_ALT -> "RALT";
                    case GLFW.GLFW_KEY_SPACE -> "SPACE";
                    case GLFW.GLFW_KEY_TAB -> "TAB";
                    default -> "K" + key;
                };
            }
            return name.toUpperCase(Locale.ROOT);
        }
    }
}
