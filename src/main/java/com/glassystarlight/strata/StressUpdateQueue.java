package com.glassystarlight.strata;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * 分批处理调度器，负责地应力数据的轮询更新。
 */
public class StressUpdateQueue {

    private static final int CHUNKS_PER_TICK = 5;

    /** 队列项记录触发更新时的具体方块位置，确保岩爆发生在玩家动作的位置，而不是区块里瞎找的一个点。 */
    private record PendingUpdate(ChunkPos chunkPos, BlockPos sourcePos) {}

    private static final ConcurrentHashMap<String, Queue<PendingUpdate>> pendingQueues = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Set<ChunkPos>> pendingSets = new ConcurrentHashMap<>();

    /**
     * 将目标区块和触发事件的方块坐标加入待更新队列中。
     */
    public static void enqueue(Level level, ChunkPos chunkPos, BlockPos sourcePos) {
        if (level.isClientSide()) {
            return;
        }

        String dimId = level.dimension().location().toString();
        Set<ChunkPos> set = pendingSets.computeIfAbsent(dimId, k -> ConcurrentHashMap.newKeySet());
        
        // 确保同一个区块不会在同一维度内被反复塞入队列，防卡顿
        if (set.add(chunkPos)) {
            Queue<PendingUpdate> queue = pendingQueues.computeIfAbsent(dimId, k -> new ArrayDeque<>());
            queue.offer(new PendingUpdate(chunkPos, sourcePos));
        }
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        Level level = event.getLevel();
        if (level.isClientSide()) {
            return;
        }

        String dimId = level.dimension().location().toString();
        Queue<PendingUpdate> queue = pendingQueues.get(dimId);
        Set<ChunkPos> set = pendingSets.get(dimId);

        if (queue == null || queue.isEmpty() || set == null) {
            return;
        }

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

    private static void processUpdate(Level level, ChunkPos chunkPos, BlockPos sourcePos) {
        if (!level.hasChunk(chunkPos.x, chunkPos.z)) {
            return;
        }
        
        var chunk = level.getChunk(chunkPos.x, chunkPos.z);
        if (chunk == null) {
            return;
        }
        
        ChunkStressData data = chunk.getData(ModAttachments.STRESS_DATA);
        if (data == null) {
            return;
        }

        // 1. 进行按时间流逝的 disturbance 衰减 (衰减率设得低一点，如 0.0005F，便于累积观察)
        data.decayDisturbance(level.getGameTime(), 0.0005F);
        
        // 2. 重新计算当前总应力
        // 直接使用引发更新的确切位置（玩家挖掘或移动的位置）作为应力采样的代表点，确保岩爆发生在此处。
        float newStress = StressManager.calculate(level, chunk, sourcePos, data);
        data.setStress(newStress);

        // 3. 将最后更新时间设为当前绝对世界时间，并标记需保存
        data.setLastUpdate(level.getGameTime());
        chunk.setUnsaved(true);

        // 先把当前的实时累积应力推给客户端，让玩家能看到飙升的瞬间
        ServerStressSyncer.forceSyncToTracking(level, chunkPos, data.getStress());

        // 4. 判定并触发岩爆。爆破中心精准打击引发扰动的位置！
        RockBurstManager.tryTrigger(level, chunk, sourcePos, data);
    }

    public static void clear(Level level) {
        String dimId = level.dimension().location().toString();
        pendingQueues.remove(dimId);
        pendingSets.remove(dimId);
    }
}
