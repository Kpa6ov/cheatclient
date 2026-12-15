package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.ItemPanel;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;
import com.he.cheatclient.util.Friends;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class PlayerESP extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", 64, 16, 256, 4));
    private final NumberSetting strikeRange = add(new NumberSetting("StrikeRange", 3.0, 1.0, 6.0, 0.1));
    private final BoolSetting box = add(new BoolSetting("Box", true));
    private final BoolSetting outline = add(new BoolSetting("Outline", true));
    private final BoolSetting rangeTint = add(new BoolSetting("RangeTint", true));
    private final BoolSetting rainbow = add(new BoolSetting("Rainbow", false));
    public final BoolSetting panel = add(new BoolSetting("ItemPanel", true));
    private final ColorSetting enemyColor = add(new ColorSetting("EnemyColor", 0xFFFF3333));
    private final ColorSetting friendColor = add(new ColorSetting("FriendColor", 0xFF33FFFF));

    // The inspector owns the controls; Settings is still the only persisted source.
    public final BoolSetting itemArmor = add(new BoolSetting("ItemArmor", true));
    public final BoolSetting itemOffhand = add(new BoolSetting("ItemOffhand", true));
    public final BoolSetting itemEnchantments = add(new BoolSetting("ItemEnchantments", true));
    public final NumberSetting itemHudScale = add(new NumberSetting("ItemHudScale", 100, 70, 150, 5));
    private final Map<ItemPanel.Kind, StringListSetting> filters = new EnumMap<>(ItemPanel.Kind.class);

    public PlayerESP() {
        super("PlayerESP", "Boxes and item panels for players", Category.RENDER);
        itemArmor.visibleWhen(() -> false);
        itemOffhand.visibleWhen(() -> false);
        itemEnchantments.visibleWhen(() -> false);
        itemHudScale.visibleWhen(() -> false);
        for (ItemPanel.Kind kind : ItemPanel.Kind.values()) {
            String key = switch (kind) {
                case ARMOR -> "ItemFilterArmor";
                case SWORD -> "ItemFilterSword";
                case BOW -> "ItemFilterBow";
                case MACE -> "ItemFilterMace";
                case SPEAR -> "ItemFilterSpear";
            };
            var filter = add(new StringListSetting(key, ItemPanel.defaults(kind)).editable(false));
            filter.visibleWhen(() -> false);
            filters.put(kind, filter);
        }
    }

    public StringListSetting itemFilter(ItemPanel.Kind kind) {
        return filters.get(kind);
    }

    public ItemPanel.Options itemOptions() {
        Map<ItemPanel.Kind, List<String>> values = new EnumMap<>(ItemPanel.Kind.class);
        filters.forEach((kind, filter) -> values.put(kind, filter.get()));
        return new ItemPanel.Options(itemArmor.get(), itemOffhand.get(), itemEnchantments.get(), values);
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

    /** Called only by the shared overhead compositor, never by the inspector. */
    public boolean showsItemPanel(AbstractClientPlayerEntity player) {
        return isEnabled() && panel.get() && mc != null && mc.player != null && mc.world != null
                && player != null && player != mc.player && player.isAlive() && !player.isSpectator()
                && !player.isInvisible() && !player.isInvisibleTo(mc.player)
                && mc.player.distanceTo(player) <= range.get();
    }

    public static List<ItemStack> equipment(AbstractClientPlayerEntity player) {
        return List.of(player.getOffHandStack(), player.getEquippedStack(EquipmentSlot.HEAD),
                player.getEquippedStack(EquipmentSlot.CHEST), player.getEquippedStack(EquipmentSlot.LEGS),
                player.getEquippedStack(EquipmentSlot.FEET), player.getMainHandStack());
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
}
