package com.glassystarlight.strata;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Phase 2 应力计算逻辑。
 * <p>
 * 对应 strata_ai_dev_doc.md 第 9 节 Phase 2：
 * <pre>
 * stress = depthFactor + geologyFactor + spanFactor + disturbance
 * </pre>
 */
public final class StressManager {

    private StressManager() {}

    /** 世界最低 Y 坐标（原版 1.21.1 为 -64）。 */
    private static final int WORLD_BOTTOM_Y = -64;
    /** 向下采样支撑方块时的固定上限距离，防止对深空浮空岛做无限向下扫描。 */
    private static final int MAX_SUPPORT_SEARCH_DIST = 16;

    /**
     * 计算目标位置的综合应力。
     */
    public static float calculate(Level level, LevelChunk chunk, BlockPos pos, ChunkStressData data) {
        float depth = depthFactor(pos.getY());
        float geology = geologyFactor(level, pos);
        float span = spanFactor(level, chunk, pos, data);

        // 计算支柱减免
        float pillarReduction = calculatePillarReduction(level, data);

        // 核心公式：各项相加减去支柱减免
        return Math.max(0.0F, depth + geology + span + data.getDisturbance() - pillarReduction);
    }

    /**
     * 计算玩家放置的支柱所带来的应力减免。
     * 如果玩家放置的方块连接了上下岩层（即它上下都不为空气，不管是不是原石，只要是实体/非空气就算支撑），
     * 则每个这样的方块降低 5 点应力。
     */
    private static float calculatePillarReduction(Level level, ChunkStressData data) {
        float reduction = 0.0F;
        for (long packed : data.getPlayerPlacedBlocks()) {
            BlockPos p = BlockPos.of(packed);
            // 上下皆不为空气，说明该玩家放置方块起到了顶梁柱/填补连接的作用
            // 因为某些方块可能是非全方块但也不算空气（如半砖/火把），为了严谨可以使用 blocksMotion 或简单 isAir。
            // 这里用 !isAir() 即可覆盖绝大多数固体支撑情况。
            if (!level.getBlockState(p.above()).isAir() && !level.getBlockState(p.below()).isAir()) {
                reduction += 5.0F;
            }
        }
        return reduction;
    }

    /**
     * 深部围压因子。仅与 Y 坐标相关。
     */
    public static float depthFactor(double y) {
        if (y > 0) {
            return 5.0F;                // 地表及以上的低背景压力
        } else if (y >= -32) {
            return 30.0F;               // 0 ~ -32 中压力
        } else if (y >= WORLD_BOTTOM_Y) {
            return 60.0F;               // -32 ~ -64 高压力
        }
        return 60.0F;                   // 越界情况，按最高档处理
    }

    /**
     * 地质因子。目前未实现采样，返回 0。
     */
    public static float geologyFactor(Level level, BlockPos pos) {
        return 0.0F;
    }

    /**
     * 结构暴露度/悬空的跨度因子。
     * <pre>
     * spanFactor = supportDeficit × exposureWeight
     * </pre>
     * 
     * 悬浮岩石处理：
     * - 对悬浮在空中的岩石（下方无支撑，且四面暴露在空气中），
     * - 提高其 spanFactor 敏感系数。如果它完全没有支撑，直接赋予其高达 40 的悬空应力加成。
     */
    public static float spanFactor(Level level, LevelChunk chunk, BlockPos pos, ChunkStressData data) {
        float supportDeficit = supportDeficit(level, chunk, pos, data);
        float exposureWeight = exposureWeight(level, chunk, pos, data);
        
        // 基础悬空因子
        float baseSpan = supportDeficit * exposureWeight;

        // 【玩法改造：悬浮岩石敏感化】
        // 如果该区域支撑缺失极大（> 0.8，近乎空悬）且暴露面多（> 0.5），则视为高危悬石
        if (supportDeficit > 0.8F && exposureWeight > 0.5F) {
            return baseSpan * 20.0F + 35.0F; // 保证其空悬应力直接攀升至 >35，极其容易瞬间越过 stability=45 触发岩爆
        }

        return baseSpan * 15.0F; // 普通情况放大 15 倍，使结构性应力产生显著数值影响
    }

    /**
     * 支撑缺失度：以目标位置为中心向下采样，固定半径内固体方块密度越低，值越高。
     */
    private static float supportDeficit(Level level, LevelChunk chunk, BlockPos pos, ChunkStressData data) {
        int solidCount = 0;
        int sampleCount = 0;

        for (int dy = 1; dy <= MAX_SUPPORT_SEARCH_DIST; dy++) {
            BlockPos samplePos = pos.below(dy);
            long packed = packLocalPos(samplePos);

            // 排除玩家放置的方块
            if (data.getPlayerPlacedBlocks().contains(packed)) {
                continue;
            }

            sampleCount++;
            BlockState state = level.getBlockState(samplePos);
            // 判断是否能阻挡运动/属于实体方块（非空气/非流体/可碰撞）。
            // 采用 getCollisionShape 判断是否实体方块
            if (!state.isAir() && !state.getCollisionShape(level, samplePos).isEmpty()) {
                solidCount++;
            }
        }

        // 若整个采样体积都没有支撑方块，返回最大缺失度（1.0）
        if (sampleCount == 0) {
            return 1.0F;
        }

        float density = (float) solidCount / sampleCount;
        return Math.max(0.0F, 1.0F - density);
    }

    /**
     * 暴露权重：目标方块 6 个面中暴露在空气里的比例。
     */
    private static float exposureWeight(Level level, LevelChunk chunk, BlockPos pos, ChunkStressData data) {
        int exposedFaces = 0;
        int totalFaces = 6;

        BlockPos[] offsets = {
                pos.above(), pos.below(),
                pos.north(), pos.south(),
                pos.east(), pos.west()
        };
        for (BlockPos neighbor : offsets) {
            // 排除玩家放置的方块
            if (data.getPlayerPlacedBlocks().contains(packLocalPos(neighbor))) {
                continue;
            }
            BlockState state = level.getBlockState(neighbor);
            if (state.isAir()) {
                exposedFaces++;
            }
        }
        return (float) exposedFaces / totalFaces;
    }

    private static long packLocalPos(BlockPos pos) {
        return pos.asLong();
    }
}
