package com.ted.physics;

import com.ted.physics.net.NotchPayload;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Lumberjack felling. Chopping the base log of a tree takes the same total time as always, but if you stop
 * partway the cut stays. Each side remembers how much was cut from it. The tree falls toward the side that was
 * notched; if all the cutting came from one side, it falls toward that side (toward the person chopping).
 */
public final class Notches extends SavedData {
    /** Per base log: cut fraction per horizontal side, indexed by Direction.get2DDataValue(). */
    private final Long2ObjectOpenHashMap<float[]> cuts = new Long2ObjectOpenHashMap<>();

    record Mining(BlockPos pos, Direction face, long startTick) {}
    private static final Map<UUID, Mining> MINING = new HashMap<>();
    private static final ThreadLocal<Boolean> RAW = ThreadLocal.withInitial(() -> false);

    public static Notches get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(Notches::new, Notches::load, null), "tedphysics_notches");
    }

    public static boolean enabled() { return Config.FELLING_MODE.get() == Config.FellingMode.LUMBERJACK; }

    /** Any natural trunk log with at least 2 more logs stacked on top of it can be notched. */
    public static boolean isTrunkBase(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.is(BlockTags.LOGS)) return false;
        if (PlacedBlocks.get(level).isPlaced(pos)) return false;
        for (int i = 1; i <= 2; i++) if (!level.getBlockState(pos.above(i)).is(BlockTags.LOGS)) return false;
        return true;
    }

    public float total(long pos) {
        float[] c = cuts.get(pos);
        if (c == null) return 0;
        return Math.min(0.97f, c[0] + c[1] + c[2] + c[3]);
    }

    // ---- mining hooks ----

    public static Direction sideFacing(ServerPlayer p, Direction clicked) {
        if (clicked != null && clicked.getAxis().isHorizontal()) return clicked;
        return p.getDirection().getOpposite();
    }

    public static void startMining(ServerPlayer p, BlockPos pos, Direction face) {
        MINING.put(p.getUUID(), new Mining(pos.immutable(), sideFacing(p, face), p.serverLevel().getGameTime()));
    }

    /** Player let go before the log broke: keep the cut they made. */
    public static void abortMining(ServerPlayer p, BlockPos pos) {
        Mining m = MINING.remove(p.getUUID());
        if (m == null || !m.pos.equals(pos)) return;
        ServerLevel level = p.serverLevel();
        BlockState state = level.getBlockState(pos);
        if (!isTrunkBase(level, pos, state)) return;
        long ticks = level.getGameTime() - m.startTick;
        if (ticks <= 0) return;
        float raw;
        RAW.set(true);
        try {
            raw = state.getDestroyProgress(p, level, pos);
        } finally {
            RAW.set(false);
        }
        float added = Math.min(1f, ticks * raw);
        Notches n = get(level);
        float[] c = n.cuts.computeIfAbsent(pos.asLong(), k -> new float[4]);
        c[m.face.get2DDataValue()] += added;
        n.setDirty();
        sync(level, pos, c);
    }

    /** Tests: put a cut of the given size on one side of a log. */
    public static void testCut(ServerLevel level, BlockPos pos, Direction face, float amount) {
        Notches n = get(level);
        float[] c = n.cuts.computeIfAbsent(pos.asLong(), k -> new float[4]);
        c[face.get2DDataValue()] = amount;
        n.setDirty();
        sync(level, pos, c);
    }

    /** Speed multiplier so the remaining cut takes the remaining time. */
    public static float speedFactor(float total) {
        return total <= 0 ? 1f : 1f / Math.max(0.03f, 1f - total);
    }

    public static boolean rawSpeed() { return RAW.get(); }

    /**
     * The log is cut through: which way does the tree fall? Toward whichever side has the biggest cut, counting the
     * finishing chop. Real technique works: notch deep on the side you want it to go, finish from the back with less.
     * Clears the notch.
     */
    public static Vector3d fallDirection(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        Mining m = MINING.remove(p.getUUID());
        Direction last = (m != null && m.pos.equals(pos)) ? m.face : p.getDirection().getOpposite();
        Notches n = get(level);
        float[] c = n.cuts.remove(pos.asLong());
        if (c != null) { n.setDirty(); sync(level, pos, null); }
        float[] cut = c == null ? new float[4] : c.clone();
        float total = Math.min(1f, cut[0] + cut[1] + cut[2] + cut[3]);
        cut[last.get2DDataValue()] += Math.max(0f, 1f - total); // the finishing chop
        Direction toward = last;
        float best = cut[last.get2DDataValue()];
        for (Direction d : Direction.Plane.HORIZONTAL) {
            float v = cut[d.get2DDataValue()];
            if (v > best + 1e-4f) { best = v; toward = d; }
        }
        return new Vector3d(toward.getStepX(), 0, toward.getStepZ());
    }

    public static void clear(ServerLevel level, BlockPos pos) {
        Notches n = get(level);
        if (n.cuts.remove(pos.asLong()) != null) { n.setDirty(); sync(level, pos, null); }
    }

    public boolean has(long pos) { return cuts.containsKey(pos); }

    private static NotchPayload payload(long pos, float[] c) {
        if (c == null) return new NotchPayload(pos, 0, 0, 0, 0);
        return new NotchPayload(pos, c[0], c[1], c[2], c[3]);
    }

    private static void sync(ServerLevel level, BlockPos pos, float[] c) {
        PacketDistributor.sendToPlayersNear(level, null, pos.getX(), pos.getY(), pos.getZ(), 128, payload(pos.asLong(), c));
    }

    public static void sendChunk(ServerPlayer player, ServerLevel level, ChunkPos chunk) {
        Notches n = get(level);
        if (n.cuts.isEmpty()) return;
        for (var e : n.cuts.long2ObjectEntrySet()) {
            long p = e.getLongKey();
            if ((BlockPos.getX(p) >> 4) == chunk.x && (BlockPos.getZ(p) >> 4) == chunk.z) {
                PacketDistributor.sendToPlayer(player, payload(p, e.getValue()));
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (var e : cuts.long2ObjectEntrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("p", e.getLongKey());
            float[] v = e.getValue();
            c.putFloat("s", v[0]); c.putFloat("w", v[1]); c.putFloat("n", v[2]); c.putFloat("e", v[3]);
            list.add(c);
        }
        tag.put("cuts", list);
        return tag;
    }

    public static Notches load(CompoundTag tag, HolderLookup.Provider registries) {
        Notches n = new Notches();
        ListTag list = tag.getList("cuts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            n.cuts.put(c.getLong("p"), new float[]{c.getFloat("s"), c.getFloat("w"), c.getFloat("n"), c.getFloat("e")});
        }
        return n;
    }
}
