package com.he.cheatclient.module.render;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.BlockEntityScan;
import com.he.cheatclient.util.TimerUtil;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.util.math.Box;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

import java.util.ArrayList;
import java.util.List;

public class StorageESP extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", 48, 8, 128, 4));
    private final ColorSetting color = add(new ColorSetting("Color", 0x60AA55FF));

    private final TimerUtil timer = new TimerUtil();
    private List<BlockEntity> containers = new ArrayList<>();

    public StorageESP() {
        super("StorageESP", "Highlights hoppers, furnaces and dispensers", Category.RENDER);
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
        }
    }

    private List<BlockEntity> scan() {
        return BlockEntityScan.inRange(mc.player.getBlockPos(), range.get().intValue(), entity ->
                entity instanceof HopperBlockEntity
                        || entity instanceof AbstractFurnaceBlockEntity
                        || entity instanceof DispenserBlockEntity);
    }
}
