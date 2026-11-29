package com.ted.physics;

import com.ted.physics.net.HintPayload;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** One-time hint toasts per player (remembered across deaths and sessions). */
public final class Hints {
    private static final String TAG = "tedphysics_hints";

    private Hints() {}

    static CompoundTag tag(ServerPlayer p) {
        CompoundTag root = p.getPersistentData();
        if (!root.contains(TAG)) root.put(TAG, new CompoundTag());
        return root.getCompound(TAG);
    }

    public static void once(ServerPlayer p, String key) {
        CompoundTag t = tag(p);
        if (t.getBoolean(key)) return;
        t.putBoolean(key, true);
        PacketDistributor.sendToPlayer(p, new HintPayload(key));
    }

    /** Keep the "already shown" flags when a player respawns. */
    public static void copy(ServerPlayer from, ServerPlayer to) {
        CompoundTag src = from.getPersistentData().getCompound(TAG);
        to.getPersistentData().put(TAG, src.copy());
    }
}
