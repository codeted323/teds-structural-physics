package com.ted.physics.net;

import com.ted.physics.TedPhysics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: the first anchor you set for a rope/chain (kind -1 = none pending). */
public record TetherPendingPayload(long pos, byte kind) implements CustomPacketPayload {
    public static final Type<TetherPendingPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "tether_pending"));
    public static final StreamCodec<FriendlyByteBuf, TetherPendingPayload> CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeLong(p.pos); buf.writeByte(p.kind); },
            buf -> new TetherPendingPayload(buf.readLong(), buf.readByte()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
