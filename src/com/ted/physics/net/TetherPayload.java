package com.ted.physics.net;

import com.ted.physics.TedPhysics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: every rope/chain tether in the player's level (a, b, kind 0=rope 1=chain, load %). */
public record TetherPayload(long[] a, long[] b, byte[] kind, byte[] load) implements CustomPacketPayload {
    public static final Type<TetherPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "tethers"));
    public static final StreamCodec<FriendlyByteBuf, TetherPayload> CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeLongArray(p.a); buf.writeLongArray(p.b); buf.writeByteArray(p.kind); buf.writeByteArray(p.load); },
            buf -> new TetherPayload(buf.readLongArray(), buf.readLongArray(), buf.readByteArray(), buf.readByteArray()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
