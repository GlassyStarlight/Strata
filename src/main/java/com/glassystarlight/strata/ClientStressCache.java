package com.glassystarlight.strata;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.world.level.ChunkPos;

/**
 * Client-side stress cache.
 * Receives stress data from server via StressSyncPayload.
 */
public class ClientStressCache {

    private static final Map<ChunkPos, Float> STRESS_CACHE = new ConcurrentHashMap<>();

    public static void updateStress(int chunkX, int chunkZ, float stress) {
        STRESS_CACHE.put(new ChunkPos(chunkX, chunkZ), stress);
    }

    public static float getStress(int chunkX, int chunkZ) {
        return STRESS_CACHE.getOrDefault(new ChunkPos(chunkX, chunkZ), -1.0F);
    }

    public static void removeStress(int chunkX, int chunkZ) {
        STRESS_CACHE.remove(new ChunkPos(chunkX, chunkZ));
    }

    public static void clear() {
        STRESS_CACHE.clear();
    }
}
