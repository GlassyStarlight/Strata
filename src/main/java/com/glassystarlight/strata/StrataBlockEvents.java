package com.glassystarlight.strata;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Block event handlers for stress disturbance and playerPlacedBlocks tracking.
 * In Fabric, these are invoked via Mixin injections (see StrataBlockEventMixin).
 */
public class StrataBlockEvents {

    /**
     * Determine if a block is considered "natural rock" for stress purposes.
     * Uses vanilla tags only (no NeoForge-specific Tags).
     */
    private static boolean isNaturalRock(BlockState state) {
        return state.is(BlockTags.STONE_ORE_REPLACEABLES)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                || state.is(BlockTags.MINEABLE_WITH_PICKAXE);
    }

    /**
     * Check if a position is inside a naturally generated structure.
     */
    private static boolean isInStructure(LevelAccessor level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            if (!serverLevel.structureManager().hasAnyStructureAt(pos)) {
                return false;
            }
            SectionPos sectionPos = SectionPos.of(pos);
            ChunkAccess chunk = serverLevel.getChunk(sectionPos.x(), sectionPos.z(), ChunkStatus.STRUCTURE_STARTS);
            var structures = serverLevel.structureManager().getAllStructuresAt(pos);
            for (var entry : structures.entrySet()) {
                var start = serverLevel.structureManager().getStartForStructure(sectionPos, entry.getKey(), chunk);
                if (start != null && serverLevel.structureManager().structureHasPieceAt(pos, start)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Disturbance value for a broken block.
     */
    private static float disturbanceFor(BlockState state) {
        if (state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)) {
            return 1.0F; // Deepslate
        }
        if (state.is(BlockTags.STONE_ORE_REPLACEABLES)) {
            return 0.8F; // Ores (stone-host)
        }
        return 0.5F; // Any other mineable rock
    }

    /**
     * Determine if player is holding a pickaxe with the Gentle enchantment.
     */
    static boolean hasGentlePickaxe(Player player) {
        var lookup = player.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var gentle = lookup.get(ModEnchantments.GENTLE).orElse(null);
        if (gentle == null) return false;
        return net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentLevel(gentle, player) > 0;
    }

    /**
     * Called when a player places a block (via Mixin injection).
     */
    public static void onBlockPlace(Level level, BlockPos pos, BlockState placedState, Player player) {
        if (level.isClientSide() || player == null) return;

        if (player.isSpectator()) return;

        if (!isNaturalRock(placedState)) return;

        var chunk = level.getChunk(pos);
        ChunkStressData data = ChunkStressStorage.getChunkData((ServerLevel) level, chunk.getPos());
        if (data != null) {
            data.getPlayerPlacedBlocks().add(pos.asLong());
            ChunkStressStorage.get((ServerLevel) level).setDirty();
        }
    }

    /**
     * Called when a player breaks a block (via Mixin injection).
     * Returns true if the break should be cancelled (e.g. for spectator mode).
     */
    public static void onBlockBreak(Level level, BlockPos pos, BlockState state, Player player) {
        if (level.isClientSide() || player.isSpectator()) return;

        var chunk = level.getChunk(pos);
        ChunkStressData data = ChunkStressStorage.getChunkData((ServerLevel) level, chunk.getPos());
        if (data == null) return;

        // 1. Remove from playerPlacedBlocks if present
        boolean wasPlayerPlaced = data.getPlayerPlacedBlocks().remove(pos.asLong());
        if (wasPlayerPlaced) {
            ChunkStressStorage.get((ServerLevel) level).setDirty();
        }

        // 2. Skip disturbance for player-placed blocks, gentle pickaxe, or structures
        if (wasPlayerPlaced || hasGentlePickaxe(player) || isInStructure(level, pos)) {
            return;
        }

        float delta = disturbanceFor(state);

        if (delta > 0) {
            data.addDisturbance(delta);
            ChunkStressStorage.get((ServerLevel) level).setDirty();
            StressUpdateQueue.enqueue(level, chunk.getPos(), pos);
        }
    }

    /**
     * Called when an explosion detonates (via Mixin injection).
     */
    public static void onExplosionDetonate(Level level, BlockPos explosionCenter, java.util.List<BlockPos> toBlow) {
        if (level.isClientSide()) return;

        for (BlockPos pos : toBlow) {
            var chunk = level.getChunk(pos);
            ChunkStressData data = ChunkStressStorage.getChunkData((ServerLevel) level, chunk.getPos());
            if (data == null) continue;

            boolean wasPlayerPlaced = data.getPlayerPlacedBlocks().remove(pos.asLong());
            if (wasPlayerPlaced) {
                ChunkStressStorage.get((ServerLevel) level).setDirty();
                continue;
            }

            if (isInStructure(level, pos)) continue;

            BlockState state = level.getBlockState(pos);
            float delta = disturbanceFor(state);

            if (delta > 0) {
                data.addDisturbance(delta * 1.2F);
                ChunkStressStorage.get((ServerLevel) level).setDirty();
                StressUpdateQueue.enqueue(level, chunk.getPos(), explosionCenter);
            }
        }
    }

    public static void register() {
        // Registration of Fabric callbacks/mixins handled elsewhere
    }
}
