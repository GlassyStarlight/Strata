package com.glassystarlight.strata;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Batched stress-update queue.
 * Processes up to CHUNKS_PER_TICK chunks per world tick.
 */
public class StressUpdateQueue {

    private static final int CHUNKS_PER_TICK = 5;

    private record PendingUpdate(ChunkPos chunkPos, BlockPos sourcePos) {}

    private static final ConcurrentHashMap<String, Queue<PendingUpdate>> pendingQueues = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Set<ChunkPos>> pendingSets = new ConcurrentHashMap<>();

    public static void enqueue(Level level, ChunkPos chunkPos, BlockPos sourcePos) {
        if (level.isClientSide()) return;

        String dimId = level.dimension().location().toString();
        Set<ChunkPos> set = pendingSets.computeIfAbsent(dimId, k -> ConcurrentHashMap.newKeySet());

        if (set.add(chunkPos)) {
            Queue<PendingUpdate> queue = pendingQueues.computeIfAbsent(dimId, k -> new ArrayDeque<>());
            queue.offer(new PendingUpdate(chunkPos, sourcePos));
        }
    }

    public static void onWorldTick(ServerLevel level) {
        if (level.isClientSide()) return;

        String dimId = level.dimension().location().toString();
        Queue<PendingUpdate> queue = pendingQueues.get(dimId);
        Set<ChunkPos> set = pendingSets.get(dimId);

        if (queue == null || queue.isEmpty() || set == null) return;

        int processed = 0;
        while (!queue.isEmpty() && processed < CHUNKS_PER_TICK) {
            PendingUpdate pending = queue.poll();
            if (pending != null) {
                set.remove(pending.chunkPos());
                processUpdate(level, pending.chunkPos(), pending.sourcePos());
                processed++;
            }
        }
    }

    private static void processUpdate(ServerLevel level, ChunkPos chunkPos, BlockPos sourcePos) {
        if (!level.hasChunk(chunkPos.x, chunkPos.z)) return;

        var chunk = level.getChunk(chunkPos.x, chunkPos.z);
        if (chunk == null) return;

        ChunkStressData data = ChunkStressStorage.getChunkDataReadOnly(level, chunkPos);
        if (data == null) return;

        data.decayDisturbance(level.getGameTime(), 0.0005F);

        float newStress = StressManager.calculate(level, chunk, sourcePos, data);
        data.setStress(newStress);

        data.setLastUpdate(level.getGameTime());
        ChunkStressStorage.get(level).setDirty();

        ServerStressSyncer.forceSyncToTracking(level, chunkPos, data.getStress());

        RockBurstManager.tryTrigger(level, chunk, sourcePos, data);
    }

    public static void clear(Level level) {
        String dimId = level.dimension().location().toString();
        pendingQueues.remove(dimId);
        pendingSets.remove(dimId);
    }
}
