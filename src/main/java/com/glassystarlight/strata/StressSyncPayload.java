package com.glassystarlight.strata;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Stress sync payload - sent from server to client with chunk stress value.
 * Uses Fabric networking (CustomPacketPayload + StreamCodec).
 */
public record StressSyncPayload(int chunkX, int chunkZ, float stress) implements CustomPacketPayload {

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Strata.MOD_ID, "stress_sync");
    public static final Type<StressSyncPayload> TYPE = new Type<>(ID);

    public static final StreamCodec<FriendlyByteBuf, StressSyncPayload> STREAM_CODEC =
            CustomPacketPayload.codec(StressSyncPayload::write, StressSyncPayload::new);

    public StressSyncPayload(FriendlyByteBuf buf) {
        this(buf.readInt(), buf.readInt(), buf.readFloat());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeInt(this.chunkX);
        buf.writeInt(this.chunkZ);
        buf.writeFloat(this.stress);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
