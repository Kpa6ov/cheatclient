package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.setting.KeybindSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.entry.RegistryEntry;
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
        // Label and value share the row baseline; draw() would treat the baseline as the
        // ink top and push the label below the value. The text x comes from HudStyle so
        // the icon-to-text gap is the same on every row.
        int baseline = UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT);
        int textX = HudStyle.begin(context, x, y, width, icon, Theme.ACCENT);
        UiFont.HUD.drawBaseline(context, MinecraftClient.getInstance().textRenderer, label,
                textX, baseline, labelColor);
        HudStyle.end(context, x, y, width, value, valueColor);
        return y + HudStyle.HEIGHT + 2;
    }

    /** Active effects with the vanilla effect icon and a timer. */
    public static final class Potions extends HudWidget {
        private static final int ROW_WIDTH = 150;
        /** The vanilla effect sprite is drawn at 9x9, the gap comes from HudStyle. */
        private static final int ICON_WIDTH = 9;

        public Potions() {
            super("PotionsWidget", "Активные эффекты и их таймеры", -170, 30);
        }

        public int widgetWidth() {
            return ROW_WIDTH;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                effectRow(context, x, y, StatusEffects.SPEED, "Speed II", "1:24", Theme.TEXT, Theme.ACCENT);
                effectRow(context, x, y + HudStyle.HEIGHT + 2, StatusEffects.STRENGTH, "Strength",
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
                effectRow(context, x, rowY, effect.getEffectType(),
                        effect.getEffectType().value().getName().getString(), time, Theme.TEXT,
                        effect.isAmbient() ? 0xFF9A9DA6 : Theme.ACCENT);
                rowY += HudStyle.HEIGHT + 2;
                shown++;
            }
            setRows(shown);
        }

        /** Pill, then the vanilla effect sprite (9x9), then the name and the timer. */
        private static void effectRow(DrawContext context, int x, int y, RegistryEntry<StatusEffect> type,
                                      String label, String value, int labelColor, int valueColor) {
            Theme.rounded(context, x, y, ROW_WIDTH, HudStyle.HEIGHT, HudStyle.RADIUS, 0x8A0B0C10);
            Theme.border(context, x, y, ROW_WIDTH, HudStyle.HEIGHT, HudStyle.RADIUS, 0x22FFFFFF);
            int iconX = x + HudStyle.PADDING;
            int iconY = y + Math.round((HudStyle.HEIGHT - ICON_WIDTH) / 2f);
            if (!drawEffectIcon(context, type, iconX, iconY)) {
                // Fallback to the previous coloured square when the sprite is unavailable.
                int squareY = y + (HudStyle.HEIGHT - 8) / 2;
                Theme.rounded(context, iconX, squareY, 8, 8, 2, 0xFF000000 | type.value().getColor());
            }
            // Name and timer are drawn from the same baseline, so the row never drifts.
            // The text starts one HudStyle.ICON_GAP after the sprite, measured by the
            // same helper every other pill uses.
            int baseline = UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT);
            int textX = HudStyle.textX(iconX, ICON_WIDTH);
            UiFont.HUD.drawBaseline(context, MinecraftClient.getInstance().textRenderer, label,
                    textX, baseline, labelColor);
            UiFont.HUD.drawRightBaseline(context, MinecraftClient.getInstance().textRenderer, value,
                    x + ROW_WIDTH - HudStyle.PADDING, baseline, valueColor);
        }

        /**
         * Draws the same mob-effect sprite InGameHud draws in the HUD/inventory: the
         * 18x18 texture from the GUI atlas, scaled down to 9x9.
         * Returns false when the sprite cannot be resolved so the caller can fall back.
         */
        private static boolean drawEffectIcon(DrawContext context, RegistryEntry<StatusEffect> type,
                                              int x, int y) {
            try {
                context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, InGameHud.getEffectTexture(type),
                        x, y, ICON_WIDTH, ICON_WIDTH);
                return true;
            } catch (RuntimeException unavailable) {
                return false;
            }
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
