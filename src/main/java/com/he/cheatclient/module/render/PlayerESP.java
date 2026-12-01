package com.he.cheatclient.module.render;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import com.he.cheatclient.util.Projection;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PlayerESP extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", 64, 16, 256, 4));
    private final NumberSetting strikeRange = add(new NumberSetting("StrikeRange", 3.0, 1.0, 6.0, 0.1));
    private final BoolSetting box = add(new BoolSetting("Box", true));
    private final BoolSetting outline = add(new BoolSetting("Outline", true));
    private final BoolSetting rangeTint = add(new BoolSetting("RangeTint", true));
    private final BoolSetting rainbow = add(new BoolSetting("Rainbow", false));
    private final BoolSetting panel = add(new BoolSetting("ItemPanel", true));
    private final ColorSetting enemyColor = add(new ColorSetting("EnemyColor", 0xFFFF3333));
    private final ColorSetting friendColor = add(new ColorSetting("FriendColor", 0xFF33FFFF));

    private static final Map<String, String> ABBREVIATIONS = Map.ofEntries(
            Map.entry("protection", "PR"),
            Map.entry("fire_protection", "FP"),
            Map.entry("feather_falling", "FF"),
            Map.entry("blast_protection", "BP"),
            Map.entry("projectile_protection", "PP"),
            Map.entry("respiration", "RES"),
            Map.entry("aqua_affinity", "AA"),
            Map.entry("thorns", "TH"),
            Map.entry("depth_strider", "DS"),
            Map.entry("frost_walker", "FW"),
            Map.entry("binding_curse", "BC"),
            Map.entry("soul_speed", "SS"),
            Map.entry("swift_sneak", "SW"),
            Map.entry("sharpness", "SP"),
            Map.entry("smite", "SM"),
            Map.entry("bane_of_arthropods", "BA"),
            Map.entry("knockback", "KB"),
            Map.entry("fire_aspect", "FA"),
            Map.entry("looting", "LT"),
            Map.entry("sweeping_edge", "SE"),
            Map.entry("efficiency", "EF"),
            Map.entry("silk_touch", "ST"),
            Map.entry("unbreaking", "UN"),
            Map.entry("fortune", "FO"),
            Map.entry("power", "PW"),
            Map.entry("punch", "PU"),
            Map.entry("flame", "FL"),
            Map.entry("infinity", "INF"),
            Map.entry("luck_of_the_sea", "LS"),
            Map.entry("lure", "LU"),
            Map.entry("loyalty", "LO"),
            Map.entry("impaling", "IM"),
            Map.entry("riptide", "RI"),
            Map.entry("channeling", "CH"),
            Map.entry("multishot", "MS"),
            Map.entry("quick_charge", "QC"),
            Map.entry("piercing", "PI"),
            Map.entry("mending", "ME"),
            Map.entry("vanishing_curse", "VC"),
            Map.entry("density", "DE"),
            Map.entry("breach", "BR"),
            Map.entry("wind_burst", "WB"));

    public PlayerESP() {
        super("PlayerESP", "Boxes and item panels for players", Category.RENDER);
    }

    @Override
    public void onRender(WorldRenderContext context) {
        if (mc.player == null || mc.world == null) {
            return;
        }
        float delta = mc.getRenderTickCounter().getTickProgress(false);

        try (GizmoDrawing.CollectorScope scope = context.worldRenderer().startDrawingGizmos()) {
            for (AbstractClientPlayerEntity player : mc.world.getPlayers()) {
                if (player == mc.player) {
                    continue;
                }
                double playerDistance = mc.player.distanceTo(player);
                if (playerDistance > range.get()) {
                    continue;
                }
                if (!box.get() && !outline.get()) {
                    continue;
                }

                Vec3d lerped = player.getLerpedPos(delta);
                Box worldBox = player.getBoundingBox().offset(lerped.subtract(player.getEntityPos()));
                int color = colorFor(player);
                int fill = (color & 0x00FFFFFF) | 0x40000000;
                DrawStyle style = box.get() && outline.get()
                        ? DrawStyle.filledAndStroked(fill, 2.0f, color)
                        : box.get()
                        ? DrawStyle.filled(fill)
                        : DrawStyle.stroked(color, 2.0f);
                GizmoDrawing.box(worldBox, style).ignoreOcclusion();
            }
        }
    }

    public void renderHud(DrawContext context) {
        if (mc.player == null || mc.world == null || !panel.get()) {
            return;
        }
        float delta = mc.getRenderTickCounter().getTickProgress(false);

        for (AbstractClientPlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player) {
                continue;
            }
            double playerDistance = mc.player.distanceTo(player);
            if (playerDistance > range.get()) {
                continue;
            }
            Vec3d lerped = player.getLerpedPos(delta);
            Box worldBox = player.getBoundingBox().offset(lerped.subtract(player.getEntityPos()));
            float[] point = Projection.project(new Vec3d(
                    (worldBox.minX + worldBox.maxX) / 2.0,
                    worldBox.maxY + 0.35,
                    (worldBox.minZ + worldBox.maxZ) / 2.0));
            if (point != null) {
                drawPanel(context, player, point[0], point[1]);
            }
        }
    }

    private void drawPanel(DrawContext context, AbstractClientPlayerEntity player,
                           float screenX, float screenY) {
        List<ItemStack> items = new ArrayList<>();
        if (!player.getMainHandStack().isEmpty()) {
            items.add(player.getMainHandStack());
        }
        if (!player.getOffHandStack().isEmpty()) {
            items.add(player.getOffHandStack());
        }
        if (items.isEmpty()) {
            return;
        }

        List<String> lines = new ArrayList<>();
        for (ItemStack stack : items) {
            String line = enchantments(stack);
            if (!line.isEmpty()) {
                lines.add(line);
            }
        }

        int iconsWidth = items.size() * 16 + (items.size() - 1) * 2;
        int textWidth = 0;
        for (String line : lines) {
            textWidth = Math.max(textWidth, mc.textRenderer.getWidth(line));
        }
        int width = Math.max(iconsWidth, textWidth) + 4;
        int height = 22 + lines.size() * 9;

        int left = Math.round(screenX - width / 2.0f);
        int top = Math.round(screenY - height);
        int color = colorFor(player);

        context.fill(left, top, left + width, top + height, 0xC0000000);
        context.fill(left, top, left + width, top + 1, color);
        context.fill(left, top + height - 1, left + width, top + height, color);
        context.fill(left, top, left + 1, top + height, color);
        context.fill(left + width - 1, top, left + width, top + height, color);

        for (int i = 0; i < items.size(); i++) {
            context.drawItemWithoutEntity(items.get(i), left + 2 + i * 18, top + 2);
        }
        for (int i = 0; i < lines.size(); i++) {
            context.drawTextWithShadow(mc.textRenderer, lines.get(i),
                    left + 2, top + 20 + i * 9, 0xFFB0B0B0);
        }
    }

    private int colorFor(AbstractClientPlayerEntity player) {
        if (Friends.contains(player.getName().getString())) {
            return friendColor.get();
        }
        if (rainbow.get()) {
            float hue = (System.currentTimeMillis() % 4000L) / 4000.0f;
            return 0xFF000000 | (java.awt.Color.HSBtoRGB(hue, 1.0f, 1.0f) & 0xFFFFFF);
        }
        if (rangeTint.get()) {
            // Hard switch on the real hitbox reach: green means the next click lands,
            // red means it does not. A red-to-green gradient reads as "maybe".
            return reachTo(player) <= strikeRange.get() ? 0xFF3DFF6E : 0xFFFF3B30;
        }
        return enemyColor.get();
    }

    /** Eye-to-hitbox distance, the same measure the server uses to accept a hit. */
    private double reachTo(AbstractClientPlayerEntity player) {
        Box box = player.getBoundingBox();
        Vec3d eye = mc.player.getEyePos();
        double dx = Math.max(box.minX - eye.x, Math.max(0.0, eye.x - box.maxX));
        double dy = Math.max(box.minY - eye.y, Math.max(0.0, eye.y - box.maxY));
        double dz = Math.max(box.minZ - eye.z, Math.max(0.0, eye.z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** "sharpness 5, fire_aspect 2" becomes "SP V FA II". */
    private String enchantments(ItemStack stack) {
        StringBuilder text = new StringBuilder();
        for (var entry : stack.getEnchantments().getEnchantmentEntries()) {
            String id = entry.getKey().getIdAsString();
            String path = id.substring(id.indexOf(':') + 1);
            String abbreviation = ABBREVIATIONS.getOrDefault(path,
                    path.substring(0, Math.min(2, path.length())).toUpperCase(Locale.ROOT));
            if (!text.isEmpty()) {
                text.append(' ');
            }
            text.append(abbreviation).append(' ').append(roman(entry.getIntValue()));
        }
        return text.toString();
    }

    private static String roman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> String.valueOf(level);
        };
    }
}
