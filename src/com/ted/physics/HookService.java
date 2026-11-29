package com.ted.physics;

import com.ted.physics.net.HookPayload;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Log Hook: while right-click is held, the hooked object is tethered about 1.5 blocks behind the player and dragged
 * along the ground. Leaves that scrape against things snap off (sometimes dropping sticks), and grass, flowers and
 * brush in its path get flattened.
 */
public final class HookService {
    public static final double TETHER = 1.5;

    static final class Hook {
        final ServerSubLevel sub;
        final Vec3 localAttach; // attach point in the object's own (plot) coordinates
        long lastTick;
        int stuck;
        int strain;
        long lastHop;
        Hook(ServerSubLevel sub, Vec3 localAttach, long now) { this.sub = sub; this.localAttach = localAttach; this.lastTick = now; }
    }

    private static final Map<UUID, Hook> HOOKS = new HashMap<>();

    private HookService() {}

    /** Is this player the one dragging this object? */
    public static boolean isHookedBy(ServerSubLevel sub, java.util.UUID player) {
        Hook h = HOOKS.get(player);
        return h != null && h.sub == sub;
    }

    public static boolean isHooked(ServerSubLevel sub) {
        for (Hook h : HOOKS.values()) if (h.sub == sub) return true;
        return false;
    }

    public static void start(ServerPlayer p, ServerSubLevel sub) {
        Vec3 attach = nearestBlockLocal(p.serverLevel(), sub, p.getEyePosition());
        Hook h = new Hook(sub, attach, p.serverLevel().getGameTime());
        HOOKS.put(p.getUUID(), h);
        send(p, h);
    }

    public static void stop(ServerPlayer p) {
        if (HOOKS.remove(p.getUUID()) != null) {
            PacketDistributor.sendToPlayersNear(p.serverLevel(), null, p.getX(), p.getY(), p.getZ(), 96,
                    new HookPayload(p.getId(), false, 0, 0, 0));
        }
    }

    private static Vec3 attachWorld(Hook h) {
        if (h.localAttach == null) {
            Vector3dc c = h.sub.logicalPose().position();
            return new Vec3(c.x(), c.y(), c.z());
        }
        return h.sub.logicalPose().transformPosition(h.localAttach);
    }

    /** Called every tick while the player holds right-click with the hook. Returns false if the hook let go. */
    public static boolean pull(ServerPlayer p) {
        Hook h = HOOKS.get(p.getUUID());
        if (h == null) return false;
        ServerLevel level = p.serverLevel();
        h.lastTick = level.getGameTime();
        ServerSubLevel sub = h.sub;
        if (sub.isRemoved()) { stop(p); return false; }
        Vec3 attach = attachWorld(h);
        Vec3 hand = p.position().add(0, 1.0, 0);
        double dist = hand.distanceTo(attach);
        if (dist > 12) { stop(p); return false; }

        // Tether: keep the attach point about 3 blocks from the player, dragged along the ground.
        Vector3d toward = new Vector3d(hand.x - attach.x, 0, hand.z - attach.z);
        double horiz = toward.length();
        double slack = horiz - TETHER;
        try {
            RigidBodyHandle rb = RigidBodyHandle.of(sub);
            if (rb == null || !rb.isValid()) return true;
            double mass = 1000;
            try { mass = Math.max(1, sub.getMassTracker().getMass()); } catch (Throwable ignored) {}
            double strength = Math.max(0.6, Math.min(1.0, 6000.0 / mass));
            Vector3dc v = sub.latestLinearVelocity;
            Vector3dc w = sub.latestAngularVelocity;
            // Taut rope: once past the tether length, the log follows at whatever speed closes the gap.
            double hSpeed = Math.sqrt(v.x() * v.x() + v.z() * v.z());
            Vector3d dv;
            if (touching(level, sub, p)) {
                // Standing on it or pressed against it: pulling now would just drag it along under the
                // player (who rides it), a runaway loop. Hold it still instead until they step clear.
                dv = new Vector3d(-v.x(), Math.min(0, -v.y()), -v.z()).mul(0.4);
                h.stuck = 0;
            } else {
                Vector3d desired = slack <= 0.05 ? new Vector3d()
                        : toward.normalize(new Vector3d()).mul(Math.min(6.0, slack * 6.0) * strength);
                dv = new Vector3d(desired.x - v.x(), 0, desired.z - v.z()).mul(slack > 0.05 ? 0.45 : 0.3);
                if (v.y() > 1.0) dv.y = -(v.y() - 1.0) * 0.5; // never let the rope lift it
                // Stuck against a step? A small hop, at most every 2 seconds.
                if (slack > 0.5 && hSpeed < 0.25) h.stuck++; else h.stuck = Math.max(0, h.stuck - 2);
                long now = level.getGameTime();
                if (h.stuck > 15 && now - h.lastHop > 40) { dv.y = 3.0; h.stuck = 0; h.lastHop = now; }
            }
            // Rope slips off if it's been badly overstretched for over a second (log wedged, can't follow).
            if (slack > 1.2) h.strain++; else h.strain = Math.max(0, h.strain - 2);
            if (h.strain > 25) {
                level.playSound(null, attach.x, attach.y, attach.z, net.minecraft.sounds.SoundEvents.LEASH_KNOT_BREAK,
                        net.minecraft.sounds.SoundSource.PLAYERS, 1f, 0.8f);
                stop(p);
                return false;
            }
            // Damp spinning hard so it slides instead of tumbling.
            Vector3d dw = new Vector3d(w).mul(-0.4);
            // Don't poke a resting body with nothing (the physics engine dislikes touching sleeping bodies).
            if (dv.lengthSquared() > 1e-4 || dw.lengthSquared() > 1e-4) rb.addLinearAndAngularVelocity(dv, dw);
            if (level.getGameTime() % 4 == 0) {
                if (hSpeed > 0.3) scrape(level, sub, v, true);
                else if (slack > 0.5) scrape(level, sub, new Vector3d(toward).normalize(), false); // hung up: clear the way
            }
        } catch (Throwable ignored) {
        }
        if (level.getGameTime() % 2 == 0) send(p, h);
        return true;
    }

    /**
     * While dragging: leaves on the object that hit something snap off (no effect on movement), sometimes dropping
     * a stick; plants on the ground under and around the object get flattened.
     */
    private static void scrape(ServerLevel level, ServerSubLevel sub, Vector3dc vel, boolean moving) {
        var plot = sub.getPlot();
        if (plot == null) return;
        var bb = plot.getBoundingBox();
        long volume = (long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1);
        if (volume > 6000) return;
        Pose3dc pose = sub.logicalPose();
        Vec3 dir = new Vec3(vel.x(), vel.y(), vel.z());
        dir = dir.lengthSqr() > 1e-4 ? dir.normalize() : Vec3.ZERO;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int snapped = 0, flattened = 0;
        for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
            m.set(x, y, z);
            BlockState s = level.getBlockState(m);
            if (s.isAir()) continue;
            Vec3 world = pose.transformPosition(new Vec3(x + 0.5, y + 0.5, z + 0.5));
            BlockPos here = BlockPos.containing(world);
            BlockPos ahead = BlockPos.containing(world.add(dir.scale(0.6)));
            // Flatten plants the object passes through or rests on.
            if (flattened < 12) {
                for (BlockPos wp : new BlockPos[]{here, ahead, here.below()}) {
                    BlockState ws = level.getBlockState(wp);
                    if (isBrush(ws)) {
                        level.destroyBlock(wp, true);
                        flattened++;
                    }
                }
            }
            // Neighboring trees' leaves it pushes into break, so a dragged log can't hang up in a canopy.
            if (snapped < 10) {
                BlockState ws = level.getBlockState(ahead);
                if (ws.is(BlockTags.LEAVES) && !PlacedBlocks.get(level).isPlaced(ahead)) {
                    level.destroyBlock(ahead, level.random.nextFloat() < 0.3f);
                    snapped++;
                    continue;
                }
            }
            // Leaves that scrape against something solid snap off.
            if (moving && snapped < 6 && s.is(BlockTags.LEAVES)) {
                if (isSolid(level, here) || isSolid(level, ahead)) {
                    BlockPos plotPos = m.immutable();
                    level.setBlock(plotPos, Blocks.AIR.defaultBlockState(), 3);
                    level.levelEvent(2001, here, Block.getId(s));
                    if (level.random.nextFloat() < 0.35f) {
                        ItemEntity stick = new ItemEntity(level, world.x, world.y, world.z,
                                new ItemStack(Items.STICK, 1 + level.random.nextInt(2)));
                        stick.setDefaultPickUpDelay();
                        level.addFreshEntity(stick);
                    }
                    snapped++;
                }
            }
        }
    }

    private static boolean isBrush(BlockState s) {
        if (s.isAir() || !s.getFluidState().isEmpty()) return false;
        return s.is(BlockTags.REPLACEABLE_BY_TREES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)
                || s.is(BlockTags.SMALL_FLOWERS) || (s.canBeReplaced() && !s.is(Blocks.SNOW));
    }

    private static boolean isSolid(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.isAir() || s.is(BlockTags.LEAVES) || isBrush(s)) return false;
        return !s.getCollisionShape(level, pos).isEmpty();
    }

    /** Is the player standing on, or pressed against, the hooked object? */
    private static boolean touching(ServerLevel level, ServerSubLevel sub, ServerPlayer p) {
        try {
            if (sub.getPlot() == null) return false;
            Pose3dc pose = sub.logicalPose();
            double x = p.getX(), y = p.getY(), z = p.getZ();
            double[][] pts = {
                    {0, -0.2, 0}, {0.3, -0.2, 0.3}, {-0.3, -0.2, -0.3}, {0.3, -0.2, -0.3}, {-0.3, -0.2, 0.3},
                    {0.6, 0.3, 0}, {-0.6, 0.3, 0}, {0, 0.3, 0.6}, {0, 0.3, -0.6},
                    {0.6, 1.1, 0}, {-0.6, 1.1, 0}, {0, 1.1, 0.6}, {0, 1.1, -0.6}};
            for (double[] o : pts) {
                Vec3 local = pose.transformPositionInverse(new Vec3(x + o[0], y + o[1], z + o[2]));
                if (!level.getBlockState(BlockPos.containing(local)).isAir()) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /** The object's block nearest to a point, in the object's own coordinates (for the rope's attach point). */
    private static Vec3 nearestBlockLocal(ServerLevel level, ServerSubLevel sub, Vec3 from) {
        try {
            var plot = sub.getPlot();
            var bb = plot.getBoundingBox();
            long volume = (long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1);
            if (volume > 20000) return null;
            Pose3dc pose = sub.logicalPose();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            Vec3 best = null;
            double bestD = Double.MAX_VALUE;
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                m.set(x, y, z);
                BlockState s = level.getBlockState(m);
                if (s.isAir() || s.is(BlockTags.LEAVES)) continue; // hook the wood, not the leaves
                Vec3 local = new Vec3(x + 0.5, y + 0.5, z + 0.5);
                double d = pose.transformPosition(local).distanceToSqr(from);
                if (d < bestD) { bestD = d; best = local; }
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void send(ServerPlayer p, Hook h) {
        Vec3 a = attachWorld(h);
        PacketDistributor.sendToPlayersNear(p.serverLevel(), null, p.getX(), p.getY(), p.getZ(), 96,
                new HookPayload(p.getId(), true, a.x, a.y, a.z));
    }

    /** Let go of hooks whose player stopped holding the button (switched items, logged out, etc.). */
    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        for (Iterator<Map.Entry<UUID, Hook>> it = HOOKS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Hook> e = it.next();
            if (e.getValue().sub.getLevel() != level) continue;
            if (now - e.getValue().lastTick > 5) {
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
                it.remove();
                if (p != null) PacketDistributor.sendToPlayersNear(p.serverLevel(), null, p.getX(), p.getY(), p.getZ(), 96,
                        new HookPayload(p.getId(), false, 0, 0, 0));
            }
        }
    }
}
