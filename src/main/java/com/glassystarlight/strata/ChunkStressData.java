package com.glassystarlight.strata;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

/**
 * Per-chunk stress data.
 * In Fabric, this is managed by ChunkStressStorage instead of NeoForge Attachments.
 */
public class ChunkStressData {

    public static final float MAX_STRESS = 100.0F;

    private float stress;
    private float stability;
    private float disturbance;
    private long lastUpdate;
    private boolean hasTouchedWater;
    private final LongSet playerPlacedBlocks = new LongOpenHashSet();

    // ------------------------------------------------------------------
    // Getter / Setter
    // ------------------------------------------------------------------

    public float getStress() { return this.stress; }

    public void setStress(float stress) {
        this.stress = Math.max(0.0F, Math.min(MAX_STRESS, stress));
    }

    public void addStress(float delta) { this.setStress(this.stress + delta); }

    public float getStability() { return this.stability; }
    public void setStability(float stability) { this.stability = stability; }

    public float getDisturbance() { return this.disturbance; }
    public void setDisturbance(float disturbance) { this.disturbance = disturbance; }

    public void addDisturbance(float delta) { this.disturbance += delta; }

    public long getLastUpdate() { return this.lastUpdate; }
    public void setLastUpdate(long lastUpdate) { this.lastUpdate = lastUpdate; }

    public boolean hasTouchedWater() { return this.hasTouchedWater; }
    public void setHasTouchedWater(boolean hasTouchedWater) { this.hasTouchedWater = hasTouchedWater; }

    public LongSet getPlayerPlacedBlocks() { return this.playerPlacedBlocks; }

    // ------------------------------------------------------------------
    // Disturbance decay
    // ------------------------------------------------------------------

    public void decayDisturbance(long currentGameTime, float decayRate) {
        if (currentGameTime <= this.lastUpdate) return;
        long elapsedTicks = currentGameTime - this.lastUpdate;
        this.disturbance = Math.max(0.0F, this.disturbance - decayRate * elapsedTicks);
    }

    // ------------------------------------------------------------------
    // NBT Serialization (manual, no INBTSerializable)
    // ------------------------------------------------------------------

    private static final String KEY_STRESS = "stress";
    private static final String KEY_STABILITY = "stability";
    private static final String KEY_DISTURBANCE = "disturbance";
    private static final String KEY_LAST_UPDATE = "lastUpdate";
    private static final String KEY_HAS_TOUCHED_WATER = "hasTouchedWater";
    private static final String KEY_PLAYER_PLACED = "playerPlacedBlocks";

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat(KEY_STRESS, this.stress);
        tag.putFloat(KEY_STABILITY, this.stability);
        tag.putFloat(KEY_DISTURBANCE, this.disturbance);
        tag.putLong(KEY_LAST_UPDATE, this.lastUpdate);
        tag.putBoolean(KEY_HAS_TOUCHED_WATER, this.hasTouchedWater);
        if (!this.playerPlacedBlocks.isEmpty()) {
            tag.put(KEY_PLAYER_PLACED, new LongArrayTag(this.playerPlacedBlocks.toLongArray()));
        }
        return tag;
    }

    public void deserializeNBT(CompoundTag nbt) {
        this.stress = nbt.getFloat(KEY_STRESS);
        this.stability = nbt.getFloat(KEY_STABILITY);
        this.disturbance = nbt.getFloat(KEY_DISTURBANCE);
        this.lastUpdate = nbt.getLong(KEY_LAST_UPDATE);
        this.hasTouchedWater = nbt.getBoolean(KEY_HAS_TOUCHED_WATER);
        this.playerPlacedBlocks.clear();
        if (nbt.contains(KEY_PLAYER_PLACED)) {
            long[] values = nbt.getLongArray(KEY_PLAYER_PLACED);
            for (long value : values) {
                this.playerPlacedBlocks.add(value);
            }
        }
    }

    @Override
    public String toString() {
        return "ChunkStressData[stress=" + this.stress
                + ", stability=" + this.stability
                + ", disturbance=" + this.disturbance
                + ", lastUpdate=" + this.lastUpdate
                + ", playerPlacedBlocks=" + this.playerPlacedBlocks.size() + "]";
    }
}
