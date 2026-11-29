package com.ted.physics;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

/** Remembers which blocks were placed by players, per dimension. Natural terrain is never tracked. */
public class PlacedBlocks extends SavedData {
    private final Long2ObjectOpenHashMap<LongOpenHashSet> byChunk = new Long2ObjectOpenHashMap<>();

    public static PlacedBlocks get(ServerLevel level) { return named(level, "tedphysics_placed"); }

    /** Another saved set of positions with the same layout (e.g. dirt ceilings players have dug under). */
    public static PlacedBlocks named(ServerLevel level, String name) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(PlacedBlocks::new, PlacedBlocks::load, null), name);
    }

    public boolean anyInChunk(long chunkKey) {
        LongOpenHashSet s = byChunk.get(chunkKey);
        return s != null && !s.isEmpty();
    }

    public int size() {
        int n = 0;
        for (LongOpenHashSet s : byChunk.values()) n += s.size();
        return n;
    }

    private static long chunkKey(long pos) {
        return ChunkPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4);
    }

    public boolean isPlaced(long pos) {
        LongOpenHashSet s = byChunk.get(chunkKey(pos));
        return s != null && s.contains(pos);
    }

    public boolean isPlaced(BlockPos pos) { return isPlaced(pos.asLong()); }

    public void add(BlockPos pos) {
        if (byChunk.computeIfAbsent(chunkKey(pos.asLong()), k -> new LongOpenHashSet()).add(pos.asLong())) setDirty();
    }

    public void remove(long pos) {
        long ck = chunkKey(pos);
        LongOpenHashSet s = byChunk.get(ck);
        if (s != null && s.remove(pos)) {
            if (s.isEmpty()) byChunk.remove(ck);
            setDirty();
        }
    }

    public void remove(BlockPos pos) { remove(pos.asLong()); }

    /** Any one placed position in the chunk, or Long.MIN_VALUE. */
    public long anyIn(ChunkPos chunk) {
        LongOpenHashSet s = byChunk.get(chunk.toLong());
        if (s == null || s.isEmpty()) return Long.MIN_VALUE;
        return s.iterator().nextLong();
    }

    public LongOpenHashSet inChunk(long chunkKey) { return byChunk.get(chunkKey); }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (var e : byChunk.long2ObjectEntrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("c", e.getLongKey());
            c.putLongArray("p", e.getValue().toLongArray());
            list.add(c);
        }
        tag.put("chunks", list);
        return tag;
    }

    public static PlacedBlocks load(CompoundTag tag, HolderLookup.Provider registries) {
        PlacedBlocks d = new PlacedBlocks();
        ListTag list = tag.getList("chunks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            d.byChunk.put(c.getLong("c"), new LongOpenHashSet(c.getLongArray("p")));
        }
        return d;
    }
}
