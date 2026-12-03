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

/**
 * Combat-side readouts in the shared pill style: potions, cooldowns, keybinds.
 *
 * <p>Rows are only as wide as their content - padding, a 13 px icon slot, a 4 px gap,
 * the label, an 8 px gap, the right-aligned value and the padding - and every row of a
 * widget shares the width of its widest row, so the right edge stays straight without
 * a fixed widget width.</p>
 */
public final class CombatWidgets {
    /** Icon slot: the icon font advances exactly one em (13 px); the effect sprite fills it. */
    private static final int ICON_SLOT = HudStyle.ICON;
    /** Gap between the icon slot and the label. */
    private static final int ICON_GAP = 4;
    /** Gap between the label and the right-aligned value. */
    private static final int VALUE_GAP = 8;

    private CombatWidgets() {
    }

    /** One row's measured text pair: label on the left, value right-aligned. */
    private record Cell(String label, String value) {
    }

    /** Label x: padding, icon slot, gap. The same x every row of every widget uses. */
    private static int labelX(int x) {
        return x + HudStyle.PADDING + ICON_SLOT + ICON_GAP;
    }

    /** Actual row width: padding + icon slot + gap + label + gap + value + padding. */
    private static int rowWidth(String label, String value) {
        MinecraftClient client = MinecraftClient.getInstance();
        return HudStyle.PADDING + ICON_SLOT + ICON_GAP
                + UiFont.HUD.width(client.textRenderer, label)
                + VALUE_GAP
                + UiFont.HUD.width(client.textRenderer, value)
                + HudStyle.PADDING;
    }

    /** The one width shared by every row of a widget: the widest actual pair, nothing else. */
    private static int sharedWidth(List<Cell> cells) {
        int width = 0;
        for (Cell cell : cells) {
            width = Math.max(width, rowWidth(cell.label(), cell.value()));
        }
        return width;
    }

    private static int row(DrawContext context, int x, int y, int width, HudStyle.Icon icon,
                           String label, String value, int labelColor, int valueColor) {
        // The pill and the vertically centred icon glyph come from HudStyle. The label sits
        // at the dense-row x (13 px slot + 4 px gap), not at HudStyle.begin's default gap.
        HudStyle.begin(context, x, y, width, icon, Theme.ACCENT);
        int baseline = UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT);
        UiFont.HUD.drawBaseline(context, MinecraftClient.getInstance().textRenderer, label,
                labelX(x), baseline, labelColor);
        HudStyle.end(context, x, y, width, value, valueColor);
        return y + HudStyle.HEIGHT + 2;
    }

    /** Active effects with the vanilla effect icon and a timer. */
    public static final class Potions extends HudWidget {
        private int width;

        public Potions() {
            super("PotionsWidget", "Активные эффекты и их таймеры", -170, 30);
        }

        public int widgetWidth() {
            return width;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            List<EffectCell> entries = new ArrayList<>();
            if (preview) {
                entries.add(new EffectCell(StatusEffects.SPEED, "Speed II", "1:24",
                        Theme.TEXT, Theme.ACCENT));
                entries.add(new EffectCell(StatusEffects.STRENGTH, "Strength", "0:41",
                        Theme.TEXT, Theme.ACCENT));
            } else {
                for (StatusEffectInstance effect : mc.player.getStatusEffects()) {
                    if (entries.size() >= 6) {
                        break;
                    }
                    int seconds = effect.getDuration() / 20;
                    String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
                    entries.add(new EffectCell(effect.getEffectType(),
                            effect.getEffectType().value().getName().getString(), time, Theme.TEXT,
                            effect.isAmbient() ? 0xFF9A9DA6 : Theme.ACCENT));
                }
            }
            width = 0;
            for (EffectCell entry : entries) {
                width = Math.max(width, rowWidth(entry.label(), entry.value()));
            }
            int rowY = y;
            for (EffectCell entry : entries) {
                effectRow(context, x, rowY, width, entry);
                rowY += HudStyle.HEIGHT + 2;
            }
            setRows(entries.size());
        }

        /** Pill, the effect sprite in the 13 px icon slot, then name and timer on one baseline. */
        private static void effectRow(DrawContext context, int x, int y, int width, EffectCell entry) {
            Theme.rounded(context, x, y, width, HudStyle.HEIGHT, HudStyle.RADIUS, 0x8A0B0C10);
            Theme.border(context, x, y, width, HudStyle.HEIGHT, HudStyle.RADIUS, 0x22FFFFFF);
            int iconX = x + HudStyle.PADDING;
            int iconY = y + (HudStyle.HEIGHT - ICON_SLOT) / 2;
            if (!drawEffectIcon(context, entry.type(), iconX, iconY)) {
                // Fallback to the previous coloured square when the sprite is unavailable.
                int square = 8;
                Theme.rounded(context, iconX + (ICON_SLOT - square) / 2,
                        y + (HudStyle.HEIGHT - square) / 2, square, square, 2,
                        0xFF000000 | entry.type().value().getColor());
            }
            // Name and timer are drawn from the same baseline, so the row never drifts, and
            // the timer's right edge is exactly one padding inside the row.
            int baseline = UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT);
            UiFont.HUD.drawBaseline(context, MinecraftClient.getInstance().textRenderer,
                    entry.label(), labelX(x), baseline, entry.labelColor());
            UiFont.HUD.drawRightBaseline(context, MinecraftClient.getInstance().textRenderer,
                    entry.value(), x + width - HudStyle.PADDING, baseline, entry.valueColor());
        }

        /**
         * Draws the mob-effect sprite InGameHud draws in the HUD/inventory from the GUI
         * atlas, at the icon-slot size. Returns false when it cannot be resolved so the
         * caller can fall back.
         */
        private static boolean drawEffectIcon(DrawContext context, RegistryEntry<StatusEffect> type,
                                              int x, int y) {
            try {
                context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, InGameHud.getEffectTexture(type),
                        x, y, ICON_SLOT, ICON_SLOT);
                return true;
            } catch (RuntimeException unavailable) {
                return false;
            }
        }

        private record EffectCell(RegistryEntry<StatusEffect> type, String label, String value,
                                  int labelColor, int valueColor) {
        }
    }

    /** Hotbar items that are still on cooldown. */
    public static final class Cooldowns extends HudWidget {
        private int width;

        public Cooldowns() {
            super("CooldownsWidget", "Кулдауны предметов в хотбаре", -170, 110);
        }

        public int widgetWidth() {
            return width;
        }

        public int widgetHeight() {
            return Math.max(HudStyle.HEIGHT, dynamicHeight);
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            List<Cell> rows = new ArrayList<>();
            if (preview) {
                rows.add(new Cell("Ender Pearl", "3.2s"));
                rows.add(new Cell("Wind Charge", "0.8s"));
            } else {
                var manager = mc.player.getItemCooldownManager();
                for (int slot = 0; slot < 9 && rows.size() < 6; slot++) {
                    ItemStack stack = mc.player.getInventory().getStack(slot);
                    if (stack.isEmpty() || !manager.isCoolingDown(stack)) {
                        continue;
                    }
                    float progress = manager.getCooldownProgress(stack, 0.0f);
                    net.minecraft.component.type.UseCooldownComponent use =
                            stack.get(net.minecraft.component.DataComponentTypes.USE_COOLDOWN);
                    float total = use == null ? 1.0f : use.seconds();
                    String time = String.format(Locale.ROOT, "%.1fs", progress * total);
                    rows.add(new Cell(stack.getName().getString(), time));
                }
            }
            width = sharedWidth(rows);
            int rowY = y;
            for (Cell cell : rows) {
                row(context, x, rowY, width, HudStyle.Icon.CHEST, cell.label(), cell.value(),
                        Theme.TEXT, 0xFFE0C05A);
                rowY += HudStyle.HEIGHT + 2;
            }
        }
    }

    /** Enabled modules that answer to a key. */
    public static final class Keybinds extends HudWidget {
        private int width;

        public Keybinds() {
            super("KeybindsWidget", "Клавиши включённых модулей", -170, 190);
        }

        public int widgetWidth() {
            return width;
        }

        public int widgetHeight() {
            return Math.max(HudStyle.HEIGHT, dynamicHeight);
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            List<Cell> rows = new ArrayList<>();
            if (preview) {
                rows.add(new Cell("KillAura", "R"));
                rows.add(new Cell("SpearSwap", "V"));
            } else {
                if (CheatClient.MODULES == null) {
                    return;
                }
                outer:
                for (var module : CheatClient.MODULES.all()) {
                    if (!module.isEnabled()) {
                        continue;
                    }
                    for (var setting : module.settings.all()) {
                        if (setting instanceof KeybindSetting bind
                                && bind.get() != GLFW.GLFW_KEY_UNKNOWN) {
                            rows.add(new Cell(module.name, keyName(bind.get())));
                            if (rows.size() >= 7) {
                                break outer;
                            }
                        }
                    }
                }
            }
            width = sharedWidth(rows);
            int rowY = y;
            for (Cell cell : rows) {
                row(context, x, rowY, width, HudStyle.Icon.KEY, cell.label(), cell.value(),
                        Theme.TEXT, Theme.ACCENT);
                rowY += HudStyle.HEIGHT + 2;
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
