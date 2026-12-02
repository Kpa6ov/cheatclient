package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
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

/** Combat-side readouts: active potions, item cooldowns and module keybinds. */
public final class CombatWidgets {
    private CombatWidgets() {
    }

    private static void line(DrawContext context, String left, String right, int x, int y,
                             int width, int leftColor, int rightColor) {
        var tr = MinecraftClient.getInstance().textRenderer;
        UiFont.SMALL.draw(context, tr, left, x, y, leftColor);
        UiFont.SMALL_BOLD.drawRight(context, tr, right, x + width, y, rightColor);
    }

    /** Active effects with the seconds left. */
    public static final class Potions extends HudWidget {
        public Potions() {
            super("PotionsWidget", "Активные эффекты и их таймеры", -170, 40);
        }

        public int widgetWidth() {
            return 132;
        }

        public int widgetHeight() {
            return 14;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                line(context, "Speed II", "1:24", x, y, widgetWidth(), Theme.TEXT, Theme.ACCENT);
                line(context, "Strength", "0:41", x, y + 12, widgetWidth(), Theme.TEXT, Theme.ACCENT);
                return;
            }
            int row = 0;
            for (StatusEffectInstance effect : mc.player.getStatusEffects()) {
                if (row > 5) {
                    break;
                }
                int seconds = effect.getDuration() / 20;
                String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
                int rowY = y + row * 12;
                int color = effect.getEffectType().value().getColor();
                Theme.rounded(context, x, rowY, 9, 9, 2, 0xFF000000 | color);
                int secondsText = effect.getDuration() / 20;
                line(context, effect.getEffectType().value().getName().getString(), time,
                        x + 12, rowY, widgetWidth() - 12, Theme.TEXT,
                        effect.isAmbient() ? 0xFF9A9DA6 : Theme.ACCENT);
                row++;
            }
        }
    }

    /** Hotbar items that are still on cooldown. */
    public static final class Cooldowns extends HudWidget {
        public Cooldowns() {
            super("CooldownsWidget", "Кулдауны предметов в хотбаре", -170, 70);
        }

        public int widgetWidth() {
            return 132;
        }

        public int widgetHeight() {
            return 14;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                line(context, "Ender Pearl", "3.2s", x, y, widgetWidth(), Theme.TEXT, 0xFFE0C05A);
                line(context, "Wind Charge", "0.8s", x, y + 12, widgetWidth(), Theme.TEXT, 0xFFE0C05A);
                return;
            }
            var manager = mc.player.getItemCooldownManager();
            int row = 0;
            for (int slot = 0; slot < 9 && row < 6; slot++) {
                ItemStack stack = mc.player.getInventory().getStack(slot);
                if (stack.isEmpty() || !manager.isCoolingDown(stack)) {
                    continue;
                }
                float progress = manager.getCooldownProgress(stack, 0.0f);
                String name = stack.getName().getString();
                String time = String.format(Locale.ROOT, "%.1fs", (1.0f - progress) * 20.0f);
                line(context, name, time, x, y + row * 12, widgetWidth(), Theme.TEXT, 0xFFE0C05A);
                row++;
            }
        }
    }

    /** Enabled modules that answer to a key. */
    public static final class Keybinds extends HudWidget {
        public Keybinds() {
            super("KeybindsWidget", "Клавиши включённых модулей", -170, 100);
        }

        public int widgetWidth() {
            return 140;
        }

        public int widgetHeight() {
            return 14;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                line(context, "KillAura", "R", x, y, widgetWidth(), Theme.TEXT, Theme.ACCENT);
                line(context, "SpearSwap", "V", x, y + 12, widgetWidth(), Theme.TEXT, Theme.ACCENT);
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
            int row = 0;
            for (String[] entry : entries) {
                if (row > 6) {
                    break;
                }
                line(context, entry[0], entry[1], x, y + row * 12, widgetWidth(), Theme.TEXT, Theme.ACCENT);
                row++;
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
