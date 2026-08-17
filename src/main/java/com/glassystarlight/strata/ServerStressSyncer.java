package com.glassystarlight.strata;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 服务端地应力同步调度器。
 * <p>
 * 对应 strata_ai_dev_doc.md 第 8 节要求：
 * - 仅同步玩家当前所在区块的 stress。
 * - 具备防抖机制（同一区块在 N tick 内最多同步一次，避免频繁过界或高频更新引发大量发包）。
 * - 玩家进入新区块或应力变化超过阈值时触发。
 */
public class ServerStressSyncer {
    /** 防抖 tick 数：玩家进入相同区块后，至少间隔此 tick 才能再次强制同步 */
    private static final int SYNC_DEBOUNCE_TICKS = 20;

    /** 记录玩家当前所在的区块及最后一次同步的时间（GameTime），防抖用 */
    private static final Map<UUID, PlayerSyncState> playerSyncStates = new ConcurrentHashMap<>();

    private static class PlayerSyncState {
        ChunkPos lastChunk = null;
        long lastSyncTime = 0;
        float lastSyncedStress = -1;
        /** 记录上一次"行走判定"时玩家脚下的方块坐标（用于计算位移）。 */
        BlockPos lastStepPos = null;
    }

    /**
     * 玩家每移动一小段距离所增加的扰动值。
     * 设为 0.5F（相当于挖一块石头），行走几格即可快速累积应力，实现“走几步就爆”的危险矿洞体验。
     */
    private static final float STEP_DISTURBANCE = 0.5F;
    /** 玩家需要移动多少格（曼哈顿/欧氏位移）才产生一次步行扰动。 */
    private static final double STEP_DISTANCE = 4.0D;

    /** 玩家所在的区块和其应力数据，如果存在则返回，否则返回 null。 */
    private static ChunkStressData getPlayerChunkData(ServerPlayer player) {
        ChunkPos chunkPos = player.chunkPosition();
        var chunk = player.level().getChunk(chunkPos.x, chunkPos.z);
        return chunk == null ? null : chunk.getData(ModAttachments.STRESS_DATA);
    }

    /**
     * 获取玩家盔甲上"轻柔"附魔的最高等级。
     * 等级 3：走路不产生扰动；等级 2：减少 50%；等级 1：减少 25%；等级 0：正常。
     */
    private static int getGentleLevel(ServerPlayer player) {
        var lookup = player.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var gentle = lookup.get(ModEnchantments.GENTLE).orElse(null);
        if (gentle == null) {
            return 0;
        }
        return net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentLevel(gentle, player);
    }

    /** 根据轻柔等级返回走路扰动缩放因子。 */
    private static float gentleStepScale(int gentleLevel) {
        return switch (gentleLevel) {
            case 0 -> 1.0F;
            case 1 -> 0.75F; // 减少 25%
            case 2 -> 0.50F; // 减少 50%
            default -> 0.0F; // 等级 3+ 完全不产生扰动
        };
    }

    /**
     * 在 PlayerTickEvent 中，追踪玩家所在区块并在跨越区块时触发同步。
     */
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        // 旁观模式不触发岩爆/坍塌，也不应因为移动给区块增加扰动（在地下穿梭不该引发岩爆）
        if (player.isSpectator()) {
            return;
        }

        UUID playerId = player.getUUID();
        ChunkPos currentChunk = player.chunkPosition();
        long currentTime = player.level().getGameTime();
        BlockPos currentPos = player.blockPosition();

        PlayerSyncState state = playerSyncStates.computeIfAbsent(playerId, k -> new PlayerSyncState());

        // 1. 【新增玩法：走路产生扰动】
        if (state.lastStepPos == null) {
            state.lastStepPos = currentPos;
        } else if (state.lastStepPos.distSqr(currentPos) >= STEP_DISTANCE * STEP_DISTANCE) {
            // 轻柔附魔按等级减免走路产生的扰动
            int gentleLevel = getGentleLevel(player);
            float stepScale = gentleStepScale(gentleLevel);
            if (stepScale > 0.0F) {
                ChunkStressData data = getPlayerChunkData(player);
                if (data != null) {
                    data.addDisturbance(STEP_DISTURBANCE * stepScale);
                    if (player.level() instanceof ServerLevel serverLevel) {
                        StressUpdateQueue.enqueue(serverLevel, currentChunk, currentPos);
                    }
                }
            }
            // 更新步位
            state.lastStepPos = currentPos;
        }

        // 2. 同步逻辑判定（跨区块边界或防抖时间）
        boolean chunkChanged = !currentChunk.equals(state.lastChunk);
        boolean debouncePassed = (currentTime - state.lastSyncTime) >= SYNC_DEBOUNCE_TICKS;

        if (chunkChanged || debouncePassed) {
            var chunk = player.level().getChunk(currentChunk.x, currentChunk.z);
            if (chunk == null) return;

            ChunkStressData data = chunk.getData(ModAttachments.STRESS_DATA);
            if (data == null) return;

            float currentStress = data.getStress();

            // 如果应力没变化（或变化极小）且未跨区，就跳过以节省带宽
            if (!chunkChanged && Math.abs(currentStress - state.lastSyncedStress) < 0.1f) {
                return;
            }

            // 发送同步包
            PacketDistributor.sendToPlayer(player, new StressSyncPayload(currentChunk.x, currentChunk.z, currentStress));

            // 更新同步状态
            state.lastChunk = currentChunk;
            state.lastSyncTime = currentTime;
            state.lastSyncedStress = currentStress;
        }
    }

    /**
     * 暴露给内部（如 StressUpdateQueue）的即时推送方法。
     * 将最新的应力直接同步给所有正在加载/观察该区块的客户端玩家，使数值变化能够实时更新。
     */
    public static void forceSyncToTracking(net.minecraft.world.level.Level level, ChunkPos chunkPos, float stress) {
        if (level instanceof ServerLevel serverLevel) {
            PacketDistributor.sendToPlayersTrackingChunk(serverLevel, chunkPos, new StressSyncPayload(chunkPos.x, chunkPos.z, stress));
        }
    }

    /**
     * 玩家登出或跨维度时清理其状态，防内存泄漏。
     */
    public static void clearPlayerState(UUID playerId) {
        playerSyncStates.remove(playerId);
    }
}
