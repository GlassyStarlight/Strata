package com.glassystarlight.strata;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * 区块地应力数据，作为 {@code LevelChunk} 的 Attachment 挂载并持久化。
 * <p>
 * 对应 strata_ai_dev_doc.md 第 4 节的数据结构要求：
 * <ul>
 *   <li>{@code stress}      当前地应力，范围 0 ~ 100</li>
 *   <li>{@code stability}   岩层承载能力（该区域能承受的最大压力）</li>
 *   <li>{@code disturbance} 采掘扰动值，会随时间衰减</li>
 *   <li>{@code lastUpdate}  最后更新时间，保存 {@code level.getGameTime()} 的绝对世界时间</li>
 *   <li>{@code playerPlacedBlocks} 玩家放置过的"天然岩体类材质"方块的局部坐标压缩值集合</li>
 * </ul>
 * <p>
 * 必须使用 NeoForge 21.1.248 的 {@link INBTSerializable}<{@code CompoundTag}>。
 * 禁止使用更高版本（21.6+）的 ValueIOSerializable / ValueOutput / ValueInput。
 */
public class ChunkStressData implements INBTSerializable<CompoundTag> {

    /** 应力最大值，对应文档中的 0 ~ 100 范围。 */
    public static final float MAX_STRESS = 100.0F;

    /** 当前地应力，范围 0 ~ 100。 */
    private float stress;
    /** 岩层承载能力（该区域能承受的最大压力）。 */
    private float stability;
    /** 采掘扰动值，随时间按经过 tick 衰减。 */
    private float disturbance;
    /** 最后更新时间，保存 level.getGameTime() 的绝对世界时间。 */
    private long lastUpdate;
    /**
     * 该区块的岩石是否曾经接触过水。
     * 一旦为 true，岩爆/坍塌的触发概率将永久下降为配置文件基础概率 × 5%。
     * 持久化存储，避免重进世界后恢复水接触惩罚。
     */
    private boolean hasTouchedWater;
    /**
     * 玩家放置过的天然岩体类材质方块的局部坐标压缩值集合。
     * <p>
     * 使用 IT-Unimi FastUtil 的 {@link LongOpenHashSet}：Vanilla 在 1.21.1 中已移除
     * {@code net.minecraft.util.LongSet}（该类型存在于 1.19/1.20），而 FastUtil 是
     * Minecraft 的传递依赖，可用且具备内存友好的原始 long 集合实现。
     */
    private final LongSet playerPlacedBlocks = new LongOpenHashSet();

    // ------------------------------------------------------------------
    // Getter / Setter
    // ------------------------------------------------------------------

    public float getStress() {
        return this.stress;
    }

    /** 设置地应力，自动钳制到 0 ~ {@link #MAX_STRESS} 范围内。 */
    public void setStress(float stress) {
        this.stress = Math.max(0.0F, Math.min(MAX_STRESS, stress));
    }

    /** 叠加地应力，允许为负值（内部向 0 方向衰减），并钳制到 0 ~ {@link #MAX_STRESS}。 */
    public void addStress(float delta) {
        this.setStress(this.stress + delta);
    }

    public float getStability() {
        return this.stability;
    }

    public void setStability(float stability) {
        this.stability = stability;
    }

    public float getDisturbance() {
        return this.disturbance;
    }

    public void setDisturbance(float disturbance) {
        this.disturbance = disturbance;
    }

    /** 叠加采掘扰动值。由调用方保证非负累加；单独使用 {@link #decayDisturbance} 处理衰减。 */
    public void addDisturbance(float delta) {
        this.disturbance += delta;
    }

    public long getLastUpdate() {
        return this.lastUpdate;
    }

    public void setLastUpdate(long lastUpdate) {
        this.lastUpdate = lastUpdate;
    }

    public boolean hasTouchedWater() {
        return this.hasTouchedWater;
    }

    public void setHasTouchedWater(boolean hasTouchedWater) {
        this.hasTouchedWater = hasTouchedWater;
    }

    public LongSet getPlayerPlacedBlocks() {
        return this.playerPlacedBlocks;
    }

    // ------------------------------------------------------------------
    // Disturbance 时间衰减
    // ------------------------------------------------------------------

    /**
     * 基于经过时间计算扰动衰减，而非逐 tick 递减。
     * <p>
     * 区块可能卸载后长时间不更新，重新加载时用 {@code currentGameTime - lastUpdate}
     * 直接算出离线期间的状态变化，避免重新模拟每一个 tick。
     *
     * @param currentGameTime 当前绝对世界时间（level.getGameTime()）
     * @param decayRate       每 tick 的衰减率（如 0.001F）
     */
    public void decayDisturbance(long currentGameTime, float decayRate) {
        if (currentGameTime <= this.lastUpdate) {
            return;
        }
        long elapsedTicks = currentGameTime - this.lastUpdate;
        this.disturbance = Math.max(0.0F, this.disturbance - decayRate * elapsedTicks);
    }

    // ------------------------------------------------------------------
    // INBTSerializable<CompoundTag>
    // ------------------------------------------------------------------

    /** NBT 字段名常量。 */
    private static final String KEY_STRESS = "stress";
    private static final String KEY_STABILITY = "stability";
    private static final String KEY_DISTURBANCE = "disturbance";
    private static final String KEY_LAST_UPDATE = "lastUpdate";
    private static final String KEY_HAS_TOUCHED_WATER = "hasTouchedWater";
    private static final String KEY_PLAYER_PLACED = "playerPlacedBlocks";

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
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

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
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
        return "ChunkStressData[" + "stress=" + this.stress
                + ", stability=" + this.stability
                + ", disturbance=" + this.disturbance
                + ", lastUpdate=" + this.lastUpdate
                + ", playerPlacedBlocks=" + this.playerPlacedBlocks.size() + "]";
    }
}
