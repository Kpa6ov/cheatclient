package com.he.cheatclient.module.render;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.BlockEntityScan;
import com.he.cheatclient.util.TimerUtil;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.Box;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

import java.util.ArrayList;
import java.util.List;

public class ChestESP extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", 48, 8, 128, 4));
    private final BoolSetting chests = add(new BoolSetting("Chests", true));
    private final BoolSetting barrels = add(new BoolSetting("Barrels", true));
    private final BoolSetting shulkers = add(new BoolSetting("Shulkers", true));
    private final BoolSetting items = add(new BoolSetting("Items", false));
    private final ColorSetting color = add(new ColorSetting("Color", 0x60FFAA00));

    private final TimerUtil timer = new TimerUtil();
    private List<BlockEntity> containers = new ArrayList<>();

    public ChestESP() {
        super("ChestESP", "Highlights containers and dropped items", Category.RENDER);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) {
            return;
        }
        if (timer.hasElapsed(500)) {
            containers = scan();
        }
    }

    @Override
    public void onDisable() {
        containers = new ArrayList<>();
    }

    @Override
    public void onRender(WorldRenderContext context) {
        if (mc.player == null || mc.world == null) {
            return;
        }
        int argb = color.get();
        DrawStyle style = DrawStyle.filledAndStroked(argb, 2.0f, (argb & 0x00FFFFFF) | 0xFF000000);

        try (GizmoDrawing.CollectorScope scope = context.worldRenderer().startDrawingGizmos()) {
            for (BlockEntity entity : containers) {
                GizmoDrawing.box(new Box(entity.getPos()), style).ignoreOcclusion();
            }

            if (items.get()) {
                Box area = mc.player.getBoundingBox().expand(range.get());
                for (ItemEntity item : mc.world.getEntitiesByClass(ItemEntity.class, area, entity -> true)) {
                    GizmoDrawing.box(item.getBoundingBox(), style).ignoreOcclusion();
                }
            }
        }
    }

    private List<BlockEntity> scan() {
        return BlockEntityScan.inRange(mc.player.getBlockPos(), range.get().intValue(), entity ->
                (chests.get() && entity instanceof ChestBlockEntity)
                        || (barrels.get() && entity instanceof BarrelBlockEntity)
                        || (shulkers.get() && entity instanceof ShulkerBoxBlockEntity));
    }
}
