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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * 监听方块放置与破坏，更新地应力的 disturbance 以及 playerPlacedBlocks。
 * <p>
 * 对应 strata_ai_dev_doc.md 第 7 节（扰动系统）及第 4 节（玩家放置方块集合）：
 * - 破坏石头: +0.5 disturbance
 * - 破坏深板岩: +1.0 disturbance
 * - 破坏矿石: +0.8 disturbance
 * - 放置“天然岩体类材质”: 记录到 playerPlacedBlocks
 * - 破坏: 从 playerPlacedBlocks 移除
 */
@EventBusSubscriber(modid = Strata.MODID)
public class StrataBlockEvents {

    /**
     * 判断方块是否属于“天然岩体类材质”。
     * <p>
     * 兼容其他模组的岩石：除了原版的石头/圆石/矿石标签外，
     * 还接受 Minecraft 的 `mineable/pickaxe` 标签——绝大多数模组会把他们的岩石归入该标签。
     */
    private static boolean isNaturalRock(BlockState state) {
        return state.is(Tags.Blocks.STONES)
                || state.is(Tags.Blocks.COBBLESTONES)
                || state.is(Tags.Blocks.ORES)
                || state.is(BlockTags.MINEABLE_WITH_PICKAXE); // 兼容模组岩石
    }

    /**
     * 判断某方块是否位于自然生成的结构（村庄、矿井、要塞、地牢等）内。
     * 结构内的石头属于“人造/结构性方块”，不应计入地应力计算。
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
     * 计算破坏某方块所对应的扰动值（0 表示不产生扰动）。
     * <ul>
     *   <li>深板岩类 / deepslate ore replaceable：1.0</li>
     *   <li>矿石：0.8</li>
     *   <li>其他天然岩石（含模组岩石）：0.5</li>
     * </ul>
     */
    private static float disturbanceFor(BlockState state) {
        if (state.is(Tags.Blocks.COBBLESTONES_DEEPSLATE) || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)) {
            return 1.0F; // 深板岩
        }
        if (state.is(Tags.Blocks.ORES)) {
            return 0.8F; // 矿石
        }
        // 任何能被镐挖掘的天然岩体（含模组岩石）
        return 0.5F;
    }

    /**
     * 玩家放置方块时触发。
     */
    @SubscribeEvent
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel().isClientSide() || event.getEntity() == null) {
            return;
        }

        // 旁观模式不计入放置
        if (event.getEntity() instanceof Player p && p.isSpectator()) {
            return;
        }
        
        BlockState placedState = event.getPlacedBlock();
        if (!isNaturalRock(placedState)) {
            return;
        }

        LevelAccessor level = event.getLevel();
        BlockPos pos = event.getPos();
        ChunkAccess chunk = level.getChunk(pos);
        
        ChunkStressData data = chunk.getData(ModAttachments.STRESS_DATA);
        if (data != null) {
            data.getPlayerPlacedBlocks().add(pos.asLong());
            chunk.setUnsaved(true);
        }
    }

    /**
     * 判断玩家是否受到“轻柔”附魔的保护（通过主手工具）。
     */
    private static boolean hasGentlePickaxe(Player player) {
        var lookup = player.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var gentle = lookup.get(ModEnchantments.GENTLE).orElse(null);
        if (gentle == null) {
            return false;
        }
        return player.getMainHandItem().getEnchantmentLevel(gentle) > 0;
    }

    /**
     * 方块破坏时触发（玩家挖掘或爆破）。
     */
    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        // 如果是旁观者（通过获取玩家模式或检查能否修改），不产生破坏扰动
        if (event.getLevel().isClientSide() || event.getPlayer().isSpectator()) {
            return;
        }

        LevelAccessor level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = event.getState();
        ChunkAccess chunk = level.getChunk(pos);
        
        ChunkStressData data = chunk.getData(ModAttachments.STRESS_DATA);
        if (data == null) {
            return;
        }

        // 1. 尝试从记录集合移除（记录它是否是玩家放置的方块）
        boolean wasPlayerPlaced = data.getPlayerPlacedBlocks().remove(pos.asLong());
        if (wasPlayerPlaced) {
            chunk.setUnsaved(true);
        }

        // 2. 增加扰动值——但玩家放置的石头不计入应力计算，或者持有“轻柔”工具挖掘不增加扰动。
        //    结构（村庄、矿井、要塞等）内的石头也不计入地应力。
        if (wasPlayerPlaced || hasGentlePickaxe(event.getPlayer()) || isInStructure(level, pos)) {
            return;
        }

        float delta = disturbanceFor(state);

        if (delta > 0) {
            data.addDisturbance(delta);
            chunk.setUnsaved(true);
            // 记录有扰动，让调度器稍后计算它
            if (level instanceof net.minecraft.world.level.Level realLevel) {
                StressUpdateQueue.enqueue(realLevel, chunk.getPos(), pos);
            }
        }
    }

    /**
     * 监听所有爆炸破坏，使其也能触发岩爆和坍塌。
     * 兼容苦力怕、TNT、其他模组的爆炸、末影水晶、龙息等各种爆炸来源。
     */
    @SubscribeEvent
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (level.isClientSide()) {
            return;
        }

        BlockPos explosionCenter = BlockPos.containing(event.getExplosion().center());
        for (BlockPos pos : event.getExplosion().getToBlow()) {
            ChunkAccess chunk = level.getChunk(pos);
            ChunkStressData data = chunk.getData(ModAttachments.STRESS_DATA);
            if (data == null) {
                continue;
            }

            boolean wasPlayerPlaced = data.getPlayerPlacedBlocks().remove(pos.asLong());
            if (wasPlayerPlaced) {
                chunk.setUnsaved(true);
                continue; 
            }

            // 结构内的石头不计入地应力
            if (isInStructure(level, pos)) {
                continue;
            }

            BlockState state = level.getBlockState(pos);
            float delta = disturbanceFor(state);

            if (delta > 0) {
                // 爆炸带来略强的额外扰动（加成 1.2 倍），表现出爆破开采的剧烈影响
                data.addDisturbance(delta * 1.2F);
                chunk.setUnsaved(true);
                StressUpdateQueue.enqueue(level, chunk.getPos(), explosionCenter);
            }
        }
    }
}
