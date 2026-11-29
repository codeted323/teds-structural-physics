package com.ted.physics.net;

import com.ted.physics.TedPhysics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: how far each side of a log has been cut (S, W, N, E). All zero = cut gone. */
public record NotchPayload(long pos, float s, float w, float n, float e) implements CustomPacketPayload {
    public static final Type<NotchPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "notch"));
    public static final StreamCodec<FriendlyByteBuf, NotchPayload> CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeLong(p.pos); buf.writeFloat(p.s); buf.writeFloat(p.w); buf.writeFloat(p.n); buf.writeFloat(p.e); },
            buf -> new NotchPayload(buf.readLong(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

    public float[] faces() { return new float[]{s, w, n, e}; }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
