package com.ted.physics;

import com.ted.physics.content.BasketBlock;
import com.ted.physics.content.Content;
import com.ted.physics.content.CrankBlock;
import com.ted.physics.content.PulleyBlock;
import com.ted.physics.content.RopeBlock;
import com.ted.physics.content.Tier;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Rope lifts. At rest a lift is plain blocks: a pulley, rope hanging straight down from it, and a basket on the
 * rope end with whatever you built onto it. Turning the crank lifts the basket and everything attached off as one
 * physics object, moves it up or down at the crank's speed (winding rope in or paying it out a block at a time), and
 * when it stops, puts it back as plain blocks. Riders are carried along by the physics engine.
 */
public final class LiftService {
    private LiftService() {}

    static final class Lift {
        final ServerLevel level;
        final BlockPos pulley, crank, basket; // basket = where it started this trip
        final Tier pulleyTier, crankTier;
        final int ropeLen;                    // rope blocks between pulley and basket at the start
        final ServerSubLevel sub;
        final List<BlockPos> blocks;          // where every carried block started
        final int dir;                        // +1 up, -1 down
        final Map<Long, BlockState> states = new HashMap<>(); // start pos -> block (for carrying riders)
        ServerPlayer operator;
        Vector3d pos0; Quaterniond q0;
        Vector3d lastRp; int stable, wait;
        final List<long[]> map = new ArrayList<>(); // plot pos -> start world pos
        int step = 0, target = 0;             // whole blocks moved (signed)
        double offset = 0;
        boolean stop;
        boolean byAdapter;                    // started by a Create winch adapter, which may also stop it
        double speedFactor = 1;               // 1 = the crank's own speed; a slower shaft turns it slower
        boolean toSurface;                    // started under water going up: stop when the floor reaches the surface
        int floorY;                           // the carriage's floor layer (start position)
        LongOpenHashSet own = new LongOpenHashSet();
        String why;
        int ticks;
        Lift(ServerLevel level, BlockPos pulley, BlockPos crank, BlockPos basket, Tier pt, Tier ct, int ropeLen,
             ServerSubLevel sub, List<BlockPos> blocks, int dir) {
            this.level = level; this.pulley = pulley; this.crank = crank; this.basket = basket;
            this.pulleyTier = pt; this.crankTier = ct; this.ropeLen = ropeLen; this.sub = sub; this.blocks = blocks; this.dir = dir;
        }
    }

    private static final Map<ServerLevel, Map<BlockPos, Lift>> ACTIVE = new WeakHashMap<>();
    private static final Set<ServerSubLevel> OWNED = Collections.newSetFromMap(new WeakHashMap<>());
    public static String lastMessage = "";

    public static boolean owns(ServerSubLevel s) { return OWNED.contains(s); }

    public static boolean moving(ServerLevel level, BlockPos pulley) {
        Map<BlockPos, Lift> m = ACTIVE.get(level);
        return m != null && m.containsKey(pulley);
    }

    private static final java.util.Set<String> CHAT = java.util.Set.of("tedphysics.lift.off", "tedphysics.lift.no_pulley",
            "tedphysics.lift.no_pulley_above", "tedphysics.lift.no_basket", "tedphysics.lift.too_heavy", "tedphysics.lift.blocked",
            "tedphysics.lift.out_of_rope");

    private static void say(ServerPlayer p, String key, Object... args) {
        Component c = Component.translatable(key, args);
        lastMessage = key;
        // Longer messages go to chat, where they wrap; quick status stays above the hotbar.
        if (p != null) p.displayClientMessage(c, !CHAT.contains(key));
        TestTools.log("lift says " + key + " " + java.util.Arrays.toString(args));
    }

    // ---- remembered carriages (so a lift docked at a station doesn't take the station with it) ----

    public static final class Memory extends SavedData {
        final Map<Long, LongOpenHashSet> outside = new HashMap<>(); // basket pos -> placed blocks touching it that aren't carriage

        static Memory get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Memory::new, Memory::load, null), "tedphysics_lifts");
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider r) {
            ListTag l = new ListTag();
            for (var e : outside.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putLong("b", e.getKey());
                c.putLongArray("o", e.getValue().toLongArray());
                l.add(c);
            }
            tag.put("lifts", l);
            return tag;
        }

        static Memory load(CompoundTag tag, HolderLookup.Provider r) {
            Memory m = new Memory();
            ListTag l = tag.getList("lifts", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag c = l.getCompound(i);
                m.outside.put(c.getLong("b"), new LongOpenHashSet(c.getLongArray("o")));
            }
            return m;
        }
    }

    // ---- the Create winch adapter ----

    private static final Map<Long, Long> WINCH_RETRY = new HashMap<>();

    private static Lift liftOfCrank(ServerLevel level, BlockPos crank) {
        Map<BlockPos, Lift> act = ACTIVE.get(level);
        if (act != null) for (Lift l : act.values()) if (l.crank.equals(crank) && !l.sub.isRemoved()) return l;
        return null;
    }

    /** Last lift this adapter's crank ran, for tests. */
    public static String winchState = "";
    private static final Map<Long, String> WINCH_LAST = new HashMap<>();
    private static void winch(BlockPos at, String s) { winchState = s; if (!s.equals(WINCH_LAST.put(at.asLong(), s))) TestTools.log("winch at " + at.toShortString() + " " + s); }

    /**
     * A Create winch adapter at {@code adapter} feels a shaft turning at {@code rpm} (signed). It turns the crank beside it
     * (a crank next to a pulley, not one riding a basket): positive raises, negative lowers, faster is quicker up to the
     * crank's own speed, and slowing below the minimum stops it. Called every tick the adapter exists; cheap when idle.
     */
    public static void driveFromAdapter(ServerLevel level, BlockPos adapter, float rpm) {
        if (!Config.WINCH_ENABLED.get() || !Config.LIFT_ENABLED.get()) return;
        BlockPos crank = null;
        for (Direction d : Direction.values()) {
            BlockPos n = adapter.relative(d);
            if (level.getBlockState(n).getBlock() instanceof CrankBlock && !StressEngine.inSubLevelPlot(level, n)) { crank = n.immutable(); break; }
        }
        if (crank == null) return;
        Lift running = liftOfCrank(level, crank);
        float speed = Math.abs(rpm);
        if (speed < Config.WINCH_MIN_RPM.get()) {
            if (running != null && running.byAdapter && !running.stop) { running.stop = true; running.why = "tedphysics.lift.stopped"; winch(adapter, "stopped (shaft slow)"); }
            return;
        }
        boolean down = (rpm > 0) == Config.WINCH_REVERSE.get();
        double factor = Math.min(1.0, speed / Config.WINCH_FULL_RPM.get());
        if (running != null) {
            if (!running.byAdapter) return;                       // somebody is running it by hand
            running.speedFactor = factor;
            if ((running.dir < 0) != down && !running.stop) { running.stop = true; running.why = "tedphysics.lift.stopped"; winch(adapter, "stopped (shaft reversed)"); }
            return;
        }
        long now = level.getGameTime();
        Long retry = WINCH_RETRY.get(adapter.asLong());
        if (retry != null && now < retry) return;
        crank(level, crank, null, down);
        Lift started = liftOfCrank(level, crank);
        if (started == null) { WINCH_RETRY.put(adapter.asLong(), now + 40); winch(adapter, "could not start: " + lastMessage); return; }
        started.byAdapter = true;
        started.speedFactor = factor;
        winch(adapter, (down ? "lowering" : "raising") + " at factor " + String.format("%.2f", factor));
    }

    // ---- turning the crank ----

    public static void crank(ServerLevel level, BlockPos crankPos, ServerPlayer player, boolean down) {
        if (!Config.LIFT_ENABLED.get()) { say(player, "tedphysics.lift.off"); return; }
        BlockState cs = level.getBlockState(crankPos);
        if (!(cs.getBlock() instanceof CrankBlock crank)) return;
        // Moving right now (the crank rides on the carriage, so it's inside the physics object): stop at the next block.
        if (StressEngine.inSubLevelPlot(level, crankPos)) {
            Map<BlockPos, Lift> act = ACTIVE.get(level);
            if (act != null) for (Lift l : act.values()) {
                if (inPlot(l, crankPos)) { l.stop = true; l.why = "tedphysics.lift.stopped"; return; }
            }
            return;
        }
        // The crank sits on the basket (or, the old way, beside the pulley). Find the pulley, the rope and the basket.
        BlockPos pulley = null, basket = null;
        for (Direction d : Direction.values()) {
            BlockState n = level.getBlockState(crankPos.relative(d));
            if (n.getBlock() instanceof BasketBlock) { basket = crankPos.relative(d).immutable(); break; }
        }
        int rope = 0;
        if (basket != null) {
            BlockPos p = basket.above();
            while (rope < 1024 && level.getBlockState(p).getBlock() instanceof RopeBlock) { rope++; p = p.above(); }
            if (!(level.getBlockState(p).getBlock() instanceof PulleyBlock)) { say(player, "tedphysics.lift.no_pulley_above", rope); return; }
            pulley = p.immutable();
        } else {
            for (Direction d : Direction.values()) {
                if (level.getBlockState(crankPos.relative(d)).getBlock() instanceof PulleyBlock) { pulley = crankPos.relative(d).immutable(); break; }
            }
            if (pulley == null) { say(player, "tedphysics.lift.no_pulley"); return; }
            BlockPos p = pulley.below();
            while (rope < 1024 && level.getBlockState(p).getBlock() instanceof RopeBlock) { rope++; p = p.below(); }
            if (!(level.getBlockState(p).getBlock() instanceof BasketBlock)) { say(player, "tedphysics.lift.no_basket", rope); return; }
            basket = p.immutable();
        }
        Map<BlockPos, Lift> active = ACTIVE.computeIfAbsent(level, l -> new HashMap<>());
        Lift running = active.get(pulley);
        if (running != null) {
            running.stop = true;
            running.why = "tedphysics.lift.stopped";
            return;
        }
        Tier pt = ((PulleyBlock) level.getBlockState(pulley).getBlock()).tier;
        BasketBlock basketBlock = (BasketBlock) level.getBlockState(basket).getBlock();
        int dir = down ? -1 : 1;
        if (dir > 0 && rope == 0) { say(player, "tedphysics.lift.at_top"); return; }
        if (dir < 0 && rope >= pt.depth()) { say(player, "tedphysics.lift.out_of_rope", pt.title(), pt.depth()); return; }

        // What rides along: the basket and the player-built blocks connected to it (not the frame above, not a
        // station it was left touching last time).
        int cap = basketBlock.tier.capacity();
        LongOpenHashSet outside = Memory.get(level).outside.getOrDefault(basket.asLong(), new LongOpenHashSet());
        List<BlockPos> blocks = gather(level, basket, pulley.getY(), cap, outside);
        if (blocks == null) { say(player, "tedphysics.lift.too_heavy", basketBlock.tier.title(), cap); return; }
        if (!clear(level, blocks, dir, basket)) { say(player, "tedphysics.lift.blocked"); return; }
        LongOpenHashSet ownCells = new LongOpenHashSet();
        for (BlockPos b : blocks) ownCells.add(b.asLong());
        int floorY = floorY(blocks, basket);
        boolean surfaceUp = false;
        if (Config.LIFT_FLOAT.get()) {
            if (dir < 0 && restingAfloat(level, blocks, ownCells, floorY)) { say(player, "tedphysics.lift.wont_sink"); return; }
            if (dir > 0) surfaceUp = waterAbove(level, blocks, ownCells, floorY, 0);
        }

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos b : blocks) {
            minX = Math.min(minX, b.getX()); minY = Math.min(minY, b.getY()); minZ = Math.min(minZ, b.getZ());
            maxX = Math.max(maxX, b.getX()); maxY = Math.max(maxY, b.getY()); maxZ = Math.max(maxZ, b.getZ());
        }
        Map<Long, BlockState> before = new HashMap<>();
        for (BlockPos b : blocks) before.put(b.asLong(), level.getBlockState(b));
        ServerSubLevel sub;
        try {
            sub = SubLevelAssemblyHelper.assembleBlocks(level, basket, blocks, new BoundingBox3i(minX, minY, minZ, maxX, maxY, maxZ));
        } catch (Throwable t) {
            TedPhysics.LOG.warn("Lift could not lift off at {}: {}", basket, t.toString());
            say(player, "tedphysics.lift.blocked");
            return;
        }
        if (sub == null) { say(player, "tedphysics.lift.blocked"); return; }
        OWNED.add(sub);
        PlacedBlocks placed = PlacedBlocks.get(level);
        for (BlockPos b : blocks) placed.remove(b);
        Lift lift = new Lift(level, pulley, crankPos.immutable(), basket, pt, crank.tier, rope, sub, blocks, dir);
        lift.states.putAll(before);
        lift.floorY = floorY;
        lift.own = ownCells;
        lift.toSurface = surfaceUp;
        lift.operator = player;
        active.put(pulley, lift);
        level.playSound(null, crankPos, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.6f, 0.6f);
        say(player, dir > 0 ? "tedphysics.lift.raising" : "tedphysics.lift.lowering", rope);
    }

    /** The basket plus connected player-built blocks below the pulley. Null if more than cap. */
    /**
     * The carriage: the basket and what's built onto it. Below the basket's level anything connected counts (the
     * floor and what hangs under it). At or above the basket's level a block only counts if it stands on the carriage
     * (railings, walls, a roof on those walls), is a crank, or is a small attached thing like a torch. That keeps a
     * bridge deck or ledge the basket happens to touch from being pulled along with it.
     */
    static List<BlockPos> gather(ServerLevel level, BlockPos basket, int pulleyY, int cap, LongOpenHashSet outside) {
        PlacedBlocks placed = PlacedBlocks.get(level);
        int by = basket.getY();
        List<BlockPos> out = new ArrayList<>();
        LongOpenHashSet in = new LongOpenHashSet();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongOpenHashSet waiting = new LongOpenHashSet(); // at/above basket level, not (yet) standing on the carriage
        LongArrayFIFOQueue q = new LongArrayFIFOQueue();
        in.add(basket.asLong());
        out.add(basket);
        q.enqueue(basket.asLong());
        boolean grew = true;
        while (grew) {
            grew = false;
            while (!q.isEmpty()) {
                BlockPos p = BlockPos.of(q.dequeueLong());
                for (Direction d : Direction.values()) {
                    BlockPos n = p.relative(d);
                    long k = n.asLong();
                    if (in.contains(k)) continue;
                    if (!waiting.contains(k) && !seen.add(k)) continue;
                    if (n.getY() >= pulleyY || outside.contains(k)) continue;
                    BlockState s = level.getBlockState(n);
                    if (s.isAir() || Content.isLiftPart(s.getBlock())) continue;
                    if (!(placed.isPlaced(k) || Content.isBasket(s) || Content.isCrank(s) || builtLooking(s))) continue;
                    if (StressEngine.inSubLevelPlot(level, n)) continue;
                    if (n.getY() >= by && !Content.isCrank(s) && !in.contains(n.below().asLong())
                            && !s.getCollisionShape(level, n).isEmpty()) {
                        waiting.add(k);
                        continue;
                    }
                    waiting.remove(k);
                    in.add(k);
                    out.add(n);
                    if (out.size() > cap) return null;
                    q.enqueue(k);
                }
            }
            // Something newly added may now hold up a block that was waiting.
            for (var it = waiting.iterator(); it.hasNext(); ) {
                long k = it.nextLong();
                if (in.contains(BlockPos.of(k).below().asLong())) {
                    for (Direction d : Direction.values()) {
                        long nb = BlockPos.of(k).relative(d).asLong();
                        if (in.contains(nb)) { q.enqueue(nb); grew = true; break; }
                    }
                }
            }
        }
        return out;
    }

    /**
     * Blocks touching the carriage that the mod lost track of (say, restored after a fall by another physics mod)
     * still ride along if they look built rather than natural ground.
     */
    private static boolean builtLooking(BlockState s) {
        if (!s.getFluidState().isEmpty() || s.canBeReplaced()) return false;
        if (s.is(net.minecraft.tags.BlockTags.DIRT) || s.is(net.minecraft.tags.BlockTags.SAND)
                || s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || s.is(net.minecraft.tags.BlockTags.BASE_STONE_NETHER)
                || s.is(net.minecraft.tags.BlockTags.TERRACOTTA) || s.is(net.minecraft.tags.BlockTags.LOGS)
                || s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.ICE)
                || s.is(net.minecraft.tags.BlockTags.SNOW) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)
                || s.is(net.neoforged.neoforge.common.Tags.Blocks.GRAVELS) || s.is(net.neoforged.neoforge.common.Tags.Blocks.STONES)
                || s.is(net.neoforged.neoforge.common.Tags.Blocks.COBBLESTONES) || s.is(net.minecraft.world.level.block.Blocks.BEDROCK)
                || s.is(net.minecraft.world.level.block.Blocks.CLAY) || s.is(net.minecraft.world.level.block.Blocks.OBSIDIAN))
            return false;
        return true;
    }

    private static boolean passable(BlockState s) {
        return s.isAir() || s.canBeReplaced() || s.getBlock() instanceof RopeBlock;
    }

    /** Can every carried block move to (start + k)? Their own start cells are empty once lifted off. */
    private static boolean clearAt(ServerLevel level, List<BlockPos> blocks, int k, LongOpenHashSet own) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (BlockPos b : blocks) {
            m.set(b.getX(), b.getY() + k, b.getZ());
            if (own != null && own.contains(m.asLong())) continue;
            if (!level.isLoaded(m) || level.isOutsideBuildHeight(m)) return false;
            if (!passable(level.getBlockState(m))) return false;
        }
        return true;
    }

    private static boolean clear(ServerLevel level, List<BlockPos> blocks, int dir, BlockPos basket) {
        LongOpenHashSet own = new LongOpenHashSet();
        for (BlockPos b : blocks) own.add(b.asLong());
        return clearAt(level, blocks, dir, own);
    }

    // ---- floating ----

    /** The floor layer: the lowest carried layer from just under the basket up (what hangs further below can go under water). */
    static int floorY(List<BlockPos> blocks, BlockPos basket) {
        int fy = Integer.MAX_VALUE;
        for (BlockPos b : blocks) if (b.getY() >= basket.getY() - 1) fy = Math.min(fy, b.getY());
        return fy == Integer.MAX_VALUE ? basket.getY() : fy;
    }

    /**
     * Water deep enough to float on or be under: a source, or flowing water at least half a block deep. The thin film
     * of spreading water you get on top of a pool (a "bump" from a source above the surface) doesn't count.
     */
    private static boolean water(ServerLevel level, BlockPos p) {
        var f = level.getFluidState(p);
        return f.is(net.minecraft.tags.FluidTags.WATER) && (f.isSource() || f.getAmount() >= 4);
    }

    /** Settled afloat: wipe the thin film of spreading water off the deck (and the ring round it) so it's dry. */
    private static void dryDeck(ServerLevel level, List<BlockPos> blocks, int floorY, int k) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (BlockPos b : blocks) {
            if (b.getY() != floorY) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                m.set(b.getX() + dx, b.getY() + k + 1, b.getZ() + dz);
                BlockState s = level.getBlockState(m);
                var f = s.getFluidState();
                if (s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock && f.is(net.minecraft.tags.FluidTags.WATER)
                        && !f.isSource() && f.getAmount() < 4)
                    level.setBlock(m, Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    /** Moved k blocks, is any floor block in water? */
    private static boolean floorInWater(ServerLevel level, List<BlockPos> blocks, int floorY, int k) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (BlockPos b : blocks) {
            if (b.getY() != floorY) continue;
            if (water(level, m.set(b.getX(), b.getY() + k, b.getZ()))) return true;
        }
        return false;
    }

    /** Moved k blocks, is there water right on top of the floor (where the carriage itself isn't)? */
    private static boolean waterAbove(ServerLevel level, List<BlockPos> blocks, LongOpenHashSet own, int floorY, int k) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (BlockPos b : blocks) {
            if (b.getY() != floorY || own.contains(BlockPos.asLong(b.getX(), b.getY() + 1, b.getZ()))) continue;
            if (water(level, m.set(b.getX(), b.getY() + k + 1, b.getZ()))) return true;
        }
        return false;
    }

    /** Sitting in the water now: water right under the floor and level with it alongside. */
    private static boolean restingAfloat(ServerLevel level, List<BlockPos> blocks, LongOpenHashSet own, int floorY) {
        boolean under = false, beside = false;
        for (BlockPos b : blocks) {
            if (b.getY() != floorY) continue;
            if (!own.contains(b.below().asLong()) && water(level, b.below())) under = true;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = b.relative(d);
                if (!own.contains(n.asLong()) && water(level, n)) beside = true;
            }
        }
        return under && beside;
    }

    // ---- moving ----

    public static void tick(ServerLevel level) {
        tickRetiring(level);
        Map<BlockPos, Lift> active = ACTIVE.get(level);
        if (active == null || active.isEmpty()) return;
        for (Lift l : new ArrayList<>(active.values())) {
            try {
                tickLift(l);
            } catch (Throwable t) {
                TedPhysics.LOG.error("Lift at {} failed", l.pulley, t);
                finish(l);
            }
        }
    }

    private static void tickLift(Lift l) {
        ServerLevel level = l.level;
        l.ticks++;
        if (!l.sub.isRemoved() && !level.isLoaded(l.pulley)) { l.why = null; finish(l); return; }
        if (l.sub.isRemoved()) { ACTIVE.get(level).remove(l.pulley); return; }
        RigidBodyHandle rb = RigidBodyHandle.of(l.sub);
        Pose3dc pose = l.sub.logicalPose();
        if (l.pos0 == null) {
            // Let the engine finish setting the new body up (its centre settles in a tick or two), holding it still.
            Vector3d rp = new Vector3d(pose.rotationPoint());
            if (l.lastRp != null && rp.distance(l.lastRp) < 1e-6) l.stable++; else l.stable = 0;
            l.lastRp = rp;
            Wake.stop(rb);
            carryRiders(l, 0);
            if (l.stable < 2 && ++l.wait < 10) return;
            l.pos0 = new Vector3d(pose.position());
            l.q0 = new Quaterniond(pose.orientation());
            mapPlot(l, pose);
            l.target = l.dir;
            startStep(l);
        }
        double v = l.crankTier.speed() / 20.0 * l.speedFactor;
        // Asked to stop: hurry into the next whole block (about a fifth of a second at most) so it stops when you click.
        if (l.stop) v = Math.max(v * 4, 0.25);
        double before = l.offset;
        if (l.offset < l.target) l.offset = Math.min(l.target, l.offset + v);
        else if (l.offset > l.target) l.offset = Math.max(l.target, l.offset - v);
        boolean moving = l.offset != before;
        Wake.teleport(rb, new Vector3d(l.pos0).add(0, l.offset, 0), l.q0);
        carryRiders(l, before);
        Wake.setVelocity(rb, new Vector3d(0, moving ? Math.signum(l.offset - before) * v * 20 : 0, 0), new Vector3d());

        if (moving && l.ticks % 8 == 0) {
            level.playSound(null, l.basket.above(l.step), crankSound(l.crankTier), SoundSource.BLOCKS, 0.35f, 0.7f + level.random.nextFloat() * 0.2f);
        }
        if (l.offset != l.target) return;
        // Reached a whole block.
        if (l.step != l.target) {
            l.step = l.target;
            if (l.dir < 0) {
                // Paying out: rope fills the cell the basket just left.
                BlockPos r = l.basket.above(l.step + 1);
                if (level.getBlockState(r).canBeReplaced())
                    level.setBlock(r, Content.ROPE.get().defaultBlockState().setValue(RopeBlock.SPOOLED, true)
                            .setValue(RopeBlock.WATERLOGGED, level.getFluidState(r).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER)), 3);
            }
            int left = l.ropeLen - l.step;
            if (l.operator != null && l.ticks % 2 == 0)
                l.operator.displayClientMessage(Component.translatable(l.dir > 0 ? "tedphysics.lift.raising" : "tedphysics.lift.lowering", left), true);
        }
        if (l.stop) { finish(l); return; }
        if (Config.LIFT_FLOAT.get() && l.step != 0) {
            // Lowered into water: the floor has just reached the top layer of water. Stop there, floating.
            if (l.dir < 0 && floorInWater(level, l.blocks, l.floorY, l.step)) {
                l.why = "tedphysics.lift.afloat"; finish(l); dryDeck(level, l.blocks, l.floorY, l.step); return;
            }
            // Came up from under water: stop once the floor is at the surface (nothing but air above it).
            if (l.dir > 0 && l.toSurface && !waterAbove(level, l.blocks, l.own, l.floorY, l.step)) {
                l.why = "tedphysics.lift.afloat"; finish(l); dryDeck(level, l.blocks, l.floorY, l.step); return;
            }
        }
        int next = l.step + l.dir;
        int ropeAfter = l.ropeLen - next;
        if (l.dir > 0 && ropeAfter < 0) { l.why = "tedphysics.lift.at_top"; finish(l); return; }
        if (l.dir < 0 && ropeAfter > l.pulleyTier.depth()) {
            l.why = "tedphysics.lift.out_of_rope"; finish(l); return;
        }
        if (!clearAt(level, l.blocks, next, null)) { l.why = l.dir < 0 ? "tedphysics.lift.landed" : "tedphysics.lift.blocked"; finish(l); return; }
        l.target = next;
        startStep(l);
    }

    /**
     * Mobs, animals and dropped items standing on the carriage ride with it (players are carried by the physics
     * engine on their own side). Anything whose feet are on a carried block's top gets put back on it.
     */
    private static void carryRiders(Lift l, double offsetBefore) {
        if (l.states.isEmpty()) return;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos b : l.blocks) {
            minX = Math.min(minX, b.getX()); minY = Math.min(minY, b.getY()); minZ = Math.min(minZ, b.getZ());
            maxX = Math.max(maxX, b.getX()); maxY = Math.max(maxY, b.getY()); maxZ = Math.max(maxZ, b.getZ());
        }
        double lo = Math.min(l.offset, offsetBefore), hi = Math.max(l.offset, offsetBefore);
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(minX, minY + lo - 1.5, minZ, maxX + 1, maxY + hi + 2.5, maxZ + 1);
        for (net.minecraft.world.entity.Entity e : l.level.getEntities((net.minecraft.world.entity.Entity) null, box,
                en -> !(en instanceof net.minecraft.world.entity.player.Player) && !en.isPassenger() && !en.noPhysics)) {
            double top = surfaceUnder(l, e, offsetBefore);
            if (Double.isNaN(top)) continue;
            double now = top + (l.offset - offsetBefore);
            e.setPos(e.getX(), now, e.getZ());
            var dm = e.getDeltaMovement();
            e.setDeltaMovement(dm.x, 0, dm.z);
            e.resetFallDistance();
            e.setOnGround(true);
        }
    }

    /** World height of the carried surface under the entity (as of offset), or NaN if it isn't standing on the carriage. */
    private static double surfaceUnder(Lift l, net.minecraft.world.entity.Entity e, double offset) {
        return surfaceUnder(l, e, offset, 0.75, 0.4);
    }

    private static double surfaceUnder(Lift l, net.minecraft.world.entity.Entity e, double offset, double below, double above) {
        double best = Double.NaN;
        double fx = e.getX(), fz = e.getZ();
        int bx = net.minecraft.util.Mth.floor(fx), bz = net.minecraft.util.Mth.floor(fz);
        double localY = e.getY() - offset;
        for (int by = net.minecraft.util.Mth.floor(localY) - 1; by <= net.minecraft.util.Mth.floor(localY) + 1; by++) {
            BlockState s = l.states.get(BlockPos.asLong(bx, by, bz));
            if (s == null) continue;
            for (net.minecraft.world.phys.AABB a : s.getCollisionShape(l.level, BlockPos.ZERO).toAabbs()) {
                if (fx - bx < a.minX || fx - bx > a.maxX || fz - bz < a.minZ || fz - bz > a.maxZ) continue;
                double t = by + a.maxY;
                if (localY >= t - below && localY <= t + above && (Double.isNaN(best) || t > best)) best = t;
            }
        }
        return Double.isNaN(best) ? Double.NaN : best + offset;
    }

    /** Before moving into the next block: winding in, the rope in that cell goes back onto the pulley. */
    private static void startStep(Lift l) {
        if (l.dir > 0) {
            BlockPos r = l.basket.above(l.target);
            BlockState s = l.level.getBlockState(r);
            if (s.getBlock() instanceof RopeBlock) {
                boolean free = s.getValue(RopeBlock.SPOOLED);
                l.level.setBlock(r, Blocks.AIR.defaultBlockState(), 2 | 16);
                if (!free) Block.popResource(l.level, l.pulley.below(), new net.minecraft.world.item.ItemStack(Content.ROPE_ITEM.get()));
            }
        } else if (!clearAt(l.level, l.blocks, l.target, null)) {
            // (checked before lifting off for the first step; cells can't fill in between)
        }
    }

    private static boolean inPlot(Lift l, BlockPos p) {
        try {
            var bb = l.sub.getPlot().getBoundingBox();
            return p.getX() >= bb.minX() && p.getX() <= bb.maxX() && p.getY() >= bb.minY() && p.getY() <= bb.maxY()
                    && p.getZ() >= bb.minZ() && p.getZ() <= bb.maxZ();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Test hook: the plot position a carried block (by its start position) is at right now, or null. */
    static BlockPos plotPosOf(ServerLevel level, BlockPos start) {
        Map<BlockPos, Lift> act = ACTIVE.get(level);
        if (act == null) return null;
        for (Lift l : act.values()) for (long[] e : l.map) if (e[1] == start.asLong()) return BlockPos.of(e[0]);
        return null;
    }

    private static SoundEvent crankSound(Tier t) {
        return switch (t) { case WOOD -> SoundEvents.WOOD_HIT; case STONE -> SoundEvents.GRINDSTONE_USE; case IRON -> SoundEvents.CHAIN_STEP; };
    }

    private static void mapPlot(Lift l, Pose3dc pose) {
        var plot = l.sub.getPlot();
        var bb = plot.getBoundingBox();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
            m.set(x, y, z);
            if (l.level.getBlockState(m).isAir()) continue;
            Vec3 w = pose.transformPosition(new Vec3(x + 0.5, y + 0.5, z + 0.5));
            l.map.add(new long[]{m.asLong(), BlockPos.containing(w).asLong()});
        }
    }

    private static boolean hangingBasket(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (Content.isCrank(s)) {
            for (Direction d : Direction.values()) if (Content.isBasket(level.getBlockState(p.relative(d))) && hangingBasket(level, p.relative(d))) return true;
            return false;
        }
        if (!Content.isBasket(s)) return false;
        BlockState above = level.getBlockState(p.above());
        return Content.isRope(above) || Content.isPulley(above);
    }

    /**
     * Another physics mod just turned part of a resting carriage into a falling object (say its floor was resting on
     * a fence you broke). A carriage hangs from its rope, so it isn't unsupported: put the blocks straight back.
     */
    public static boolean reclaimIfCarriage(ServerLevel level, ServerSubLevel sub) {
        if (!Config.LIFT_ENABLED.get() || OWNED.contains(sub) || sub.isRemoved()) return false;
        List<long[]> map = new ArrayList<>();
        try {
            Pose3dc pose = sub.logicalPose();
            var bb = sub.getPlot().getBoundingBox();
            if ((long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1) > 4096) return false;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                m.set(x, y, z);
                if (level.getBlockState(m).isAir()) continue;
                Vec3 w = pose.transformPosition(new Vec3(x + 0.5, y + 0.5, z + 0.5));
                map.add(new long[]{m.asLong(), BlockPos.containing(w).asLong()});
            }
        } catch (Throwable t) {
            return false;
        }
        boolean touches = false;
        for (long[] e : map) {
            BlockPos w = BlockPos.of(e[1]);
            for (Direction d : Direction.values()) if (hangingBasket(level, w.relative(d))) { touches = true; break; }
            if (touches) break;
        }
        if (!touches) return false;
        for (long[] e : map) {
            BlockState there = level.getBlockState(BlockPos.of(e[1]));
            if (!there.isAir() && !there.canBeReplaced()) return false; // somewhere else now; leave it be
        }
        var reg = level.registryAccess();
        PlacedBlocks placed = PlacedBlocks.get(level);
        List<BlockPos> put = new ArrayList<>();
        for (long[] e : map) {
            BlockPos local = BlockPos.of(e[0]), to = BlockPos.of(e[1]);
            BlockState st = level.getBlockState(local);
            BlockEntity be = level.getBlockEntity(local);
            CompoundTag tag = null;
            if (be != null) {
                tag = be.saveWithFullMetadata(reg);
                if (be instanceof Container c) c.clearContent();
            }
            level.setBlock(to, st, 2 | 16);
            if (tag != null) {
                BlockEntity nb = level.getBlockEntity(to);
                if (nb != null) try { nb.loadWithComponents(tag, reg); nb.setChanged(); } catch (Throwable ignored) {}
            }
            placed.add(to);
            put.add(to);
        }
        OWNED.add(sub);
        removeSub(level, sub);
        for (BlockPos b : put) level.sendBlockUpdated(b, level.getBlockState(b), level.getBlockState(b), 3);
        // Anyone standing on it dropped a little while it was gone: stand them back on top.
        LongOpenHashSet cells = new LongOpenHashSet();
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos b : put) {
            cells.add(b.asLong());
            x0 = Math.min(x0, b.getX()); y0 = Math.min(y0, b.getY()); z0 = Math.min(z0, b.getZ());
            x1 = Math.max(x1, b.getX()); y1 = Math.max(y1, b.getY()); z1 = Math.max(z1, b.getZ());
        }
        for (net.minecraft.world.entity.Entity e : level.getEntities((net.minecraft.world.entity.Entity) null,
                new net.minecraft.world.phys.AABB(x0, y0 - 1, z0, x1 + 1, y1 + 3, z1 + 1), en -> !en.isPassenger() && !en.isSpectator())) {
            int bx = net.minecraft.util.Mth.floor(e.getX()), bz = net.minecraft.util.Mth.floor(e.getZ());
            double best = Double.NaN;
            for (int by = y1; by >= y0; by--) {
                if (!cells.contains(BlockPos.asLong(bx, by, bz))) continue;
                BlockPos b = new BlockPos(bx, by, bz);
                var shape = level.getBlockState(b).getCollisionShape(level, b);
                if (shape.isEmpty()) continue;
                double top = by + shape.max(Direction.Axis.Y);
                if (e.getY() <= top + 0.6 && e.getY() >= top - 2.5) { best = top; break; }
            }
            if (Double.isNaN(best)) continue;
            if (e instanceof ServerPlayer sp) sp.connection.teleport(sp.getX(), best + 0.01, sp.getZ(), sp.getYRot(), sp.getXRot());
            else e.teleportTo(e.getX(), best + 0.01, e.getZ());
            e.setDeltaMovement(0, 0, 0);
            e.resetFallDistance();
        }
        TestTools.log("lift carriage kept on its rope: put back " + put.size() + " block(s)");
        return true;
    }

    /** Space around the carriage (as it is now) where riders can be. */
    private static net.minecraft.world.phys.AABB riderBox(Lift l) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos b : l.blocks) {
            minX = Math.min(minX, b.getX()); minY = Math.min(minY, b.getY()); minZ = Math.min(minZ, b.getZ());
            maxX = Math.max(maxX, b.getX()); maxY = Math.max(maxY, b.getY()); maxZ = Math.max(maxZ, b.getZ());
        }
        double off = l.offset;
        return new net.minecraft.world.phys.AABB(minX - 0.5, minY + off - 2, minZ - 0.5, maxX + 1.5, maxY + off + 3, maxZ + 1.5);
    }

    /** A player leaving (or saving and quitting) while riding: set the lift down now, with them on it, before they're saved. */
    public static void playerLeaving(ServerPlayer sp) {
        Map<BlockPos, Lift> act = ACTIVE.get(sp.serverLevel());
        if (act == null) return;
        for (Lift l : new ArrayList<>(act.values())) {
            if (l.blocks.isEmpty() || !riderBox(l).contains(sp.position())) continue;
            try { finish(l); } catch (Throwable t) { TedPhysics.LOG.error("Lift stop failed", t); }
            TestTools.log("lift set down because a rider left");
        }
    }

    // A lift that just stopped keeps its moving copy for a few ticks, held still, over the plain blocks it was turned
    // back into, so the client has drawn the new blocks before the moving copy vanishes (no blink).
    record Retiring(ServerSubLevel sub, Vector3d pos, Quaterniond q, int[] ticks) {}
    private static final Map<ServerLevel, List<Retiring>> RETIRING = new WeakHashMap<>();

    private static void tickRetiring(ServerLevel level) {
        List<Retiring> list = RETIRING.get(level);
        if (list == null || list.isEmpty()) return;
        for (var it = list.iterator(); it.hasNext(); ) {
            Retiring r = it.next();
            boolean done = r.sub.isRemoved() || --r.ticks[0] <= 0;
            if (!done) {
                try {
                    RigidBodyHandle rb = RigidBodyHandle.of(r.sub);
                    Wake.teleport(rb, r.pos, r.q);
                    Wake.setVelocity(rb, new Vector3d(), new Vector3d());
                } catch (Throwable t) { done = true; }
            }
            if (done) {
                it.remove();
                removeSub(level, r.sub);
            }
        }
    }

    private static void removeSub(ServerLevel level, ServerSubLevel sub) {
        if (sub.isRemoved()) { OWNED.remove(sub); return; }
        TreeService.ownRemoval(sub);
        try {
            SubLevelContainer.getContainer(level).removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
        } catch (Throwable t) {
            TedPhysics.LOG.warn("Lift: could not remove its physics object: {}", t.toString());
        }
        OWNED.remove(sub);
    }

    /** Put the carriage back as plain blocks at the last whole block it reached. */
    static void finish(Lift l) {
        ServerLevel level = l.level;
        Map<BlockPos, Lift> active = ACTIVE.get(level);
        if (active != null) active.remove(l.pulley);
        if (l.sub.isRemoved()) return;
        int k = l.step;
        if (l.map.isEmpty()) mapPlot(l, l.sub.logicalPose());
        if (l.dir > 0 && l.target != l.step) {
            // Stopped mid-block while winding in: the rope cell we took back gets its rope again.
            BlockPos r = l.basket.above(l.target);
            if (level.getBlockState(r).canBeReplaced())
                level.setBlock(r, Content.ROPE.get().defaultBlockState().setValue(RopeBlock.SPOOLED, true), 3);
        }
        record Moved(BlockPos to, BlockState state, CompoundTag tag) {}
        List<Moved> moved = new ArrayList<>();
        var reg = level.registryAccess();
        for (long[] e : l.map) {
            BlockPos local = BlockPos.of(e[0]);
            BlockState s = level.getBlockState(local);
            if (s.isAir()) continue;
            BlockEntity be = level.getBlockEntity(local);
            CompoundTag tag = null;
            if (be != null) {
                tag = be.saveWithFullMetadata(reg);
                if (be instanceof Container c) c.clearContent(); // the copy below keeps the contents
            }
            moved.add(new Moved(BlockPos.of(e[1]).above(k), s, tag));
        }
        // Who's riding (players too): set them back down on the floor once it's plain blocks again, so nobody ends up
        // inside the floor, under it, or slid off when the carriage stops.
        record Rider(net.minecraft.world.entity.Entity e, double top) {}
        List<Rider> riders = new ArrayList<>();
        if (!l.blocks.isEmpty()) {
            double off = l.offset;
            net.minecraft.world.phys.AABB box = riderBox(l);
            for (net.minecraft.world.entity.Entity e : level.getEntities((net.minecraft.world.entity.Entity) null, box,
                    en -> !en.isPassenger() && !en.isSpectator())) {
                boolean player = e instanceof net.minecraft.world.entity.player.Player;
                double top = surfaceUnder(l, e, off, player ? 1.6 : 0.9, player ? 1.2 : 0.5);
                if (!Double.isNaN(top)) riders.add(new Rider(e, top - off + k));
            }
        }
        PlacedBlocks placed = PlacedBlocks.get(level);
        LongOpenHashSet carriage = new LongOpenHashSet();
        for (Moved mv : moved) {
            BlockState there = level.getBlockState(mv.to);
            boolean wet = there.getFluidState().isSourceOfType(net.minecraft.world.level.material.Fluids.WATER);
            if (!there.isAir() && !(there.getBlock() instanceof RopeBlock) && !(there.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock))
                level.destroyBlock(mv.to, true);
            BlockState put = mv.state;
            if (put.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED))
                put = put.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, wet);
            level.setBlock(mv.to, put, 2 | 16);
            if (mv.tag != null) {
                BlockEntity nb = level.getBlockEntity(mv.to);
                if (nb != null) {
                    try { nb.loadWithComponents(mv.tag, reg); nb.setChanged(); } catch (Throwable ignored) {}
                }
            }
            placed.add(mv.to);
            carriage.add(mv.to.asLong());
        }
        for (Moved mv : moved) {
            level.blockUpdated(mv.to, mv.state.getBlock());
            level.sendBlockUpdated(mv.to, mv.state, mv.state, 3);
        }
        // The plain blocks go out to the client first, then the moving copy is removed in the same tick: no physics
        // step ever sees the two overlapping (that overlap made Sable: Destructive throw a "shockwave").
        removeSub(level, l.sub);
        for (Rider r : riders) {
            net.minecraft.world.entity.Entity e = r.e;
            double y = r.top + 0.01;
            if (e instanceof ServerPlayer sp) {
                sp.connection.teleport(sp.getX(), y, sp.getZ(), sp.getYRot(), sp.getXRot());
            } else {
                e.teleportTo(e.getX(), y, e.getZ());
            }
            e.setDeltaMovement(e.getDeltaMovement().multiply(0, 0, 0));
            e.resetFallDistance();
            e.setOnGround(true);
        }
        TestTools.log("lift set down " + riders.size() + " rider(s)");
        // Remember the placed blocks it's resting against, so next trip doesn't take them along.
        BlockPos newBasket = l.basket.above(k);
        LongOpenHashSet outside = new LongOpenHashSet();
        for (long c : carriage) {
            BlockPos p = BlockPos.of(c);
            for (Direction d : Direction.values()) {
                long n = p.relative(d).asLong();
                if (!carriage.contains(n) && (placed.isPlaced(n) || builtLooking(level.getBlockState(BlockPos.of(n))))) outside.add(n);
            }
        }
        Memory mem = Memory.get(level);
        mem.outside.remove(l.basket.asLong());
        if (!outside.isEmpty()) mem.outside.put(newBasket.asLong(), outside);
        mem.setDirty();
        level.playSound(null, newBasket, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8f, 0.6f);
        String why = l.why != null ? l.why : "tedphysics.lift.stopped";
        say(l.operator, why, l.ropeLen - k, l.pulleyTier.title(), l.pulleyTier.depth());
        TestTools.log("lift stopped at " + newBasket.toShortString() + " moved " + k + " rope " + (l.ropeLen - k) + " blocks " + moved.size()
                + " reason " + why);
    }

    /** Server stopping: set every moving lift down where it is. */
    private static boolean stopping;

    public static void stopAll() {
        stopping = true;
        for (var e : RETIRING.entrySet()) {
            for (Retiring r : e.getValue()) removeSub(e.getKey(), r.sub);
            e.getValue().clear();
        }
        for (Map<BlockPos, Lift> m : ACTIVE.values()) {
            for (Lift l : new ArrayList<>(m.values())) {
                try { finish(l); } catch (Throwable t) { TedPhysics.LOG.error("Lift stop failed", t); }
            }
        }
        stopping = false;
    }

    /** Does this connected build hang from a rope (a basket with rope or a pulley right above it)? */
    /**
     * Within a connected structure, the parts that are lift carriages hanging on rope: they're held by the rope, so
     * the structural check leaves them out (and the structure the pulley hangs from is judged on its own).
     */
    public static LongOpenHashSet hangingCarriages(ServerLevel level, it.unimi.dsi.fastutil.longs.LongSet comp) {
        LongOpenHashSet all = new LongOpenHashSet();
        for (var it = comp.iterator(); it.hasNext(); ) {
            BlockPos p = BlockPos.of(it.nextLong());
            if (!Content.isBasket(level.getBlockState(p)) || all.contains(p.asLong())) continue;
            BlockPos q = p.above();
            int n = 0;
            while (n < 400 && Content.isRope(level.getBlockState(q))) { q = q.above(); n++; }
            if (!Content.isPulley(level.getBlockState(q))) continue;
            LongOpenHashSet outside = Memory.get(level).outside.getOrDefault(p.asLong(), new LongOpenHashSet());
            List<BlockPos> c = gather(level, p, q.getY(), 4096, outside);
            if (c == null) continue;
            for (BlockPos b : c) all.add(b.asLong());
        }
        return all;
    }

    public static boolean hangs(ServerLevel level, it.unimi.dsi.fastutil.longs.LongSet comp) {
        for (var it = comp.iterator(); it.hasNext(); ) {
            BlockPos p = BlockPos.of(it.nextLong());
            if (!Content.isBasket(level.getBlockState(p))) continue;
            BlockState above = level.getBlockState(p.above());
            if (Content.isRope(above) || Content.isPulley(above)) return true;
        }
        return false;
    }

    @SuppressWarnings("unused")
    private static final LongArrayList UNUSED = null;
}
