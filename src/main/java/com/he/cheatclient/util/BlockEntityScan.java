package com.he.cheatclient.util;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public final class BlockEntityScan {
    private BlockEntityScan() {
    }

    /**
     * Walks loaded chunk maps instead of every block position: a range-128
     * BlockPos.iterateOutwards cube is 17M lookups per scan and froze the client.
     */
    public static List<BlockEntity> inRange(BlockPos center, int range, Predicate<BlockEntity> filter) {
        List<BlockEntity> found = new ArrayList<>();
        double limit = (double) range * range;
        int chunkRadius = (range >> 4) + 1;
        int centerChunkX = center.getX() >> 4;
        int centerChunkZ = center.getZ() >> 4;

        for (int chunkX = centerChunkX - chunkRadius; chunkX <= centerChunkX + chunkRadius; chunkX++) {
            for (int chunkZ = centerChunkZ - chunkRadius; chunkZ <= centerChunkZ + chunkRadius; chunkZ++) {
                WorldChunk chunk = MinecraftClient.getInstance().world.getChunk(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (entity.getPos().getSquaredDistance(center) <= limit && filter.test(entity)) {
                        found.add(entity);
                    }
                }
            }
        }
        return found;
    }
}
