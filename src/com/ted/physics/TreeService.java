package com.ted.physics;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Makes felled trees tip away from the player, then breaks them into items once they settle. */
public final class TreeService {
    private TreeService() {}

    record Fell(ServerLevel level, Vec3 center, Vector3d dir, long tick, List<ItemStack> drops, boolean tree, BlockPos cut, LongOpenHashSet logs, BlockState leaf) {}
    private static final Set<Fell> SELF_ASSEMBLED = Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    static final class Tracked {
        final ServerSubLevel sub;
        final List<ItemStack> drops;
        final Vector3d dir;
        final long startTick;
        final boolean tree;
        int stillTicks;
        int kicks;
        TreeFall fall;
        Fell fell;      // how it was cut (to re-attach if the real trunk turns up a tick later)
        int logs;       // how many logs the tracked object has
        Tracked(ServerSubLevel sub, List<ItemStack> drops, Vector3d dir, long startTick, boolean tree) {
            this.sub = sub; this.drops = drops; this.dir = dir; this.startTick = startTick; this.tree = tree;
        }
    }

    private static final List<Fell> PENDING = new ArrayList<>();
    private static final List<Tracked> TRACKED = new ArrayList<>();
    private static final List<ServerSubLevel> NEW_SUBS = new ArrayList<>();
    private static final Set<ServerSubLevel> OWN_REMOVALS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<SubLevelContainer> OBSERVED = Collections.newSetFromMap(new WeakHashMap<>());

    /** Called when a player breaks a natural log: remember the tree so we can catch it when it starts to fall. */
    public static void onLogBroken(ServerLevel level, ServerPlayer player, BlockPos pos, PlacedBlocks placed) {
        onLogBroken(level, player, pos, placed, null);
    }

    public static void onLogBroken(ServerLevel level, ServerPlayer player, BlockPos pos, PlacedBlocks placed, Vector3d forcedDir) {
        if (Config.FELLING_MODE.get() == Config.FellingMode.VANILLA && !Config.TREE_BREAKUP.get()) return;
        ensureObserver(level);
        // A thick (2x2) trunk is still standing on its other base logs: nothing falls until the last one is cut.
        if (Config.FELLING_MODE.get() != Config.FellingMode.VANILLA) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos side = pos.offset(dx, 0, dz);
                if (isLog(level, placed, side) && isLog(level, placed, side.above())) {
                    if (TestTools.active()) TestTools.log("thick trunk: " + pos.toShortString() + " cut, still standing on " + side.toShortString());
                    return;
                }
            }
        }
        // Snapshot the tree above the cut: logs (with diagonal branches) and nearby leaves.
        LongOpenHashSet logs = new LongOpenHashSet();
        LongArrayFIFOQueue q = new LongArrayFIFOQueue();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos p = pos.offset(dx, 1, dz);
            if (isLog(level, placed, p) && logs.add(p.asLong())) q.enqueue(p.asLong());
        }
        while (!q.isEmpty() && logs.size() < 1024) {
            BlockPos p = BlockPos.of(q.dequeueLong());
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                m.set(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
                if (m.getY() <= pos.getY()) continue;
                long k = m.asLong();
                if (!logs.contains(k) && isLog(level, placed, m)) { logs.add(k); q.enqueue(k); }
            }
        }
        if (logs.isEmpty()) return;
        // Leaves: flood outward from the logs through connected leaves only (cheap, bounded).
        LongOpenHashSet leaves = new LongOpenHashSet();
        LongArrayFIFOQueue lq = new LongArrayFIFOQueue();
        double cx = 0, cy = 0, cz = 0;
        for (long l : logs) {
            BlockPos lp = BlockPos.of(l);
            cx += lp.getX(); cy += lp.getY(); cz += lp.getZ();
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                m.setWithOffset(lp, d);
                if (level.getBlockState(m).is(BlockTags.LEAVES) && leaves.add(m.asLong())) lq.enqueue(m.asLong());
            }
        }
        while (!lq.isEmpty() && leaves.size() < 1500) {
            BlockPos lp = BlockPos.of(lq.dequeueLong());
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                m.setWithOffset(lp, d);
                long k = m.asLong();
                if (!leaves.contains(k) && level.getBlockState(m).is(BlockTags.LEAVES)) { leaves.add(k); lq.enqueue(k); }
            }
        }
        cx /= logs.size(); cy /= logs.size(); cz /= logs.size();
        List<ItemStack> drops = new ArrayList<>();
        for (long l : logs) addDrops(level, BlockPos.of(l), drops);
        List<ItemStack> leafDrops = new ArrayList<>();
        for (long l : leaves) addDrops(level, BlockPos.of(l), leafDrops);
        if (Config.TREE_BREAKUP.get()) drops.addAll(leafDrops);

        Vector3d dir;
        if (forcedDir != null) {
            dir = new Vector3d(forcedDir);
        } else {
            Vec3 look = player.getLookAngle();
            dir = new Vector3d(look.x, 0, look.z);
            if (dir.lengthSquared() < 1e-6) dir.set(1, 0, 0);
        }
        dir.normalize();
        BlockState leaf = Config.FELLING_MODE.get() != Config.FellingMode.VANILLA ? shatterCanopy(level, logs, leaves) : null;
        if (!Config.TREE_BREAKUP.get() && leaf != null) {
            // The trunk stays a log you can drag around; the canopy's saplings and sticks drop now, as it shatters.
            for (ItemStack st : leafDrops) {
                net.minecraft.world.entity.item.ItemEntity e = new net.minecraft.world.entity.item.ItemEntity(level,
                        cx + 0.5 + (level.random.nextDouble() - 0.5) * 4, cy + 1, cz + 0.5 + (level.random.nextDouble() - 0.5) * 4, st.copy());
                e.setDefaultPickUpDelay();
                level.addFreshEntity(e);
            }
        }
        PENDING.add(new Fell(level, new Vec3(cx + 0.5, cy + 0.5, cz + 0.5), dir, level.getGameTime(), drops, true, pos.immutable(), logs, leaf));
    }

    /**
     * The final chop shakes the canopy apart: the tree's leaves (within 5 blocks of its logs) break off right away,
     * so only the trunk falls. Leaves on a moving physics body are what got trees launched like cannons, and they
     * made big trees too large to fall at all. Their drops are already counted in the tree's drops.
     */
    private static BlockState shatterCanopy(ServerLevel level, LongOpenHashSet logs, LongOpenHashSet leaves) {
        long[] logArr = logs.toLongArray();
        int n = 0;
        BlockState sample = null;
        for (long l : leaves) {
            int lx = BlockPos.getX(l), ly = BlockPos.getY(l), lz = BlockPos.getZ(l);
            boolean near = false;
            for (long g : logArr) {
                if (Math.abs(BlockPos.getX(g) - lx) <= 5 && Math.abs(BlockPos.getY(g) - ly) <= 5 && Math.abs(BlockPos.getZ(g) - lz) <= 5) { near = true; break; }
            }
            if (!near) continue;
            BlockPos p = BlockPos.of(l);
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LEAVES)) continue;
            if (sample == null) sample = s;
            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            if (n++ % 3 == 0) level.levelEvent(2001, p, Block.getId(s));
        }
        return sample;
    }

    /** If nothing turned the cut trunk into a physics object (too big, or the other mod skipped it), do it here. */
    private static void assembleIfStuck(ServerLevel level, Fell f) {
        if (f.logs == null || SELF_ASSEMBLED.contains(f)) return;
        SELF_ASSEMBLED.add(f);
        List<BlockPos> still = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long l : f.logs) {
            BlockPos p = BlockPos.of(l);
            if (!level.getBlockState(p).is(BlockTags.LOGS)) continue;
            still.add(p);
            minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX()); maxY = Math.max(maxY, p.getY()); maxZ = Math.max(maxZ, p.getZ());
        }
        if (still.size() < Math.max(2, f.logs.size() / 2)) return; // already taken by the other mod
        if (TestTools.active()) TestTools.log("tree self-assembly: " + still.size() + " logs");
        try {
            dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level, still.get(0), still,
                    new dev.ryanhcode.sable.companion.math.BoundingBox3i(minX, minY, minZ, maxX, maxY, maxZ));
        } catch (Throwable t) {
            TedPhysics.LOG.warn("Could not turn a cut tree into a physics object: {}", t.toString());
        }
    }

    /** A player broke some other block: if a tall, thin piece breaks loose above it, tip it over too. */
    public static void onBlockBroken(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (Config.FELLING_MODE.get() == Config.FellingMode.VANILLA) return;
        ensureObserver(level);
        Vec3 look = player.getLookAngle();
        Vector3d dir = new Vector3d(look.x, 0, look.z);
        if (dir.lengthSquared() < 1e-6) dir.set(1, 0, 0);
        dir.normalize();
        PENDING.add(new Fell(level, new Vec3(pos.getX() + 0.5, pos.getY() + 2.5, pos.getZ() + 0.5), dir,
                level.getGameTime(), new ArrayList<>(), false, null, null, null));
    }

    private static boolean isLog(ServerLevel level, PlacedBlocks placed, BlockPos p) {
        return level.getBlockState(p).is(BlockTags.LOGS) && !placed.isPlaced(p);
    }

    private static void addDrops(ServerLevel level, BlockPos p, List<ItemStack> out) {
        BlockState s = level.getBlockState(p);
        if (s.isAir()) return;
        for (ItemStack st : Block.getDrops(s, level, p, null)) {
            if (st.isEmpty()) continue;
            boolean merged = false;
            for (ItemStack e : out) {
                if (ItemStack.isSameItemSameComponents(e, st) && e.getCount() < e.getMaxStackSize()) {
                    int move = Math.min(st.getCount(), e.getMaxStackSize() - e.getCount());
                    e.grow(move);
                    st.shrink(move);
                    if (st.isEmpty()) { merged = true; break; }
                }
            }
            if (!merged && !st.isEmpty()) out.add(st.copy());
        }
    }

    static void ownRemoval(ServerSubLevel s) { OWN_REMOVALS.add(s); }

    static void ensureObserver(ServerLevel level) {
        SubLevelContainer c;
        try {
            c = SubLevelContainer.getContainer(level);
        } catch (Throwable t) {
            return;
        }
        if (c == null || OBSERVED.contains(c)) return;
        OBSERVED.add(c);
        c.addObserver(new SubLevelObserver() {
            @Override
            public void onSubLevelAdded(SubLevel subLevel) {
                if (subLevel instanceof ServerSubLevel s) {
                    NEW_SUBS.add(s);
                    ImpactDamage.born(s);
                }
            }

            @Override
            public void onSubLevelRemoved(SubLevel subLevel, SubLevelRemovalReason reason) {
                if (reason != SubLevelRemovalReason.REMOVED || !(subLevel instanceof ServerSubLevel s)) return;
                if (OWN_REMOVALS.remove(s)) return;
                if (!(s.getLevel() instanceof ServerLevel sl)) return;
                try {
                    var bb = s.boundingBox();
                    StressEngine.addRestoreZone(sl, new net.minecraft.world.phys.AABB(
                            bb.minX(), bb.minY(), bb.minZ(), bb.maxX(), bb.maxY(), bb.maxZ()).inflate(2));
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public static void tick(ServerLevel level) {
        limitTrunks(level);
        for (Fell f : new ArrayList<>(PENDING)) {
            if (f.level == level && f.tree && level.getGameTime() - f.tick >= 3) assembleIfStuck(level, f);
        }
        long now = level.getGameTime();
        // Match newly created physics objects to recently cut trees.
        if (!NEW_SUBS.isEmpty()) {
            // (trees nobody else turned into physics objects are assembled first, so they're controlled this same tick)
            Map<Fell, List<ServerSubLevel>> byFell = new java.util.IdentityHashMap<>();
            for (Iterator<ServerSubLevel> it = NEW_SUBS.iterator(); it.hasNext(); ) {
                ServerSubLevel s = it.next();
                if (s.getLevel() != level) continue;
                it.remove();
                if (LiftService.owns(s)) continue;
                if (LiftService.reclaimIfCarriage(level, s)) continue;
                Vector3dc pos = s.logicalPose().position();
                Fell best = null;
                double bestD = 18 * 18;
                for (Fell f : PENDING) {
                    if (f.level != level) continue;
                    double d = f.center.distanceToSqr(pos.x(), pos.y(), pos.z());
                    if (d < bestD) { bestD = d; best = f; }
                }
                if (best == null) {
                    // A piece that turned up next to a tree that was just matched. If it's smaller than that tree,
                    // it's a branch that came loose: it snaps off. If it's bigger, IT is the real trunk (the first
                    // piece was a scrap, like leftover leaves): the tree switches over to it.
                    for (Tracked t : new ArrayList<>(TRACKED)) {
                        if (!t.tree || now - t.startTick > 8 || t.sub == s
                                || t.sub.logicalPose().position().distance(pos) >= 14) continue;
                        int n = logCount(s);
                        if (n <= t.logs) { snapBranch(level, s); break; }
                        if (t.fell != null) {
                            if (t.fall == null || t.fall.ticks == 0) {
                                TRACKED.remove(t);
                                if (t.logs == 0) snapBranch(level, t.sub);
                                startTracking(level, t.fell, s, n, now);
                                if (TestTools.active()) TestTools.log("tree switched to the bigger piece (" + n + " logs)");
                            }
                        }
                        break;
                    }
                    continue;
                }
                byFell.computeIfAbsent(best, k -> new ArrayList<>()).add(s);
            }
            for (Map.Entry<Fell, List<ServerSubLevel>> e : byFell.entrySet()) {
                Fell best = e.getKey();
                List<ServerSubLevel> pieces = e.getValue();
                // The tree is the piece with the most logs (by size only if none has logs, for non-tree collapses).
                ServerSubLevel s = pieces.get(0);
                int sLogs = logCount(s);
                for (ServerSubLevel p : pieces) {
                    int n = logCount(p);
                    if (n > sLogs || (n == sLogs && blockVolume(p) > blockVolume(s))) { s = p; sLogs = n; }
                }
                if (!best.tree && !tallAndThin(s)) continue; // only columns and posts tip; slabs just drop
                if (best.tree && sLogs == 0) continue;       // only scraps so far (leaves): wait for the trunk
                PENDING.remove(best);
                SELF_ASSEMBLED.remove(best);
                if (best.tree) for (ServerSubLevel p : pieces) if (p != s) snapBranch(level, p);
                startTracking(level, best, s, sLogs, now);
            }
        }
        PENDING.removeIf(f -> {
            boolean old = now - f.tick > 300;
            if (old) SELF_ASSEMBLED.remove(f);
            return old;
        });

        for (Iterator<Tracked> it = TRACKED.iterator(); it.hasNext(); ) {
            Tracked t = it.next();
            if (t.sub.getLevel() != level) continue;
            if (t.sub.isRemoved()) { it.remove(); continue; }
            long age = now - t.startTick;
            // Trees swing over on their hinge, fully controlled, until they land.
            if (t.fall != null && !t.fall.done) {
                t.fall.tick(level);
                continue;
            }
            // Other tall pieces (posts from collapses): a few gentle pushes in the first second.
            if (t.fall == null && Config.FELLING_MODE.get() != Config.FellingMode.VANILLA && t.kicks < 3 && age >= 3 && age <= 80 && age % 3 == 0) {
                if (kick(t)) t.kicks++;
            }
            if (!t.tree || !Config.TREE_BREAKUP.get()) {
                if (age > 100) it.remove();
                continue;
            }
            if (age % 10 == 0 && age > 40) {
                double lin = t.sub.latestLinearVelocity.length();
                double ang = t.sub.latestAngularVelocity.length();
                boolean hooked = HookService.isHooked(t.sub);
                t.stillTicks = (!hooked && lin < 0.3 && ang < 0.3) ? t.stillTicks + 10 : 0;
                if (hooked) continue;
                boolean settled = t.stillTicks >= Config.TREE_SETTLE_SECONDS.get() * 20;
                if (settled || age > Config.TREE_MAX_SECONDS.get() * 20L) {
                    breakUp(level, t);
                    it.remove();
                }
            }
        }
    }

    /** Rotate the top over in the direction the player faced. Pure rotation: pushing the base
     *  sideways made trees topple back toward the player. Returns true if the push was applied. */
    private static boolean kick(Tracked t) {
        try {
            RigidBodyHandle h = RigidBodyHandle.of(t.sub);
            if (h == null || !h.isValid()) return false;
            double s = Config.TREE_TIP_STRENGTH.get();
            Vector3d up = new Vector3d(0, 1, 0);
            Vector3d axis = up.cross(t.dir, new Vector3d()); // top swings along dir (away from the player)
            Wake.addVelocity(h, new Vector3d(), axis.mul(0.18 * s));
            return true;
        } catch (Throwable e) {
            TedPhysics.LOG.debug("Tree kick failed", e);
            return false;
        }
    }

    /**
     * A falling tree's canopy shouldn't hang up on its neighbors: leaves it pushes into (natural ones) break,
     * and its own leaves snap off when they hit something solid. Logs still collide for real.
     */
    private static void brittle(ServerLevel level, Tracked t) {
        try {
            var plot = t.sub.getPlot();
            if (plot == null) return;
            var bb = plot.getBoundingBox();
            long volume = (long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1);
            if (volume > 12000) return;
            dev.ryanhcode.sable.companion.math.Pose3dc pose = t.sub.logicalPose();
            Vector3dc v = t.sub.latestLinearVelocity, w = t.sub.latestAngularVelocity;
            Vector3dc com = pose.position();
            Vector3d fallback = new Vector3d(t.dir.x, -0.6, t.dir.z).normalize();
            PlacedBlocks placed = PlacedBlocks.get(level);
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            int broke = 0, snapped = 0;
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                if (broke >= 20 && snapped >= 12) return;
                m.set(x, y, z);
                BlockState own = level.getBlockState(m);
                if (own.isAir()) continue;
                Vec3 world = pose.transformPosition(new Vec3(x + 0.5, y + 0.5, z + 0.5));
                Vector3d pv = new Vector3d(w).cross(world.x - com.x(), world.y - com.y(), world.z - com.z()).add(v);
                boolean moving = pv.length() > 0.4;
                Vector3d dir = moving ? pv.normalize() : fallback;
                for (double reach : new double[]{0.55, 0.95}) {
                    BlockPos ahead = BlockPos.containing(world.x + dir.x * reach, world.y + dir.y * reach, world.z + dir.z * reach);
                    BlockState ws = level.getBlockState(ahead);
                    if (ws.isAir()) continue;
                    if (ws.is(BlockTags.LEAVES) && broke < 20 && !placed.isPlaced(ahead)) {
                        level.destroyBlock(ahead, level.random.nextFloat() < 0.3f);
                        broke++;
                    } else if (moving && own.is(BlockTags.LEAVES) && snapped < 12 && !ws.canBeReplaced()) {
                        // Only reshape a body that is actually moving: editing a resting one can crash the engine.
                        level.setBlock(m.immutable(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        level.levelEvent(2001, BlockPos.containing(world), Block.getId(own));
                        snapped++;
                        break;
                    }
                }
            }
        } catch (Throwable e) {
            TedPhysics.LOG.debug("Brittle canopy failed", e);
        }
    }

    private static void startTracking(ServerLevel level, Fell best, ServerSubLevel s, int logs, long now) {
        Tracked tr = new Tracked(s, best.drops, best.dir, now, best.tree);
        tr.fell = best;
        tr.logs = logs;
        if (best.tree && best.cut != null && Config.FELLING_MODE.get() != Config.FellingMode.VANILLA) {
            tr.fall = TreeFall.create(level, s, best.cut, best.dir);
            if (TestTools.active()) TestTools.log("treefall start " + (tr.fall != null ? "controlled" : "NOT controlled (setup failed)"));
            if (tr.fall != null) tr.fall.leaf = best.leaf;
        }
        TRACKED.add(tr);
    }

    private static final java.util.Map<ServerSubLevel, Long> FIRST_SEEN = new java.util.WeakHashMap<>();

    /**
     * Keep the number of loose trunks in loaded areas under the limit: the oldest ones far from every player break
     * into items (never one you're near or dragging).
     */
    static void limitTrunks(ServerLevel level) {
        int max = Config.MAX_LOOSE_TRUNKS.get();
        if (max <= 0 || level.getGameTime() % 200 != 0) return;
        SubLevelContainer c;
        try { c = SubLevelContainer.getContainer(level); } catch (Throwable t) { return; }
        if (c == null) return;
        long now = level.getGameTime();
        List<ServerSubLevel> trunks = new ArrayList<>();
        for (var sl : c.getAllSubLevels()) {
            if (!(sl instanceof ServerSubLevel s) || s.isRemoved()) continue;
            if (LiftService.owns(s) || !isTrunk(s)) continue;
            FIRST_SEEN.putIfAbsent(s, now);
            trunks.add(s);
        }
        if (trunks.size() <= max) return;
        trunks.sort(java.util.Comparator.comparingLong(s -> FIRST_SEEN.getOrDefault(s, now))); // oldest first
        int extra = trunks.size() - max;
        for (ServerSubLevel s : trunks) {
            if (extra <= 0) break;
            if (HookService.isHooked(s) || isFalling(s)) continue;
            Vector3dc p = s.logicalPose().position();
            if (level.getNearestPlayer(p.x(), p.y(), p.z(), 32, false) != null) continue;
            breakIntoItems(level, s);
            extra--;
        }
    }

    /** Only wood (logs, maybe a leaf or two): a felled trunk or a piece of one. */
    public static boolean isLooseTrunk(ServerSubLevel s) { return isTrunk(s); }

    private static boolean isTrunk(ServerSubLevel s) {
        try {
            var plot = s.getPlot();
            if (plot == null) return false;
            var bb = plot.getBoundingBox();
            long volume = (long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1);
            if (volume > 60000) return false;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            int logs = 0;
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                BlockState st = s.getLevel().getBlockState(m.set(x, y, z));
                if (st.isAir() || st.is(BlockTags.LEAVES)) continue;
                if (!st.is(BlockTags.LOGS)) return false;
                logs++;
            }
            return logs > 0;
        } catch (Throwable t) { return false; }
    }

    private static void breakIntoItems(ServerLevel level, ServerSubLevel s) {
        try {
            List<ItemStack> drops = new ArrayList<>();
            var bb = s.getPlot().getBoundingBox();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                BlockState st = level.getBlockState(m.set(x, y, z));
                if (st.is(BlockTags.LOGS)) drops.add(new ItemStack(st.getBlock().asItem()));
            }
            Vector3dc p = s.logicalPose().position();
            OWN_REMOVALS.add(s);
            SubLevelContainer.getContainer(level).removeSubLevel(s, SubLevelRemovalReason.REMOVED);
            for (ItemStack st : drops) {
                ItemEntity e = new ItemEntity(level, p.x() + (level.random.nextDouble() - 0.5) * 3, p.y() + 0.5,
                        p.z() + (level.random.nextDouble() - 0.5) * 3, st);
                e.setDefaultPickUpDelay();
                level.addFreshEntity(e);
            }
            level.sendParticles(ParticleTypes.POOF, p.x(), p.y() + 0.5, p.z(), 20, 1.5, 1.0, 1.5, 0.02);
            if (TestTools.active()) TestTools.log("trunk limit: broke a far trunk into " + drops.size() + " logs");
        } catch (Throwable t) {
            TedPhysics.LOG.debug("Could not break trunk", t);
        }
    }

    /** How many logs a physics object is made of. */
    static int logCount(ServerSubLevel s) {
        try {
            var plot = s.getPlot();
            if (plot == null) return 0;
            var bb = plot.getBoundingBox();
            long volume = (long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1);
            if (volume > 200000) return 0;
            var level = s.getLevel();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            int n = 0;
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                if (level.getBlockState(m.set(x, y, z)).is(BlockTags.LOGS)) n++;
            }
            return n;
        } catch (Throwable t) { return 0; }
    }

    private static long blockVolume(ServerSubLevel s) {
        try {
            var bb = s.getPlot().getBoundingBox();
            return (long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1);
        } catch (Throwable t) { return 0; }
    }

    /** A branch that came loose as its own piece: it snaps off (its wood is already in the tree's drops). */
    private static void snapBranch(ServerLevel level, ServerSubLevel s) {
        try {
            Vector3dc p = s.logicalPose().position();
            OWN_REMOVALS.add(s);
            SubLevelContainer.getContainer(level).removeSubLevel(s, SubLevelRemovalReason.REMOVED);
            level.sendParticles(ParticleTypes.POOF, p.x(), p.y(), p.z(), 12, 0.8, 0.5, 0.8, 0.02);
            level.playSound(null, BlockPos.containing(p.x(), p.y(), p.z()), SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0f, 0.9f);
            if (TestTools.active()) TestTools.log("branch piece snapped off");
        } catch (Throwable t) {
            TedPhysics.LOG.debug("Could not snap branch", t);
        }
    }

    private static boolean tallAndThin(ServerSubLevel s) {
        try {
            var bb = s.boundingBox();
            double h = bb.maxY() - bb.minY();
            double w = Math.max(bb.maxX() - bb.minX(), bb.maxZ() - bb.minZ());
            return h >= 2.5 && h >= 1.5 * w;
        } catch (Throwable e) {
            return false;
        }
    }

    private static void breakUp(ServerLevel level, Tracked t) {
        Vector3dc p = t.sub.logicalPose().position();
        double x = p.x(), y = p.y(), z = p.z();
        try {
            OWN_REMOVALS.add(t.sub);
            SubLevelContainer.getContainer(level).removeSubLevel(t.sub, SubLevelRemovalReason.REMOVED);
        } catch (Throwable e) {
            TedPhysics.LOG.warn("Could not remove settled tree", e);
            return;
        }
        for (ItemStack st : t.drops) {
            ItemEntity e = new ItemEntity(level,
                    x + (level.random.nextDouble() - 0.5) * 3, y + 0.5, z + (level.random.nextDouble() - 0.5) * 3, st.copy());
            e.setDefaultPickUpDelay();
            level.addFreshEntity(e);
        }
        level.sendParticles(ParticleTypes.POOF, x, y + 0.5, z, 30, 1.5, 1.0, 1.5, 0.02);
        level.playSound(null, BlockPos.containing(x, y, z), SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.2f, 0.7f);
    }

    /** Nearby physics objects for the log hook. */
    /** Is this object a tree still in the middle of its controlled fall? */
    public static boolean isFalling(ServerSubLevel sub) {
        for (Tracked t : TRACKED) if (t.sub == sub && t.fall != null && t.fall.swinging()) return true;
        return false;
    }

    public static List<ServerSubLevel> nearby(ServerLevel level, Vec3 at, double radius) {
        List<ServerSubLevel> out = new ArrayList<>();
        try {
            for (SubLevel s : SubLevelContainer.getContainer(level).getAllSubLevels()) {
                if (!(s instanceof ServerSubLevel ss) || s.isRemoved()) continue;
                Vector3dc p = s.logicalPose().position();
                if (at.distanceToSqr(p.x(), p.y(), p.z()) <= radius * radius) out.add(ss);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    @SuppressWarnings("unused")
    private static final Map<Object, Object> UNUSED = null;
}
