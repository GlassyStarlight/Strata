package com.glassystarlight.strata;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.world.level.ChunkPos;

/**
 * 客户端专属：地应力缓存。
 * <p>
 * 用于接收服务端通过 {@link StressSyncPayload} 下发的地应力数据，
 * 供 Debug/HUD 界面快速读取，避免客户端直接访问不具备实时数据的 Attachment。
 */
public class ClientStressCache {

    /** 客户端当前已加载区块的应力缓存。 */
    private static final Map<ChunkPos, Float> STRESS_CACHE = new ConcurrentHashMap<>();

    /**
     * 更新指定区块的应力值（由同步包触发）。
     *
     * @param chunkX 区块 X
     * @param chunkZ 区块 Z
     * @param stress 最新应力
     */
    public static void updateStress(int chunkX, int chunkZ, float stress) {
        STRESS_CACHE.put(new ChunkPos(chunkX, chunkZ), stress);
    }

    /**
     * 获取指定区块的应力缓存。
     *
     * @param chunkX 区块 X
     * @param chunkZ 区块 Z
     * @return 应力值，若无缓存则返回 -1.0F
     */
    public static float getStress(int chunkX, int chunkZ) {
        return STRESS_CACHE.getOrDefault(new ChunkPos(chunkX, chunkZ), -1.0F);
    }

    /**
     * 清理指定区块的缓存（区块卸载时调用）。
     */
    public static void removeStress(int chunkX, int chunkZ) {
        STRESS_CACHE.remove(new ChunkPos(chunkX, chunkZ));
    }

    /**
     * 清空所有缓存（切换维度或断开连接时调用）。
     */
    public static void clear() {
        STRESS_CACHE.clear();
    }
}
