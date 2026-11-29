package com.ted.physics.net;

import com.ted.physics.TedPhysics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: show a one-time hint toast. */
public record HintPayload(String key) implements CustomPacketPayload {
    public static final Type<HintPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "hint"));
    public static final StreamCodec<FriendlyByteBuf, HintPayload> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeUtf(p.key), buf -> new HintPayload(buf.readUtf()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
