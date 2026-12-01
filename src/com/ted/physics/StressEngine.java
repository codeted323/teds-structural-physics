package com.ted.physics;

import com.ted.physics.net.StressPayload;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Span model: every player-placed block gets a "reach" distance from solid support.
 * Resting on natural ground = 0. A block on top of another inherits its reach (load is carried down).
 * Sideways or hanging adds 1. If reach exceeds the material's limit, it snaps and falls as one piece.
 */
public final class StressEngine {
    private static final Direction[] DIRS = Direction.values();
    private static final int UNREACHED = Integer.MAX_VALUE;

    static final class LevelState {
        final LongLinkedOpenHashSet dirty = new LongLinkedOpenHashSet();
        final ConcurrentLinkedQueue<Long> loadedChunks = new ConcurrentLinkedQueue<>();
        final Long2ObjectOpenHashMap<Long2ByteOpenHashMap> stressByChunk = new Long2ObjectOpenHashMap<>();
    }

    private static final Map<ServerLevel, LevelState> STATES = new WeakHashMap<>();

    private StressEngine() {}

    static LevelState state(ServerLevel level) {
        return STATES.computeIfAbsent(level, l -> new LevelState());
    }

    public static boolean inSubLevelPlot(ServerLevel level, BlockPos pos) {
        try {
            SubLevelContainer c = SubLevelContainer.getContainer(level);
            return c != null && c.inBounds(pos);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void markDirty(ServerLevel level, BlockPos pos) {
        state(level).dirty.add(pos.asLong());
    }

    public static void chunkLoaded(ServerLevel level, ChunkPos chunk) {
        state(level).loadedChunks.add(chunk.toLong());
    }

    public static void tick(ServerLevel level) {
        if (!Config.SPAN_ENABLED.get()) return;
        LevelState st = state(level);
        if (!st.loadedChunks.isEmpty()) {
            PlacedBlocks placed = PlacedBlocks.get(level);
            Long ck;
            int n = 0;
            while (n++ < 64 && (ck = st.loadedChunks.poll()) != null) {
                long any = placed.anyIn(new ChunkPos(ck));
                if (any != Long.MIN_VALUE) st.dirty.add(any);
            }
        }
        if (st.dirty.isEmpty() || level.getGameTime() % 2 != 0) return;
        PlacedBlocks placed = PlacedBlocks.get(level);
        LongOpenHashSet handled = new LongOpenHashSet();
        int budget = 4;
        while (budget > 0 && !st.dirty.isEmpty()) {
            long seed = st.dirty.removeFirstLong();
            if (handled.contains(seed)) continue;
            budget--;
            try {
                evaluate(level, st, placed, BlockPos.of(seed), handled);
            } catch (Throwable t) {
                TedPhysics.LOG.error("Stress evaluation failed near {}", BlockPos.of(seed), t);
            }
        }
    }

    private static boolean isNaturalSupport(ServerLevel level, PlacedBlocks placed, BlockPos pos) {
        if (placed.isPlaced(pos)) return false;
        if (!level.isLoaded(pos)) return true; // assume unloaded terrain holds
        BlockState s = level.getBlockState(pos);
        if (!Materials.structural(level, pos, s)) return false;
        // Only sturdy natural ground holds things up: not leaves, moss, snow or other soft stuff.
        if (s.is(net.minecraft.tags.BlockTags.LEAVES) || s.canBeReplaced()) return false;
        float hardness = s.getDestroySpeed(level, pos);
        return hardness < 0 || hardness >= 0.4f;
    }

    /** Stairs work as angled braces: they pass load diagonally down toward whatever holds them. */
    static boolean isBrace(BlockState s) {
        return s.getBlock() instanceof net.minecraft.world.level.block.StairBlock;
    }

    private static final int[][] DIAG = {{1,1,0},{-1,1,0},{0,1,1},{0,1,-1},{1,-1,0},{-1,-1,0},{0,-1,1},{0,-1,-1}};

    private static void evaluate(ServerLevel level, LevelState st, PlacedBlocks placed, BlockPos seed, LongOpenHashSet handled) {
        // 1. Gather the connected player-built structure around the seed.
        LongOpenHashSet comp = new LongOpenHashSet();
        LongArrayFIFOQueue q = new LongArrayFIFOQueue();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        tryAdd(level, placed, seed, comp, q);
        for (Direction d : DIRS) tryAdd(level, placed, m.setWithOffset(seed, d), comp, q);
        int cap = Config.MAX_COMPONENT_BLOCKS.get();
        boolean tooBig = false;
        while (!q.isEmpty()) {
            long p = q.dequeueLong();
            for (Direction d : DIRS) {
                m.set(p).move(d);
                if (!comp.contains(m.asLong())) tryAdd(level, placed, m, comp, q);
            }
            BlockPos bp0 = BlockPos.of(p);
            boolean pBrace = isBrace(level.getBlockState(bp0));
            for (int[] o : DIAG) {
                m.set(bp0.getX() + o[0], bp0.getY() + o[1], bp0.getZ() + o[2]);
                if (comp.contains(m.asLong())) continue;
                if (pBrace || isBrace(level.getBlockState(m))) tryAdd(level, placed, m, comp, q);
            }
            if (comp.size() > cap) { tooBig = true; break; }
        }
        handled.addAll(comp);
        if (comp.isEmpty() || tooBig) return;
        // A carriage hanging on a lift rope is held by the rope, not by its own reach. Take it out of the structure
        // (stress 0) and judge what's left, such as the bridge the pulley hangs from, on its own.
        LongOpenHashSet carriage = LiftService.hangingCarriages(level, comp);
        if (!carriage.isEmpty()) {
            LongArrayList sp = new LongArrayList();
            it.unimi.dsi.fastutil.bytes.ByteArrayList sc = new it.unimi.dsi.fastutil.bytes.ByteArrayList();
            for (LongIterator it = carriage.iterator(); it.hasNext(); ) {
                long p = it.nextLong();
                if (!comp.remove(p)) continue;
                removeStress(st, p);
                putStress(st, p, (byte) 0);
                sp.add(p); sc.add((byte) 0);
            }
            broadcast(level, seed, new long[0], sp.toLongArray(), sc.toByteArray());
            if (comp.isEmpty()) return;
        }

        // 2. Repeatedly remove whatever is over its limit (and whatever loses its path to support as a result).
        LongOpenHashSet fall = new LongOpenHashSet();
        Long2IntOpenHashMap dist = null;
        Long2IntOpenHashMap limits = new Long2IntOpenHashMap();
        for (LongIterator it = comp.iterator(); it.hasNext(); ) {
            long p = it.nextLong();
            limits.put(p, Materials.limit(level.getBlockState(BlockPos.of(p))));
        }
        LongOpenHashSet braces = new LongOpenHashSet();
        for (LongIterator it = comp.iterator(); it.hasNext(); ) {
            long p = it.nextLong();
            if (isBrace(level.getBlockState(BlockPos.of(p)))) braces.add(p);
        }
        boolean wholeSpan = Config.COLLAPSE_WHOLE_SPAN.get();
        List<Tethers.Tether> tethers = Config.TETHERS_ENABLED.get() ? new ArrayList<>(Tethers.touching(level, comp)) : new ArrayList<>();
        Long2IntOpenHashMap origin = new Long2IntOpenHashMap();
        for (int iter = 0; iter < 8; iter++) {
            origin.clear();
            dist = distances(level, placed, comp, fall, braces, tethers, origin);
            // A rope or chain carrying more than it can hold snaps first; then the span is judged again without it.
            if (!tethers.isEmpty()) {
                int[] load = new int[tethers.size()];
                for (LongIterator it = comp.iterator(); it.hasNext(); ) {
                    long p = it.nextLong();
                    if (fall.contains(p)) continue;
                    int o = origin.getOrDefault(p, -1);
                    if (o >= 0) load[o]++;
                }
                boolean snapped = false;
                for (int i = tethers.size() - 1; i >= 0; i--) {
                    Tethers.Tether t = tethers.get(i);
                    int holds = Math.max(1, Tethers.capacity(t.kind));
                    Tethers.setLoad(level, t, Math.round(load[i] * 100f / holds));
                    if (load[i] > holds) {
                        Tethers.snap(level, t);
                        tethers.remove(i);
                        snapped = true;
                    }
                }
                if (snapped) { iter--; if (tethers.size() > 64) break; continue; }
            }
            LongArrayList fails = new LongArrayList();
            for (LongIterator it = comp.iterator(); it.hasNext(); ) {
                long p = it.nextLong();
                if (fall.contains(p)) continue;
                int dv = dist.getOrDefault(p, UNREACHED);
                if (dv == UNREACHED || dv > limits.get(p)) fails.add(p);
            }
            if (fails.isEmpty()) break;
            fall.addAll(fails);
            if (wholeSpan) {
                // Break at the last vertical support: everything connected to the failure that isn't
                // sitting on a grounded column (reach > 0) goes down with it, as one piece.
                LongArrayFIFOQueue q2 = new LongArrayFIFOQueue();
                for (int i = 0; i < fails.size(); i++) q2.enqueue(fails.getLong(i));
                while (!q2.isEmpty()) {
                    BlockPos bp = BlockPos.of(q2.dequeueLong());
                    for (Direction d : DIRS) {
                        long n = m.setWithOffset(bp, d).asLong();
                        if (!comp.contains(n) || fall.contains(n)) continue;
                        if (dist.getOrDefault(n, UNREACHED) == 0) continue; // grounded column: stays
                        fall.add(n);
                        q2.enqueue(n);
                    }
                }
            }
        }

        // 3. Update the stress picture for clients.
        LongArrayList sendPos = new LongArrayList();
        it.unimi.dsi.fastutil.bytes.ByteArrayList sendPct = new it.unimi.dsi.fastutil.bytes.ByteArrayList();
        for (LongIterator it = comp.iterator(); it.hasNext(); ) {
            long p = it.nextLong();
            removeStress(st, p);
            if (fall.contains(p)) continue;
            int dv = dist.getOrDefault(p, 0);
            int lim = Math.max(1, limits.get(p));
            byte pct = (byte) Math.min(100, Math.round(dv * 100f / lim));
            putStress(st, p, pct);
            sendPos.add(p);
            sendPct.add(pct);
        }
        BlockPos center = seed;
        broadcast(level, center, fall.toLongArray(), sendPos.toLongArray(), sendPct.toByteArray());

        // 4. Drop what snapped.
        if (!fall.isEmpty()) collapse(level, placed, comp, fall);
    }

    private static void tryAdd(ServerLevel level, PlacedBlocks placed, BlockPos pos, LongSet comp, LongArrayFIFOQueue q) {
        long key = pos.asLong();
        if (!placed.isPlaced(key)) return;
        if (!level.isLoaded(pos)) return;
        BlockState s = level.getBlockState(pos);
        if (s.isAir()) { placed.remove(key); return; }
        if (!Materials.structural(level, pos, s) || com.ted.physics.content.Content.isRope(s)) return;
        if (comp.add(key)) q.enqueue(key);
    }

    /** 0-1 BFS: cost 0 to go up (stacked load), cost 1 sideways or hanging down. */
    private static Long2IntOpenHashMap distances(ServerLevel level, PlacedBlocks placed, LongSet comp, LongSet excluded, LongSet braces,
            List<Tethers.Tether> tethers, Long2IntOpenHashMap origin) {
        origin.defaultReturnValue(-1);
        Long2IntOpenHashMap dist = new Long2IntOpenHashMap();
        dist.defaultReturnValue(UNREACHED);
        int hangCost = Config.HANGING_COST.get();
        it.unimi.dsi.fastutil.longs.LongArrayList front = new LongArrayList();
        LongArrayList back = new LongArrayList();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // seeds
        LongArrayList zero = new LongArrayList();
        LongArrayList one = new LongArrayList();
        for (LongIterator it = comp.iterator(); it.hasNext(); ) {
            long p = it.nextLong();
            if (excluded.contains(p)) continue;
            BlockPos bp = BlockPos.of(p);
            if (isNaturalSupport(level, placed, m.setWithOffset(bp, Direction.DOWN))) {
                dist.put(p, 0);
                zero.add(p);
                continue;
            }
            for (Direction d : DIRS) {
                if (d == Direction.DOWN) continue;
                if (isNaturalSupport(level, placed, m.setWithOffset(bp, d))) {
                    dist.put(p, 1);
                    one.add(p);
                    break;
                }
            }
        }
        // A rope or chain whose other end is fixed outside this structure holds its end up like a column would.
        it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<it.unimi.dsi.fastutil.ints.IntArrayList> tetherAt = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        for (int i = 0; i < tethers.size(); i++) {
            Tethers.Tether t = tethers.get(i);
            boolean ina = comp.contains(t.a) && !excluded.contains(t.a), inb = comp.contains(t.b) && !excluded.contains(t.b);
            if (ina && inb) {
                tetherAt.computeIfAbsent(t.a, k -> new it.unimi.dsi.fastutil.ints.IntArrayList()).add(i);
                tetherAt.computeIfAbsent(t.b, k -> new it.unimi.dsi.fastutil.ints.IntArrayList()).add(i);
                continue;
            }
            long end = ina ? t.a : inb ? t.b : Long.MIN_VALUE;
            if (end == Long.MIN_VALUE || !Tethers.fixedEnd(level, t.other(end))) continue;
            if (dist.get(end) > 0) {
                dist.put(end, 0);
                origin.put(end, i);
                zero.add(end);
            }
        }
        // Dial-style BFS over integer levels.
        List<LongArrayList> buckets = new ArrayList<>();
        buckets.add(zero);
        buckets.add(one);
        for (int lvl = 0; lvl < buckets.size(); lvl++) {
            LongArrayList bucket = buckets.get(lvl);
            for (int i = 0; i < bucket.size(); i++) {
                long p = bucket.getLong(i);
                if (dist.get(p) != lvl) continue;
                BlockPos bp = BlockPos.of(p);
                for (Direction d : DIRS) {
                    long n = m.setWithOffset(bp, d).asLong();
                    if (!comp.contains(n) || excluded.contains(n)) continue;
                    int nd = d == Direction.UP ? lvl : (d == Direction.DOWN ? lvl + hangCost : lvl + 1);
                    if (nd < dist.get(n)) {
                        dist.put(n, nd);
                        origin.put(n, origin.get(p));
                        while (buckets.size() <= nd) buckets.add(new LongArrayList());
                        buckets.get(nd).add(n);
                    }
                }
                // A brace carries the block diagonally above-and-out from it at no extra strain.
                if (braces.contains(p)) {
                    for (int k = 0; k < 4; k++) {
                        int[] o = DIAG[k];
                        long n = m.set(bp.getX() + o[0], bp.getY() + o[1], bp.getZ() + o[2]).asLong();
                        if (!comp.contains(n) || excluded.contains(n)) continue;
                        if (lvl < dist.get(n)) {
                            dist.put(n, lvl);
                            origin.put(n, origin.get(p));
                            buckets.get(lvl).add(n);
                        }
                    }
                }
                // Both ends of a tether in this structure: the lower part hangs from the higher at no extra strain.
                var ts = tetherAt.get(p);
                if (ts != null) {
                    for (int ti = 0; ti < ts.size(); ti++) {
                        Tethers.Tether t = tethers.get(ts.getInt(ti));
                        long n = t.other(p);
                        if (lvl < dist.get(n)) {
                            dist.put(n, lvl);
                            origin.put(n, ts.getInt(ti));
                            buckets.get(lvl).add(n);
                        }
                    }
                }
            }
            if (lvl > 512) break;
        }
        return dist;
    }

    private static void collapse(ServerLevel level, PlacedBlocks placed, LongSet comp, LongOpenHashSet fall) {
        // Snap effects where the falling part meets what stays.
        int fx = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (LongIterator it = fall.iterator(); it.hasNext() && fx < 4; ) {
            long p = it.nextLong();
            BlockPos bp = BlockPos.of(p);
            for (Direction d : DIRS) {
                long n = m.setWithOffset(bp, d).asLong();
                if (comp.contains(n) && !fall.contains(n)) {
                    BlockState s = level.getBlockState(bp);
                    level.levelEvent(2001, bp, Block.getId(s));
                    fx++;
                    break;
                }
            }
        }
        // Split into connected pieces and turn each into one physics object.
        LongOpenHashSet left = new LongOpenHashSet(fall);
        while (!left.isEmpty()) {
            long start = left.iterator().nextLong();
            left.remove(start);
            List<BlockPos> group = new ArrayList<>();
            LongArrayFIFOQueue q = new LongArrayFIFOQueue();
            q.enqueue(start);
            while (!q.isEmpty()) {
                long p = q.dequeueLong();
                BlockPos bp = BlockPos.of(p);
                group.add(bp);
                for (Direction d : DIRS) {
                    long n = m.setWithOffset(bp, d).asLong();
                    if (left.remove(n)) q.enqueue(n);
                }
            }
            for (BlockPos bp : group) placed.remove(bp);
            assemble(level, group);
        }
    }

    private static void assemble(ServerLevel level, List<BlockPos> group) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        double cx = 0, cy = 0, cz = 0;
        for (BlockPos p : group) {
            minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX()); maxY = Math.max(maxY, p.getY()); maxZ = Math.max(maxZ, p.getZ());
            cx += p.getX(); cy += p.getY(); cz += p.getZ();
        }
        cx /= group.size(); cy /= group.size(); cz /= group.size();
        BlockPos anchor = group.get(0);
        double best = Double.MAX_VALUE;
        for (BlockPos p : group) {
            double d = p.distToCenterSqr(cx, cy, cz);
            if (d < best) { best = d; anchor = p; }
        }
        try {
            if (group.size() > 8192) throw new IllegalStateException("too large");
            SubLevelAssemblyHelper.assembleBlocks(level, anchor, group, new BoundingBox3i(minX, minY, minZ, maxX, maxY, maxZ));
        } catch (Throwable t) {
            TedPhysics.LOG.warn("Could not turn {} snapped blocks into a physics object ({}); breaking them instead", group.size(), t.toString());
            for (BlockPos p : group) level.destroyBlock(p, true);
        }
    }

    // ---- stress cache (server side, for syncing to players who come into range) ----

    private static void removeStress(LevelState st, long p) {
        long ck = ChunkPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4);
        Long2ByteOpenHashMap m = st.stressByChunk.get(ck);
        if (m != null) {
            m.remove(p);
            if (m.isEmpty()) st.stressByChunk.remove(ck);
        }
    }

    private static void putStress(LevelState st, long p, byte pct) {
        long ck = ChunkPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4);
        st.stressByChunk.computeIfAbsent(ck, k -> new Long2ByteOpenHashMap()).put(p, pct);
    }

    /** Stress percent for a block from the last evaluation, or -1 if not tracked. */
    public static int stressAt(ServerLevel level, BlockPos pos) {
        long p = pos.asLong();
        Long2ByteOpenHashMap m = state(level).stressByChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (m == null || !m.containsKey(p)) return -1;
        return m.get(p);
    }

    // ---- restore zones: blocks that a settled physics object turns back into stay "player built" ----
    record Zone(net.minecraft.world.phys.AABB box, long expires) {}
    private static final Map<ServerLevel, List<Zone>> ZONES = new WeakHashMap<>();

    public static void addRestoreZone(ServerLevel level, net.minecraft.world.phys.AABB box) {
        ZONES.computeIfAbsent(level, l -> new ArrayList<>()).add(new Zone(box, level.getGameTime() + 80));
    }

    public static boolean inRestoreZone(ServerLevel level, BlockPos pos) {
        List<Zone> zs = ZONES.get(level);
        if (zs == null || zs.isEmpty()) return false;
        long now = level.getGameTime();
        zs.removeIf(z -> z.expires < now);
        for (Zone z : zs) if (z.box.contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) return true;
        return false;
    }

    public static void forgetBlock(ServerLevel level, BlockPos pos) {
        removeStress(state(level), pos.asLong());
    }

    public static void sendChunk(ServerPlayer player, ServerLevel level, ChunkPos chunk) {
        Long2ByteOpenHashMap m = state(level).stressByChunk.get(chunk.toLong());
        if (m == null || m.isEmpty()) return;
        long[] pos = new long[m.size()];
        byte[] pct = new byte[m.size()];
        int i = 0;
        for (Long2ByteMap.Entry e : m.long2ByteEntrySet()) {
            pos[i] = e.getLongKey();
            pct[i++] = e.getByteValue();
        }
        PacketDistributor.sendToPlayer(player, new StressPayload(new long[0], pos, pct));
    }

    private static void broadcast(ServerLevel level, BlockPos center, long[] clear, long[] pos, byte[] pct) {
        final int chunkSize = 4000;
        int total = Math.max(pos.length, 1);
        for (int start = 0; start < total; start += chunkSize) {
            int end = Math.min(pos.length, start + chunkSize);
            long[] p = java.util.Arrays.copyOfRange(pos, Math.min(start, pos.length), end);
            byte[] c = java.util.Arrays.copyOfRange(pct, Math.min(start, pct.length), end);
            long[] cl = start == 0 ? clear : new long[0];
            if (p.length == 0 && cl.length == 0) continue;
            PacketDistributor.sendToPlayersNear(level, null, center.getX(), center.getY(), center.getZ(), 160,
                    new StressPayload(cl, p, c));
        }
    }

    @SuppressWarnings("unused")
    private static final IntArrayList UNUSED = null;
    @SuppressWarnings("unused")
    private static final Block AIR = Blocks.AIR;
}
