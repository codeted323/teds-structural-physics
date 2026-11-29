package com.ted.physics.net;

import com.ted.physics.TedPhysics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: stress percentages for blocks (0-100), plus positions to forget. */
public record StressPayload(long[] clear, long[] pos, byte[] pct) implements CustomPacketPayload {
    public static final Type<StressPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "stress"));

    public static final StreamCodec<FriendlyByteBuf, StressPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeLongArray(p.clear);
                buf.writeLongArray(p.pos);
                buf.writeByteArray(p.pct);
            },
            buf -> new StressPayload(buf.readLongArray(), buf.readLongArray(), buf.readByteArray()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
