package com.glassystarlight.strata;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Phase 2 stress calculation logic.
 * stress = depthFactor + geologyFactor + spanFactor + disturbance
 */
public final class StressManager {

    private StressManager() {}

    private static final int WORLD_BOTTOM_Y = -64;
    private static final int MAX_SUPPORT_SEARCH_DIST = 16;

    public static float calculate(Level level, LevelChunk chunk, BlockPos pos, ChunkStressData data) {
        float depth = depthFactor(pos.getY());
        float geology = geologyFactor(level, pos);
        float span = spanFactor(level, chunk, pos, data);
        float pillarReduction = calculatePillarReduction(level, data);
        return Math.max(0.0F, depth + geology + span + data.getDisturbance() - pillarReduction);
    }

    private static float calculatePillarReduction(Level level, ChunkStressData data) {
        float reduction = 0.0F;
        for (long packed : data.getPlayerPlacedBlocks()) {
            BlockPos p = BlockPos.of(packed);
            if (!level.getBlockState(p.above()).isAir() && !level.getBlockState(p.below()).isAir()) {
                reduction += 5.0F;
            }
        }
        return reduction;
    }

    public static float depthFactor(double y) {
        if (y > 0) return 5.0F;
        else if (y >= -32) return 30.0F;
        else if (y >= WORLD_BOTTOM_Y) return 60.0F;
        return 60.0F;
    }

    public static float geologyFactor(Level level, BlockPos pos) {
        return 0.0F;
    }

    public static float spanFactor(Level level, LevelChunk chunk, BlockPos pos, ChunkStressData data) {
        float supportDeficit = supportDeficit(level, chunk, pos, data);
        float exposureWeight = exposureWeight(level, chunk, pos, data);
        float baseSpan = supportDeficit * exposureWeight;

        if (supportDeficit > 0.8F && exposureWeight > 0.5F) {
            return baseSpan * 20.0F + 35.0F;
        }

        return baseSpan * 15.0F;
    }

    private static float supportDeficit(Level level, LevelChunk chunk, BlockPos pos, ChunkStressData data) {
        int solidCount = 0;
        int sampleCount = 0;

        for (int dy = 1; dy <= MAX_SUPPORT_SEARCH_DIST; dy++) {
            BlockPos samplePos = pos.below(dy);
            long packed = samplePos.asLong();

            if (data.getPlayerPlacedBlocks().contains(packed)) continue;

            sampleCount++;
            BlockState state = level.getBlockState(samplePos);
            if (!state.isAir() && !state.getCollisionShape(level, samplePos).isEmpty()) {
                solidCount++;
            }
        }

        if (sampleCount == 0) return 1.0F;

        float density = (float) solidCount / sampleCount;
        return Math.max(0.0F, 1.0F - density);
    }

    private static float exposureWeight(Level level, LevelChunk chunk, BlockPos pos, ChunkStressData data) {
        int exposedFaces = 0;
        int totalFaces = 6;

        BlockPos[] offsets = {
                pos.above(), pos.below(),
                pos.north(), pos.south(),
                pos.east(), pos.west()
        };
        for (BlockPos neighbor : offsets) {
            if (data.getPlayerPlacedBlocks().contains(neighbor.asLong())) continue;
            BlockState state = level.getBlockState(neighbor);
            if (state.isAir()) exposedFaces++;
        }
        return (float) exposedFaces / totalFaces;
    }
}
