package com.he.cheatclient.module.world;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class XRay extends Module {
    public static XRay INSTANCE;

    private final StringListSetting blocks = add(new StringListSetting("Blocks", List.of(
            "minecraft:coal_ore",
            "minecraft:deepslate_coal_ore",
            "minecraft:iron_ore",
            "minecraft:deepslate_iron_ore",
            "minecraft:copper_ore",
            "minecraft:deepslate_copper_ore",
            "minecraft:gold_ore",
            "minecraft:deepslate_gold_ore",
            "minecraft:nether_gold_ore",
            "minecraft:redstone_ore",
            "minecraft:deepslate_redstone_ore",
            "minecraft:lapis_ore",
            "minecraft:deepslate_lapis_ore",
            "minecraft:diamond_ore",
            "minecraft:deepslate_diamond_ore",
            "minecraft:emerald_ore",
            "minecraft:deepslate_emerald_ore",
            "minecraft:nether_quartz_ore",
            "minecraft:ancient_debris",
            "minecraft:amethyst_cluster",
            "minecraft:budding_amethyst",
            "minecraft:chest",
            "minecraft:trapped_chest",
            "minecraft:spawner")));
    private final BoolSetting highlight = add(new BoolSetting("Highlight", true));
    private final NumberSetting highlightRange = add(new NumberSetting("HighlightRange", 16, 8, 48, 4));
    private final ColorSetting highlightColor = add(new ColorSetting("HighlightColor", 0x80FFAA00));

    private Set<String> ids = new HashSet<>();
    private final List<BlockPos> highlights = new ArrayList<>();
    private long nextScan;
    private BlockPos lastScanPos;

    public XRay() {
        super("XRay", "Only renders selected blocks", Category.WORLD);
        INSTANCE = this;
        rebuild();
    }

    public boolean isVisible(Block block) {
        return !isEnabled() || ids.contains(Registries.BLOCK.getId(block).toString());
    }

    @Override
    public void onRender(WorldRenderContext context) {
        if (!highlight.get() || mc.player == null || mc.world == null) {
            return;
        }
        BlockPos playerPos = mc.player.getBlockPos();
        long now = System.currentTimeMillis();
        if (now >= nextScan || lastScanPos == null || lastScanPos.getSquaredDistance(playerPos) > 64.0) {
            scan(playerPos);
            nextScan = now + 2000;
            lastScanPos = playerPos;
        }
        if (highlights.isEmpty()) {
            return;
        }

        int color = highlightColor.get();
        try (GizmoDrawing.CollectorScope scope = context.worldRenderer().startDrawingGizmos()) {
            for (BlockPos pos : highlights) {
                GizmoDrawing.box(new Box(pos), DrawStyle.stroked(color, 1.5f)).ignoreOcclusion();
            }
        }
    }

    private void scan(BlockPos center) {
        highlights.clear();
        int radius = highlightRange.get().intValue();
        double limit = (double) radius * radius;
        for (BlockPos pos : BlockPos.iterateOutwards(center, radius, radius, radius)) {
            if (pos.getSquaredDistance(center) > limit) {
                continue;
            }
            BlockState state = mc.world.getBlockState(pos);
            if (!state.isAir() && isVisible(state.getBlock())) {
                highlights.add(pos.toImmutable());
            }
        }
    }

    @Override
    public void onEnable() {
        rebuild();
        highlights.clear();
        nextScan = 0;
        reloadChunks();
    }

    @Override
    public void onDisable() {
        highlights.clear();
        nextScan = 0;
        reloadChunks();
    }

    private void rebuild() {
        ids = new HashSet<>(blocks.get());
    }

    private void reloadChunks() {
        if (mc.worldRenderer != null) {
            mc.worldRenderer.reload();
        }
    }
}
