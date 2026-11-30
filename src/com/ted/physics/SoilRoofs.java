package com.ted.physics;

import com.ted.physics.net.StressPayload;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Dirt ceilings. When a player digs out the block under a dirt-type block, that block becomes a "roof" we watch.
 * Roofs within a few blocks of a prop (any wood, stone or other non-dirt block in the ceiling, or a post/beam
 * directly under the ceiling layer) are held. An open stretch of unpropped roof that is too big, or too far from
 * a wall, starts to dust, creak and drop clods, then caves in: the dirt around the weak spot drops into the tunnel,
 * stopping at props. Only ceilings exposed by player digging are watched, so caves and cave-in debris stay put.
 */
public final class SoilRoofs {
    private static final int UNREACHED = Integer.MAX_VALUE;
    private static final int[][] STEP = {{1,0},{-1,0},{0,1},{0,-1}};

    static final class State {
        final LongLinkedOpenHashSet dirty = new LongLinkedOpenHashSet();
        final ConcurrentLinkedQueue<Long> loadedChunks = new ConcurrentLinkedQueue<>();
        final Long2ObjectOpenHashMap<Long2ByteOpenHashMap> stressByChunk = new Long2ObjectOpenHashMap<>();
        /** Failing roof cell -> game time it caves in. */
        final Long2LongOpenHashMap due = new Long2LongOpenHashMap();
        final Long2LongOpenHashMap failStart = new Long2LongOpenHashMap();
        /** Delayed cave-in effects (rumble, dust rolling out along the tunnel). */
        final java.util.PriorityQueue<Later> later = new java.util.PriorityQueue<>((a, b) -> Long.compare(a.at, b.at));
    }

    record Later(long at, Runnable run) {}

    private static final Map<ServerLevel, State> STATES = new WeakHashMap<>();

    private SoilRoofs() {}

    static State state(ServerLevel level) { return STATES.computeIfAbsent(level, l -> new State()); }

    public static PlacedBlocks roofs(ServerLevel level) { return PlacedBlocks.named(level, "tedphysics_roofs"); }

    public static boolean enabled() { return Config.ROOF_ENABLED.get(); }

    // ---- what counts as soft ground ----

    private static final Map<Block, Boolean> SOIL = new IdentityHashMap<>();
    private static List<? extends String> soilList = null;
    private static List<TagKey<Block>> soilTags = List.of();
    private static java.util.Set<ResourceLocation> soilIds = java.util.Set.of();

    public static boolean soil(BlockState s) {
        List<? extends String> l = Config.ROOF_SOIL.get();
        if (l != soilList) {
            SOIL.clear();
            List<TagKey<Block>> tags = new ArrayList<>();
            java.util.Set<ResourceLocation> ids = new java.util.HashSet<>();
            for (String e : l) {
                String t = e.trim();
                if (t.startsWith("#")) {
                    ResourceLocation id = ResourceLocation.tryParse(t.substring(1));
                    if (id != null) tags.add(TagKey.create(Registries.BLOCK, id));
                } else {
                    ResourceLocation id = ResourceLocation.tryParse(t);
                    if (id != null) ids.add(id);
                }
            }
            soilTags = tags;
            soilIds = ids;
            soilList = l;
        }
        Boolean c = SOIL.get(s.getBlock());
        if (c != null) return c;
        boolean r = soilIds.contains(BuiltInRegistries.BLOCK.getKey(s.getBlock()));
        if (!r) for (TagKey<Block> t : soilTags) if (s.is(t)) { r = true; break; }
        // Sand and gravel already drop on their own the moment you dig under them.
        if (s.getBlock() instanceof FallingBlock) r = false;
        SOIL.put(s.getBlock(), r);
        return r;
    }

    /** Solid, non-dirt block that props a dirt ceiling: stone, wood, brick, anything a player built with. */
    private static boolean prop(ServerLevel level, BlockPos p) {
        if (!level.isLoaded(p)) return true;
        BlockState s = level.getBlockState(p);
        if (!Materials.structural(level, p, s)) return false;
        if (s.is(BlockTags.LEAVES) || s.canBeReplaced() || s.getBlock() instanceof FallingBlock) return false;
        return !soil(s);
    }

    /** A watched dirt block with nothing solid under it. */
    static boolean isRoof(ServerLevel level, BlockPos p) {
        if (!level.isLoaded(p)) return false;
        BlockState s = level.getBlockState(p);
        if (!soil(s)) return false;
        if (PlacedBlocks.get(level).isPlaced(p)) return false;
        BlockPos b = p.below();
        return !Materials.structural(level, b, level.getBlockState(b));
    }

    // ---- events ----

    /** A player broke the block at pos: the dirt above it may now be an open ceiling. */
    public static void onDug(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (!enabled()) return;
        if (player != null && player.isCreative() && !Config.ROOF_CREATIVE.get()) return;
        BlockPos up = pos.above();
        if (StressEngine.inSubLevelPlot(level, up)) return;
        BlockState s = level.getBlockState(up);
        if (!soil(s) || PlacedBlocks.get(level).isPlaced(up)) return;
        roofs(level).add(up);
        state(level).dirty.add(up.asLong());
    }

    /** Something changed at pos: re-check watched ceilings whose props it could affect. */
    public static void onChanged(ServerLevel level, BlockPos pos) {
        if (!enabled()) return;
        PlacedBlocks r = roofs(level);
        int reach = Config.ROOF_SUPPORT_REACH.get() + 1;
        int cx0 = (pos.getX() - reach) >> 4, cx1 = (pos.getX() + reach) >> 4;
        int cz0 = (pos.getZ() - reach) >> 4, cz1 = (pos.getZ() + reach) >> 4;
        boolean any = false;
        for (int cx = cx0; cx <= cx1 && !any; cx++)
            for (int cz = cz0; cz <= cz1 && !any; cz++)
                if (r.anyInChunk(ChunkPos.asLong(cx, cz))) any = true;
        if (!any) return;
        State st = state(level);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -reach; dx <= reach; dx++)
                for (int dz = -reach; dz <= reach; dz++) {
                    m.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    if (r.isPlaced(m)) { st.dirty.add(m.asLong()); return; } // one seed finds the whole stretch
                }
    }

    public static void chunkLoaded(ServerLevel level, ChunkPos chunk) {
        state(level).loadedChunks.add(chunk.toLong());
    }

    // ---- ticking ----

    public static void tick(ServerLevel level) {
        if (!enabled()) return;
        State st = state(level);
        PlacedBlocks r = roofs(level);
        if (!st.loadedChunks.isEmpty()) {
            Long ck;
            int n = 0;
            while (n++ < 64 && (ck = st.loadedChunks.poll()) != null) {
                long any = r.anyIn(new ChunkPos(ck));
                if (any != Long.MIN_VALUE) st.dirty.add(any);
            }
        }
        long now = level.getGameTime();
        while (!st.later.isEmpty() && st.later.peek().at <= now) {
            try { st.later.poll().run.run(); } catch (Throwable ignored) {}
        }
        // Ceilings that are giving way get looked at twice a second (effects, and to see if they've been propped).
        if (now % 10 == 0 && !st.due.isEmpty()) {
            int n = 0;
            for (LongIterator it = st.due.keySet().iterator(); it.hasNext() && n < 64; n++) st.dirty.add(it.nextLong());
        }
        if (st.dirty.isEmpty() || now % 2 != 1) return;
        LongOpenHashSet handled = new LongOpenHashSet();
        int budget = 4;
        while (budget > 0 && !st.dirty.isEmpty()) {
            long seed = st.dirty.removeFirstLong();
            if (handled.contains(seed)) continue;
            budget--;
            try {
                evaluate(level, st, r, BlockPos.of(seed), handled);
            } catch (Throwable t) {
                TedPhysics.LOG.error("Ceiling check failed near {}", BlockPos.of(seed), t);
            }
        }
    }

    private static void forget(State st, PlacedBlocks r, long p, LongArrayList clear) {
        r.remove(p);
        st.due.remove(p);
        st.failStart.remove(p);
        if (removeStress(st, p)) clear.add(p);
    }

    private static void evaluate(ServerLevel level, State st, PlacedBlocks r, BlockPos seed, LongOpenHashSet handled) {
        LongArrayList clear = new LongArrayList();
        handled.add(seed.asLong());
        if (!r.isPlaced(seed)) return;
        if (!isRoof(level, seed)) {
            forget(st, r, seed.asLong(), clear);
            send(level, seed, clear, new LongArrayList(), new it.unimi.dsi.fastutil.bytes.ByteArrayList());
            // its neighbours may still be roofs
            for (int[] s : STEP) for (int dy = -1; dy <= 1; dy++) {
                BlockPos n = seed.offset(s[0], dy, s[1]);
                if (r.isPlaced(n) && !handled.contains(n.asLong())) st.dirty.add(n.asLong());
            }
            return;
        }

        // 1. The connected stretch of watched ceiling (steps up or down one count as connected).
        int cap = 4096;
        LongOpenHashSet region = new LongOpenHashSet();
        LongArrayFIFOQueue q = new LongArrayFIFOQueue();
        region.add(seed.asLong());
        q.enqueue(seed.asLong());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        while (!q.isEmpty() && region.size() < cap) {
            BlockPos p = BlockPos.of(q.dequeueLong());
            for (int[] s : STEP) for (int dy = -1; dy <= 1; dy++) {
                m.set(p.getX() + s[0], p.getY() + dy, p.getZ() + s[1]);
                long k = m.asLong();
                if (region.contains(k) || !r.isPlaced(k)) continue;
                if (!isRoof(level, m)) { forget(st, r, k, clear); handled.add(k); continue; }
                region.add(k);
                q.enqueue(k);
            }
        }
        handled.addAll(region);

        // 2. Which cells are propped (a prop within reach on the ceiling layer, or a post/beam just under it).
        int reach = Config.ROOF_SUPPORT_REACH.get();
        Long2ByteOpenHashMap propCache = new Long2ByteOpenHashMap();
        LongOpenHashSet supported = new LongOpenHashSet();
        for (LongIterator it = region.iterator(); it.hasNext(); ) {
            long k = it.nextLong();
            BlockPos p = BlockPos.of(k);
            search:
            for (int dx = -reach; dx <= reach; dx++)
                for (int dz = -reach; dz <= reach; dz++) {
                    m.set(p.getX() + dx, p.getY(), p.getZ() + dz);
                    long mk = m.asLong();
                    byte c = propCache.getOrDefault(mk, (byte) -1);
                    if (c < 0) {
                        boolean pr = prop(level, m);
                        if (!pr && !region.contains(mk)) {
                            BlockState here = level.getBlockState(m);
                            if (Materials.structural(level, m, here)) pr = prop(level, m.below());
                        }
                        c = (byte) (pr ? 1 : 0);
                        propCache.put(mk, c);
                    }
                    if (c == 1) { supported.add(k); break search; }
                }
        }

        // 3. Distance from the nearest wall, along the ceiling layer.
        Long2IntOpenHashMap wall = new Long2IntOpenHashMap();
        wall.defaultReturnValue(UNREACHED);
        LongArrayFIFOQueue wq = new LongArrayFIFOQueue();
        for (LongIterator it = region.iterator(); it.hasNext(); ) {
            long k = it.nextLong();
            BlockPos p = BlockPos.of(k);
            for (int[] s : STEP) {
                m.set(p.getX() + s[0], p.getY(), p.getZ() + s[1]);
                if (region.contains(m.asLong())) continue;
                if (Materials.structural(level, m, level.getBlockState(m))) { wall.put(k, 1); wq.enqueue(k); break; }
            }
        }
        while (!wq.isEmpty()) {
            long k = wq.dequeueLong();
            int d = wall.get(k);
            BlockPos p = BlockPos.of(k);
            for (int[] s : STEP) {
                long n = m.set(p.getX() + s[0], p.getY(), p.getZ() + s[1]).asLong();
                if (region.contains(n) && wall.get(n) > d + 1) { wall.put(n, d + 1); wq.enqueue(n); }
            }
        }

        // 4. Open (unpropped) stretches, judged on size and width.
        int maxOpen = Config.ROOF_MAX_OPEN.get();
        int maxReach = Math.max(1, (Config.ROOF_MAX_WIDTH.get() + 1) / 2);
        long now = level.getGameTime();
        LongArrayList sendPos = new LongArrayList();
        it.unimi.dsi.fastutil.bytes.ByteArrayList sendPct = new it.unimi.dsi.fastutil.bytes.ByteArrayList();
        for (LongIterator it = supported.iterator(); it.hasNext(); ) {
            long k = it.nextLong();
            st.due.remove(k);
            st.failStart.remove(k);
            putStress(st, k, (byte) 8);
            sendPos.add(k);
            sendPct.add((byte) 8);
        }
        LongOpenHashSet left = new LongOpenHashSet(region);
        left.removeAll(supported);
        List<LongArrayList> collapses = new ArrayList<>();
        while (!left.isEmpty()) {
            long start = left.iterator().nextLong();
            left.remove(start);
            LongArrayList comp = new LongArrayList();
            LongArrayFIFOQueue cq = new LongArrayFIFOQueue();
            cq.enqueue(start);
            while (!cq.isEmpty()) {
                long k = cq.dequeueLong();
                comp.add(k);
                BlockPos p = BlockPos.of(k);
                for (int[] s : STEP) for (int dy = -1; dy <= 1; dy++) {
                    long n = m.set(p.getX() + s[0], p.getY() + dy, p.getZ() + s[1]).asLong();
                    if (left.remove(n)) cq.enqueue(n);
                }
            }
            int area = comp.size();
            int worstWall = 0;
            for (int i = 0; i < area; i++) worstWall = Math.max(worstWall, wall.get(comp.getLong(i)));
            boolean fails = area > maxOpen || worstWall > maxReach || (area >= cap);
            byte pct;
            if (fails) pct = 100;
            else {
                float a = area / (float) maxOpen;
                float w = worstWall / (float) (maxReach + 1);
                pct = (byte) Math.max(15, Math.min(90, Math.round(90 * Math.max(a, w))));
            }
            for (int i = 0; i < area; i++) {
                long k = comp.getLong(i);
                putStress(st, k, pct);
                sendPos.add(k);
                sendPct.add(pct);
            }
            if (!fails) {
                for (int i = 0; i < area; i++) { st.due.remove(comp.getLong(i)); st.failStart.remove(comp.getLong(i)); }
                continue;
            }
            // Giving way: shares one countdown per stretch.
            long due = Long.MAX_VALUE, since = Long.MAX_VALUE;
            for (int i = 0; i < area; i++) {
                long k = comp.getLong(i);
                if (st.due.containsKey(k)) { due = Math.min(due, st.due.get(k)); since = Math.min(since, st.failStart.get(k)); }
            }
            if (due == Long.MAX_VALUE) {
                double sec = Config.ROOF_WARNING_SECONDS.get() * (0.75 + level.random.nextDouble() * 0.5);
                due = now + Math.max(20, Math.round(sec * 20));
                since = now;
                warnPlayers(level, BlockPos.of(comp.getLong(0)));
            }
            for (int i = 0; i < area; i++) { st.due.put(comp.getLong(i), due); st.failStart.put(comp.getLong(i), since); }
            if (now >= due) collapses.add(comp);
            else giveWay(level, comp, (now - since) / (double) Math.max(1, due - since));
        }
        send(level, seed, clear, sendPos, sendPct);

        for (LongArrayList comp : collapses) caveIn(level, st, r, comp, supported, wall);
    }

    private static void warnPlayers(ServerLevel level, BlockPos at) {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5) >= 24 * 24) continue;
            Hints.once(p, "soft_roof");
            try {
                var adv = level.getServer().getAdvancements()
                        .get(ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "guide/shoring"));
                if (adv != null) p.getAdvancements().award(adv, "done");
            } catch (Throwable ignored) {
            }
        }
    }

    /** Dust sifting down, creaks, and the odd clod dropping as the countdown runs. */
    private static void giveWay(ServerLevel level, LongArrayList comp, double progress) {
        var rand = level.random;
        int puffs = 2 + (int) (progress * 6);
        for (int i = 0; i < puffs; i++) {
            BlockPos p = BlockPos.of(comp.getLong(rand.nextInt(comp.size())));
            BlockState s = level.getBlockState(p);
            level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, s),
                    p.getX() + 0.5, p.getY() - 0.02, p.getZ() + 0.5, 3, 0.35, 0.0, 0.35, 0.0);
        }
        if (rand.nextFloat() < 0.35f + progress * 0.4f) {
            BlockPos p = BlockPos.of(comp.getLong(rand.nextInt(comp.size())));
            BlockState s = level.getBlockState(p);
            level.playSound(null, p, s.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.8f, 0.5f + rand.nextFloat() * 0.2f);
            if (rand.nextFloat() < 0.3f)
                level.playSound(null, p, SoundEvents.GRAVEL_STEP, SoundSource.BLOCKS, 0.6f, 0.4f);
        }
        // Clods crumbling off past the halfway point (just the look and sound; the ceiling stays whole until it goes).
        if (progress > 0.5 && rand.nextFloat() < 0.25f) {
            BlockPos p = BlockPos.of(comp.getLong(rand.nextInt(comp.size())));
            BlockState s = level.getBlockState(p);
            level.levelEvent(2001, p, Block.getId(s));
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s),
                    p.getX() + 0.5, p.getY() - 0.1, p.getZ() + 0.5, 12, 0.3, 0.05, 0.3, 0.05);
        }
    }

    /**
     * A deep, rolling rumble for a couple of seconds (layered low sounds from across the collapse), and a cloud of
     * dust that rolls out along the open tunnel from the cave-in.
     */
    private static void rumble(ServerLevel level, State st, BlockPos c, LongArrayList cells) {
        long now = level.getGameTime();
        var rand = level.random;
        level.playSound(null, c, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0f, 0.5f);
        level.playSound(null, c, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 1.0f, 0.5f);
        for (int i = 0; i < 14; i++) {
            BlockPos p = BlockPos.of(cells.getLong(rand.nextInt(cells.size())));
            int t = 2 + i * 3 + rand.nextInt(3);
            var sound = switch (i % 4) {
                case 0 -> SoundEvents.ROOTED_DIRT_BREAK;
                case 1 -> SoundEvents.GRAVEL_BREAK;
                case 2 -> SoundEvents.DEEPSLATE_BREAK;
                default -> SoundEvents.MUD_BREAK;
            };
            float vol = 1.0f - i * 0.04f;
            st.later.add(new Later(now + t, () -> level.playSound(null, p, sound, SoundSource.BLOCKS, vol, 0.5f)));
        }
        st.later.add(new Later(now + 18, () -> level.playSound(null, c, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.45f, 0.5f)));
        // Dust: flood out through the open tunnel from the cave-in, puffing in a wave.
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue q = new LongArrayFIFOQueue();
        it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap dist = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
        for (int i = 0; i < cells.size(); i++) {
            BlockPos p = BlockPos.of(cells.getLong(i));
            for (int dy = -2; dy <= 0; dy++) {
                long k = p.offset(0, dy, 0).asLong();
                if (seen.add(k)) { q.enqueue(k); dist.put(k, 0); }
            }
        }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int puffs = 0;
        while (!q.isEmpty() && puffs < 400) {
            long k = q.dequeueLong();
            int d = dist.get(k);
            BlockPos p = BlockPos.of(k);
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
                puffs++;
                double x = p.getX() + 0.5, y = p.getY() + 0.5, z = p.getZ() + 0.5;
                BlockState dirtState = Blocks.DIRT.defaultBlockState();
                st.later.add(new Later(now + 1 + d, () -> {
                    level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.45f, 0.36f, 0.25f), 3.0f),
                            x, y, z, 6, 0.4, 0.4, 0.4, 0.02);
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, dirtState), x, y, z, 4, 0.4, 0.4, 0.4, 0.1);
                    level.sendParticles(ParticleTypes.POOF, x, y, z, 1, 0.3, 0.3, 0.3, 0.02);
                }));
            }
            if (d >= 14) continue;
            for (Direction dir : Direction.values()) {
                m.setWithOffset(p, dir);
                long n = m.asLong();
                if (seen.contains(n)) continue;
                if (!level.isLoaded(m) || !level.getBlockState(m).getCollisionShape(level, m).isEmpty()) continue;
                seen.add(n);
                dist.put(n, d + 1);
                q.enqueue(n);
            }
        }
    }

    private static boolean drop(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (!soil(s)) return false;
        FallingBlockEntity e = FallingBlockEntity.fall(level, p, loose(s));
        e.setHurtsEntities(1.5f, 8);
        return true;
    }

    /** What a dirt block turns into when it falls. */
    private static BlockState loose(BlockState s) {
        if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM) || s.is(Blocks.DIRT_PATH)
                || s.is(Blocks.FARMLAND) || s.is(Blocks.ROOTED_DIRT)) return Blocks.DIRT.defaultBlockState();
        if (s.is(Blocks.MOSS_BLOCK)) return Blocks.DIRT.defaultBlockState();
        return s.getBlock().defaultBlockState();
    }

    /** The ceiling gives way around its weakest point, out to a few blocks, stopping at props. */
    private static void caveIn(ServerLevel level, State st, PlacedBlocks r, LongArrayList comp,
                               LongOpenHashSet supported, Long2IntOpenHashMap wall) {
        LongOpenHashSet in = new LongOpenHashSet(comp);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // Weakest point: farthest from props, then from walls.
        Long2IntOpenHashMap fromProp = new Long2IntOpenHashMap();
        fromProp.defaultReturnValue(UNREACHED);
        LongArrayFIFOQueue q = new LongArrayFIFOQueue();
        for (int i = 0; i < comp.size(); i++) {
            long k = comp.getLong(i);
            BlockPos p = BlockPos.of(k);
            for (int[] s : STEP) for (int dy = -1; dy <= 1; dy++) {
                if (supported.contains(m.set(p.getX() + s[0], p.getY() + dy, p.getZ() + s[1]).asLong())) {
                    fromProp.put(k, 1); q.enqueue(k);
                }
            }
        }
        while (!q.isEmpty()) {
            long k = q.dequeueLong();
            int d = fromProp.get(k);
            BlockPos p = BlockPos.of(k);
            for (int[] s : STEP) for (int dy = -1; dy <= 1; dy++) {
                long n = m.set(p.getX() + s[0], p.getY() + dy, p.getZ() + s[1]).asLong();
                if (in.contains(n) && fromProp.get(n) > d + 1) { fromProp.put(n, d + 1); q.enqueue(n); }
            }
        }
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < comp.size(); i++) {
            BlockPos p = BlockPos.of(comp.getLong(i));
            cx += p.getX(); cy += p.getY(); cz += p.getZ();
        }
        cx /= comp.size(); cy /= comp.size(); cz /= comp.size();
        long center = comp.getLong(0);
        double best = -1e18;
        for (int i = 0; i < comp.size(); i++) {
            long k = comp.getLong(i);
            int fp = fromProp.get(k);
            double score = (fp == UNREACHED ? 1000 : fp) * 100.0 + Math.min(wall.get(k), 50) * 10.0
                    - BlockPos.of(k).distToCenterSqr(cx + 0.5, cy + 0.5, cz + 0.5) * 0.01;
            if (score > best) { best = score; center = k; }
        }

        int rMin = Config.ROOF_COLLAPSE_MIN.get(), rMax = Math.max(rMin, Config.ROOF_COLLAPSE_MAX.get());
        int radius = rMin + level.random.nextInt(rMax - rMin + 1);
        Long2IntOpenHashMap dist = new Long2IntOpenHashMap();
        dist.defaultReturnValue(UNREACHED);
        dist.put(center, 0);
        q.enqueue(center);
        LongArrayList order = new LongArrayList();
        while (!q.isEmpty()) {
            long k = q.dequeueLong();
            order.add(k);
            int d = dist.get(k);
            if (d >= radius) continue;
            BlockPos p = BlockPos.of(k);
            for (int[] s : STEP) for (int dy = -1; dy <= 1; dy++) {
                long n = m.set(p.getX() + s[0], p.getY() + dy, p.getZ() + s[1]).asLong();
                if (in.contains(n) && dist.get(n) == UNREACHED) { dist.put(n, d + 1); q.enqueue(n); }
            }
        }

        BlockPos c = BlockPos.of(center);
        rumble(level, st, c, order);
        LongArrayList clear = new LongArrayList();
        int dropped = 0, fx = 0;
        for (int i = 0; i < order.size() && dropped < 400; i++) {
            long k = order.getLong(i);
            int d = dist.get(k);
            int h = d * 3 <= radius ? 3 : (d * 3 <= radius * 2 ? 2 : 1);
            BlockPos p = BlockPos.of(k);
            forget(st, r, k, clear);
            for (int j = 0; j < h; j++) {
                BlockPos b = p.above(j);
                if (PlacedBlocks.get(level).isPlaced(b)) break;
                BlockState s = level.getBlockState(b);
                if (!soil(s)) break;
                if (fx++ < 8) level.levelEvent(2001, b, Block.getId(s));
                drop(level, b);
                dropped++;
            }
        }
        send(level, c, clear, new LongArrayList(), new it.unimi.dsi.fastutil.bytes.ByteArrayList());
        TestTools.log("cavein at " + c.toShortString() + " radius " + radius + " cells " + order.size() + " dropped " + dropped);
        // What's left of the stretch gets looked at again once the dust settles.
        for (int i = 0; i < comp.size(); i++) {
            long k = comp.getLong(i);
            if (r.isPlaced(k)) { st.dirty.add(k); st.due.remove(k); st.failStart.remove(k); }
        }
    }

    // ---- stress picture for clients (shared with the span heatmap) ----

    private static boolean removeStress(State st, long p) {
        long ck = ChunkPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4);
        Long2ByteOpenHashMap mm = st.stressByChunk.get(ck);
        if (mm == null || !mm.containsKey(p)) return false;
        mm.remove(p);
        if (mm.isEmpty()) st.stressByChunk.remove(ck);
        return true;
    }

    private static void putStress(State st, long p, byte pct) {
        long ck = ChunkPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4);
        st.stressByChunk.computeIfAbsent(ck, k -> new Long2ByteOpenHashMap()).put(p, pct);
    }

    public static int stressAt(ServerLevel level, BlockPos pos) {
        Long2ByteOpenHashMap mm = state(level).stressByChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (mm == null || !mm.containsKey(pos.asLong())) return -1;
        return mm.get(pos.asLong());
    }

    /** Seconds until a failing ceiling at pos caves in, or -1. */
    public static double secondsLeft(ServerLevel level, BlockPos pos) {
        State st = state(level);
        if (!st.due.containsKey(pos.asLong())) return -1;
        return Math.max(0, (st.due.get(pos.asLong()) - level.getGameTime()) / 20.0);
    }

    public static void sendChunk(ServerPlayer player, ServerLevel level, ChunkPos chunk) {
        Long2ByteOpenHashMap mm = state(level).stressByChunk.get(chunk.toLong());
        if (mm == null || mm.isEmpty()) return;
        long[] pos = new long[mm.size()];
        byte[] pct = new byte[mm.size()];
        int i = 0;
        for (Long2ByteMap.Entry e : mm.long2ByteEntrySet()) {
            pos[i] = e.getLongKey();
            pct[i++] = e.getByteValue();
        }
        PacketDistributor.sendToPlayer(player, new StressPayload(new long[0], pos, pct));
    }

    private static void send(ServerLevel level, BlockPos center, LongArrayList clear, LongArrayList pos,
                             it.unimi.dsi.fastutil.bytes.ByteArrayList pct) {
        if (clear.isEmpty() && pos.isEmpty()) return;
        final int chunkSize = 4000;
        long[] pa = pos.toLongArray();
        byte[] ca = pct.toByteArray();
        int total = Math.max(pa.length, 1);
        for (int start = 0; start < total; start += chunkSize) {
            int end = Math.min(pa.length, start + chunkSize);
            long[] p = java.util.Arrays.copyOfRange(pa, Math.min(start, pa.length), end);
            byte[] c = java.util.Arrays.copyOfRange(ca, Math.min(start, ca.length), end);
            long[] cl = start == 0 ? clear.toLongArray() : new long[0];
            if (p.length == 0 && cl.length == 0) continue;
            PacketDistributor.sendToPlayersNear(level, null, center.getX(), center.getY(), center.getZ(), 160,
                    new StressPayload(cl, p, c));
        }
    }

    @SuppressWarnings("unused")
    private static final Direction UNUSED = Direction.UP;
}
