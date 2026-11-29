package com.ted.physics.net;

import com.ted.physics.TedPhysics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: where a player's Log Hook rope is attached (or that it let go). */
public record HookPayload(int playerId, boolean active, double x, double y, double z) implements CustomPacketPayload {
    public static final Type<HookPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "hook"));
    public static final StreamCodec<FriendlyByteBuf, HookPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.playerId);
                buf.writeBoolean(p.active);
                buf.writeDouble(p.x); buf.writeDouble(p.y); buf.writeDouble(p.z);
            },
            buf -> new HookPayload(buf.readVarInt(), buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readDouble()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
