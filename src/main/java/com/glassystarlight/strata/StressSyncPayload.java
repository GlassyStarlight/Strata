package com.glassystarlight.strata;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 同步区块地应力（stress）数据的 Payload 包。
 * <p>
 * 对应 strata_ai_dev_doc.md 第 8 节要求：
 * - 仅同步 chunkX, chunkZ, stress 三个字段。
 * - 从 Server 同步到 Client 用于显示。
 * <p>
 * 基于 NeoForge 1.21.1 / 21.1.x 的网络系统范式：
 * 使用 {@link CustomPacketPayload} 与 {@link StreamCodec}。
 */
public record StressSyncPayload(int chunkX, int chunkZ, float stress) implements CustomPacketPayload {

    /** 注册名 */
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Strata.MODID, "stress_sync");
    
    /** 包类型 */
    public static final Type<StressSyncPayload> TYPE = new Type<>(ID);

    /**
     * 流编解码器 (StreamCodec)，负责将数据写入 ByteBuf 或从中读取。
     * NeoForge 21.1.x 的推荐写法：使用 CustomPacketPayload.codec() 委托给静态编解码方法。
     */
    public static final StreamCodec<FriendlyByteBuf, StressSyncPayload> STREAM_CODEC =
            CustomPacketPayload.codec(StressSyncPayload::write, StressSyncPayload::new);

    /** 反序列化构造 */
    private StressSyncPayload(FriendlyByteBuf buf) {
        this(buf.readInt(), buf.readInt(), buf.readFloat());
    }

    /** 序列化写入 */
    private void write(FriendlyByteBuf buf) {
        buf.writeInt(this.chunkX);
        buf.writeInt(this.chunkZ);
        buf.writeFloat(this.stress);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /**
     * 处理收到的同步包。
     * 在 Phase 1，我们将其委托给客户端缓存（ClientStressCache），
     * 避免服务端/数据类与仅存在于客户端的类产生物理耦合（类加载错误）。
     */
    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            StrataClient.updateStressCache(this.chunkX, this.chunkZ, this.stress);
        });
    }
}
