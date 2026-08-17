package com.glassystarlight.strata;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Replaces NeoForge Attachment system with a Fabric-friendly SavedData approach.
 * Stores per-chunk ChunkStressData keyed by ChunkPos.
 */
public class ChunkStressStorage extends SavedData {

    private static final String DATA_NAME = Strata.MOD_ID + "_stress_data";
    private final Map<Long, ChunkStressData> dataMap = new ConcurrentHashMap<>();

    public ChunkStressStorage() {
        super();
    }

    public static ChunkStressStorage get(ServerLevel level) {
        DimensionDataStorage storage = level.getDataStorage();
        return storage.computeIfAbsent(new SavedData.Factory<>(
                ChunkStressStorage::new,
                ChunkStressStorage::load,
                null
        ), DATA_NAME);
    }

    public static ChunkStressStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        ChunkStressStorage storage = new ChunkStressStorage();
        for (String key : tag.getAllKeys()) {
            try {
                long posLong = Long.parseLong(key);
                CompoundTag chunkTag = tag.getCompound(key);
                ChunkStressData data = new ChunkStressData();
                data.deserializeNBT(chunkTag);
                storage.dataMap.put(posLong, data);
            } catch (NumberFormatException ignored) {
            }
        }
        return storage;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        for (Map.Entry<Long, ChunkStressData> entry : dataMap.entrySet()) {
            tag.put(String.valueOf(entry.getKey()), entry.getValue().serializeNBT());
        }
        return tag;
    }

    public ChunkStressData getOrCreate(ChunkPos pos) {
        return dataMap.computeIfAbsent(pos.toLong(), k -> new ChunkStressData());
    }

    public ChunkStressData get(ChunkPos pos) {
        return dataMap.get(pos.toLong());
    }

    public void remove(ChunkPos pos) {
        dataMap.remove(pos.toLong());
    }

    /**
     * Convenience: get or create stress data for a chunk in a server level.
     */
    public static ChunkStressData getChunkData(ServerLevel level, ChunkPos pos) {
        return get(level).getOrCreate(pos);
    }

    /**
     * Convenience: get stress data for a chunk (may return null).
     */
    public static ChunkStressData getChunkDataReadOnly(ServerLevel level, ChunkPos pos) {
        return get(level).get(pos);
    }
}
