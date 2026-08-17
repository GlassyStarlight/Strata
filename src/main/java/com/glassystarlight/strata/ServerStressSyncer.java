package com.glassystarlight.strata;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/**
 * Server-side stress sync logic.
 * Tracks per-player chunk position and syncs stress data to clients.
 */
public class ServerStressSyncer {
    private static final int SYNC_DEBOUNCE_TICKS = 20;

    private static final Map<UUID, PlayerSyncState> playerSyncStates = new ConcurrentHashMap<>();

    private static class PlayerSyncState {
        ChunkPos lastChunk = null;
        long lastSyncTime = 0;
        float lastSyncedStress = -1;
        BlockPos lastStepPos = null;
    }

    private static final float STEP_DISTURBANCE = 0.5F;
    private static final double STEP_DISTANCE = 4.0D;

    private static ChunkStressData getPlayerChunkData(ServerPlayer player) {
        ChunkPos chunkPos = player.chunkPosition();
        return ChunkStressStorage.getChunkDataReadOnly((ServerLevel) player.level(), chunkPos);
    }

    private static int getGentleLevel(ServerPlayer player) {
        var lookup = player.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var gentle = lookup.get(ModEnchantments.GENTLE).orElse(null);
        if (gentle == null) return 0;
        return net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentLevel(gentle, player);
    }

    private static float gentleStepScale(int gentleLevel) {
        return switch (gentleLevel) {
            case 0 -> 1.0F;
            case 1 -> 0.75F;
            case 2 -> 0.50F;
            default -> 0.0F;
        };
    }

    public static void onPlayerTick(ServerPlayer player) {
        if (player.isSpectator()) return;

        UUID playerId = player.getUUID();
        ChunkPos currentChunk = player.chunkPosition();
        long currentTime = player.level().getGameTime();
        BlockPos currentPos = player.blockPosition();

        PlayerSyncState state = playerSyncStates.computeIfAbsent(playerId, k -> new PlayerSyncState());

        // 1. Step-based disturbance
        if (state.lastStepPos == null) {
            state.lastStepPos = currentPos;
        } else if (state.lastStepPos.distSqr(currentPos) >= STEP_DISTANCE * STEP_DISTANCE) {
            int gentleLevel = getGentleLevel(player);
            float stepScale = gentleStepScale(gentleLevel);
            if (stepScale > 0.0F) {
                ChunkStressData data = getPlayerChunkData(player);
                if (data != null) {
                    data.addDisturbance(STEP_DISTURBANCE * stepScale);
                    StressUpdateQueue.enqueue(player.level(), currentChunk, currentPos);
                }
            }
            state.lastStepPos = currentPos;
        }

        // 2. Sync logic
        boolean chunkChanged = !currentChunk.equals(state.lastChunk);
        boolean debouncePassed = (currentTime - state.lastSyncTime) >= SYNC_DEBOUNCE_TICKS;

        if (chunkChanged || debouncePassed) {
            ChunkStressData data = getPlayerChunkData(player);
            if (data == null) return;

            float currentStress = data.getStress();

            if (!chunkChanged && Math.abs(currentStress - state.lastSyncedStress) < 0.1f) {
                return;
            }

            ServerPlayNetworking.send(player, new StressSyncPayload(currentChunk.x, currentChunk.z, currentStress));

            state.lastChunk = currentChunk;
            state.lastSyncTime = currentTime;
            state.lastSyncedStress = currentStress;
        }
    }

    public static void forceSyncToTracking(ServerLevel level, ChunkPos chunkPos, float stress) {
        StressSyncPayload payload = new StressSyncPayload(chunkPos.x, chunkPos.z, stress);
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player.level() == level && player.chunkPosition().x == chunkPos.x && player.chunkPosition().z == chunkPos.z) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    public static void clearPlayerState(UUID playerId) {
        playerSyncStates.remove(playerId);
    }

    public static void clearAll() {
        playerSyncStates.clear();
    }
}
