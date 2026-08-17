package com.glassystarlight.strata;

import java.util.function.Supplier;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * 区块 Attachment 注册。
 * <p>
 * 对应 strata_ai_dev_doc.md 第 4 节：注册 {@code ChunkStressData}。
 * 借助 {@link AttachmentType#serializable(Supplier)} 快捷注册支持
 * {@link net.neoforged.neoforge.common.util.INBTSerializable} 的数据类型。
 */
public class ModAttachments {

    /** 使用 NeoForge 的 ATTACHMENT_TYPES 注册表创建 DeferredRegister。 */
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Strata.MODID);

    /**
     * 注册地应力数据的 AttachmentType。
     * 因为 {@link ChunkStressData} 已实现 INBTSerializable<CompoundTag>，
     * 直接使用 serializable() 提供基于 NBT 的持久化支持。
     */
    public static final Supplier<AttachmentType<ChunkStressData>> STRESS_DATA =
            ATTACHMENT_TYPES.register(
                    "stress_data",
                    () -> AttachmentType.serializable(ChunkStressData::new).build()
            );

    /**
     * 将注册器绑定到 Mod 事件总线。
     * 在 {@link Strata} 构造函数中调用此方法。
     *
     * @param modEventBus Mod 事件总线
     */
    public static void register(IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
    }
}
