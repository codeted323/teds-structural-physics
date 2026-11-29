package com.ted.physics;

import com.ted.physics.net.HookPayload;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Log Hook: a stick on a rope. The hooked point follows the player at rope length; the rest of the log trails
 * behind in a straight line and rests on the ground. The physics engine doesn't push it around while it's hooked:
 * every tick the log is placed exactly where a dragged log would be, with zero speed, so it can never be flung.
 *
 * - Steps up to 2 blocks high get dragged over; anything taller stops it.
 * - It never rises above the player's head; one end (or the middle, on a bump) always rests on something.
 * - Leaves never stop it: the log's own leaves come off when hooked, and any leaves it's pulled into break.
 * - Hooked near the middle it's slower and swings into line behind you.
 */
public final class HookService {
    public static final double TETHER = 1.5;
    static final double MAX_LIFT = 2.0;

    static final class Hook {
        final ServerSubLevel sub;
        final Vector3d hLocal;   // hooked point on the log's centre line (plot space)
        final Vector3d fLocal;   // far end of the log
        final double lenF;       // hooked point -> far end
        final double lenN;       // hooked point -> near end (0 if hooked at an end)
        final double middle;     // 0 = hooked at an end, 1 = right in the middle
        long lastTick;
        int ticks;
        int blocked;
        Hook(ServerSubLevel sub, Vector3d h, Vector3d f, double lenF, double lenN, double middle, long now) {
            this.sub = sub; this.hLocal = h; this.fLocal = f; this.lenF = lenF; this.lenN = lenN; this.middle = middle; this.lastTick = now;
        }
    }

    private static final Map<UUID, Hook> HOOKS = new HashMap<>();

    private HookService() {}

    public static boolean isHookedBy(ServerSubLevel sub, UUID player) {
        Hook h = HOOKS.get(player);
        return h != null && h.sub == sub;
    }

    public static boolean isHooked(ServerSubLevel sub) {
        for (Hook h : HOOKS.values()) if (h.sub == sub) return true;
        return false;
    }

    /** Hook an object. Returns false if it can't be hooked (still falling, too big, no wood in it). */
    public static boolean start(ServerPlayer p, ServerSubLevel sub) {
        if (TreeService.isFalling(sub) || isHooked(sub)) return false;
        ServerLevel level = p.serverLevel();
        List<Vector3d> wood = woodBlocks(level, sub);
        if (wood == null || wood.isEmpty() || wood.size() > 400) return false;
        // The log's centre line: the two blocks farthest apart.
        Vector3d centroid = new Vector3d();
        for (Vector3d w : wood) centroid.add(w);
        centroid.div(wood.size());
        Vector3d a = far(wood, centroid), b = far(wood, a);
        // Hook point: the wood block nearest the player's eyes, projected onto the centre line.
        Pose3dc pose = sub.logicalPose();
        Vec3 eye = p.getEyePosition();
        Vector3d eyeLocal = pose.transformPositionInverse(new Vector3d(eye.x, eye.y, eye.z), new Vector3d());
        Vector3d hook = far(wood, eyeLocal, true);
        Vector3d ab = new Vector3d(b).sub(a);
        double len = ab.length();
        double s = len < 1e-6 ? 0 : Math.max(0, Math.min(1, new Vector3d(hook).sub(a).dot(ab) / (len * len)));
        Vector3d h = new Vector3d(a).add(new Vector3d(ab).mul(s));
        Vector3d f = s <= 0.5 ? new Vector3d(b) : new Vector3d(a);
        double lenF = h.distance(f), lenN = len - lenF;
        double middle = len < 1e-6 ? 0 : 1 - Math.abs(2 * s - 1);
        Hook hk = new Hook(sub, h, f, lenF, lenN, middle, level.getGameTime());
        HOOKS.put(p.getUUID(), hk);
        send(p, hk);
        return true;
    }

    public static void stop(ServerPlayer p) {
        Hook h = HOOKS.remove(p.getUUID());
        if (h != null) {
            settle(h);
            PacketDistributor.sendToPlayersNear(p.serverLevel(), null, p.getX(), p.getY(), p.getZ(), 96,
                    new HookPayload(p.getId(), false, 0, 0, 0));
        }
    }

    /** Let go: no speed at all, it just lies where it is. */
    private static void settle(Hook h) {
        try {
            RigidBodyHandle rb = RigidBodyHandle.of(h.sub);
            if (rb != null && rb.isValid()) {
                Wake.addVelocity(rb, new Vector3d(h.sub.latestLinearVelocity).negate(),
                        new Vector3d(h.sub.latestAngularVelocity).negate());
            }
        } catch (Throwable ignored) {}
    }

    private static Vec3 attachWorld(Hook h) {
        return h.sub.logicalPose().transformPosition(new Vec3(h.hLocal.x, h.hLocal.y, h.hLocal.z));
    }

    /** Called every tick while the player holds right-click with the hook. Returns false if the hook let go. */
    public static boolean pull(ServerPlayer p) {
        Hook h = HOOKS.get(p.getUUID());
        if (h == null) return false;
        ServerLevel level = p.serverLevel();
        h.lastTick = level.getGameTime();
        h.ticks++;
        ServerSubLevel sub = h.sub;
        if (sub.isRemoved()) { stop(p); return false; }
        RigidBodyHandle rb;
        try {
            rb = RigidBodyHandle.of(sub);
            if (rb == null || !rb.isValid()) { stop(p); return false; }
        } catch (Throwable t) { stop(p); return false; }

        Pose3dc pose = sub.logicalPose();
        Vector3d hW = pose.transformPosition(new Vector3d(h.hLocal), new Vector3d());
        Vector3d fW = pose.transformPosition(new Vector3d(h.fLocal), new Vector3d());
        Vector3d player = new Vector3d(p.getX(), p.getY(), p.getZ());
        double dx = player.x - hW.x, dz = player.z - hW.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        if (horiz > 10) { stop(p); return false; }

        // Second tick: the leaves come off (the body is awake now, so it's safe to change its shape).
        if (h.ticks == 2) { Wake.wake(rb); stripLeaves(level, sub); Wake.wake(rb); }

        boolean moved = false;
        if (horiz > TETHER && !standingOn(level, sub, p)) {
            double step = Math.min(horiz - TETHER, 0.5 * (1 - 0.45 * h.middle));
            Vector3d target = new Vector3d(hW.x + dx / horiz * step, hW.y, hW.z + dz / horiz * step);
            Placement pl = place(level, h, hW, fW, target, player);
            if (pl != null) {
                moveTo(rb, sub, h, pl);
                moved = true;
                h.blocked = 0;
            } else {
                h.blocked++;
            }
        }
        if (!moved) {
            // Hold it still exactly where it is.
            Wake.addVelocity(rb, new Vector3d(sub.latestLinearVelocity).negate(), new Vector3d(sub.latestAngularVelocity).negate());
        }
        // Wedged and still being pulled hard: the rope slips off.
        if (h.blocked > 30 && horiz > TETHER + 1.0) {
            level.playSound(null, hW.x, hW.y, hW.z, SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
            stop(p);
            return false;
        }
        if (level.getGameTime() % 2 == 0) send(p, h);
        return true;
    }

    record Placement(Vector3d h, Vector3d dir) {}

    /**
     * Where the log ends up if its hooked point moves to (target.x, target.z): the hooked point rests on the ground
     * there (dragged up steps of up to 2), and the log trails behind toward its far end, lying on the highest thing
     * beneath it. Returns null if it can't go there (wall too tall, too steep, or would end up over the player).
     */
    private static Placement place(ServerLevel level, Hook h, Vector3d hW, Vector3d fW, Vector3d target, Vector3d player) {
        double curBottom = hW.y - 0.5;
        double g = groundTop(level, target.x, target.z, curBottom);
        if (Double.isNaN(g)) return null;                      // wall taller than the lift limit
        double y = g + 0.5;
        if (y > hW.y + 0.05) {
            // A step ahead: lift the hooked end in place first, then drag it over (no clipping into the step).
            target.x = hW.x;
            target.z = hW.z;
            y = Math.min(y, hW.y + 0.35);
        } else {
            y = Math.max(y, hW.y - 0.6); // drop down smoothly
        }
        if (y > player.y + 1.6) return null;                   // never over the player's head
        Vector3d hNew = new Vector3d(target.x, y, target.z);

        // Trail direction: from the new hooked point back toward where the far end is now.
        Vector3d u = new Vector3d(fW.x - hNew.x, 0, fW.z - hNew.z);
        if (u.lengthSquared() < 1e-6) u.set(hNew.x - player.x, 0, hNew.z - player.z);
        if (u.lengthSquared() < 1e-6) u.set(1, 0, 0);
        u.normalize();

        // Rest the log on the terrain: pick the slope so the whole length sits on or above the ground.
        double slope = 0;
        for (int pass = 0; pass < 2; pass++) {
            double reachF = h.lenF / Math.sqrt(1 + slope * slope);
            double reachN = h.lenN / Math.sqrt(1 + slope * slope);
            double lo = -2.0, hi = 2.0;
            for (double t = 0.5; t <= reachF + 0.01; t += 0.5) {
                double gt = groundBelow(level, hNew.x + u.x * t, hNew.z + u.z * t, hNew.y + MAX_LIFT);
                if (Double.isNaN(gt)) return null;
                lo = Math.max(lo, (gt + 0.5 - hNew.y) / t);
            }
            for (double t = 0.5; t <= reachN + 0.01; t += 0.5) {
                double gt = groundBelow(level, hNew.x - u.x * t, hNew.z - u.z * t, hNew.y + MAX_LIFT);
                if (Double.isNaN(gt)) return null;
                hi = Math.min(hi, (hNew.y - gt - 0.5) / t);
            }
            if (lo > hi) {
                // A bump under the near side: lift the hooked point a bit (within the lift limit) and try again.
                if (hNew.y + 0.25 > hW.y + 0.35 || hNew.y + 0.25 > player.y + 1.6) return null;
                hNew.y += 0.25;
                pass--;
                if (hNew.y - (g + 0.5) > MAX_LIFT) return null;
                continue;
            }
            slope = lo;
        }
        if (slope > 1.4) return null; // would have to stand up on end: too steep, it's stuck
        Vector3d dir = new Vector3d(u.x, slope, u.z).normalize();
        clearPath(level, hNew, dir, h.lenF, h.lenN);
        return new Placement(hNew, dir);
    }

    /** Put the log at a placement, keeping its roll, with no speed. */
    private static void moveTo(RigidBodyHandle rb, ServerSubLevel sub, Hook h, Placement pl) {
        Pose3dc pose = sub.logicalPose();
        Quaterniond q = new Quaterniond(pose.orientation());
        Vector3d along = new Vector3d(h.fLocal).sub(h.hLocal);
        if (along.lengthSquared() > 1e-6) {
            Vector3d cur = q.transform(new Vector3d(along)).normalize();
            Quaterniond turn = new Quaterniond().rotationTo(cur, pl.dir);
            q = turn.mul(q, new Quaterniond());
        }
        Vector3dc rp = pose.rotationPoint();
        Vector3d off = q.transform(new Vector3d(h.hLocal).sub(rp));
        Vector3d pos = new Vector3d(pl.h).sub(off);
        Wake.teleport(rb, pos, q);
        Wake.addVelocity(rb, new Vector3d(sub.latestLinearVelocity).negate(), new Vector3d(sub.latestAngularVelocity).negate());
    }

    /**
     * Top of the ground at (x, z): the highest solid block from 2 blocks above `bottom` down to 6 below.
     * Leaves and plants don't count. NaN if the column is solid right at the lift limit (a wall).
     */
    private static double groundTop(ServerLevel level, double x, double z, double bottom) {
        int top = (int) Math.floor(bottom + MAX_LIFT);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = top; y >= top - 8; y--) {
            m.set(Math.floor(x), y, Math.floor(z));
            BlockState s = level.getBlockState(m);
            if (s.isAir() || s.is(BlockTags.LEAVES) || isBrush(s)) continue;
            var shape = s.getCollisionShape(level, m);
            if (shape.isEmpty()) continue;
            if (y == top) return Double.NaN;
            return y + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return bottom - 6;
    }

    /** Top of the highest solid block at (x, z) from height `from` down 12 blocks. NaN if `from` itself is solid. */
    private static double groundBelow(ServerLevel level, double x, double z, double from) {
        int top = (int) Math.floor(from);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = top; y >= top - 12; y--) {
            m.set(Math.floor(x), y, Math.floor(z));
            BlockState s = level.getBlockState(m);
            if (s.isAir() || s.is(BlockTags.LEAVES) || isBrush(s)) continue;
            var shape = s.getCollisionShape(level, m);
            if (shape.isEmpty()) continue;
            if (y == top) return Double.NaN;
            return y + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return from - 13;
    }

    /** Leaves and brush where the log now lies break / get flattened. */
    private static void clearPath(ServerLevel level, Vector3d h, Vector3d dir, double lenF, double lenN) {
        PlacedBlocks placed = PlacedBlocks.get(level);
        int n = 0;
        for (double t = -lenN; t <= lenF + 0.01 && n < 12; t += 0.5) {
            for (double up : new double[]{-0.4, 0.0, 0.4}) {
                BlockPos p = BlockPos.containing(h.x + dir.x * t, h.y + dir.y * t + up, h.z + dir.z * t);
                BlockState s = level.getBlockState(p);
                if (s.isAir()) continue;
                if ((s.is(BlockTags.LEAVES) && !placed.isPlaced(p)) || isBrush(s)) {
                    level.destroyBlock(p, level.random.nextFloat() < 0.25f);
                    n++;
                }
            }
        }
    }

    private static void stripLeaves(ServerLevel level, ServerSubLevel sub) {
        try {
            var plot = sub.getPlot();
            if (plot == null) return;
            var bb = plot.getBoundingBox();
            Pose3dc pose = sub.logicalPose();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            int n = 0;
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                m.set(x, y, z);
                BlockState s = level.getBlockState(m);
                if (!s.is(BlockTags.LEAVES)) continue;
                level.setBlock(m, Blocks.AIR.defaultBlockState(), 3);
                if (n++ % 4 == 0) {
                    Vec3 w = pose.transformPosition(new Vec3(x + 0.5, y + 0.5, z + 0.5));
                    level.levelEvent(2001, BlockPos.containing(w), Block.getId(s));
                    if (level.random.nextFloat() < 0.25f) {
                        ItemEntity stick = new ItemEntity(level, w.x, w.y, w.z, new ItemStack(Items.STICK));
                        stick.setDefaultPickUpDelay();
                        level.addFreshEntity(stick);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isBrush(BlockState s) {
        if (s.isAir() || !s.getFluidState().isEmpty()) return false;
        return s.is(BlockTags.REPLACEABLE_BY_TREES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)
                || s.is(BlockTags.SMALL_FLOWERS) || (s.canBeReplaced() && !s.is(Blocks.SNOW));
    }

    /** Is the player standing on the hooked object? (Moving it then would carry them along with it.) */
    private static boolean standingOn(ServerLevel level, ServerSubLevel sub, ServerPlayer p) {
        try {
            Pose3dc pose = sub.logicalPose();
            for (double[] o : new double[][]{{0, 0}, {0.3, 0.3}, {-0.3, -0.3}, {0.3, -0.3}, {-0.3, 0.3}}) {
                Vec3 local = pose.transformPositionInverse(new Vec3(p.getX() + o[0], p.getY() - 0.2, p.getZ() + o[1]));
                BlockState s = level.getBlockState(BlockPos.containing(local));
                if (!s.isAir() && !s.is(BlockTags.LEAVES)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /** Plot-space centres of the object's non-leaf blocks, or null if it's too big to drag. */
    private static List<Vector3d> woodBlocks(ServerLevel level, ServerSubLevel sub) {
        try {
            var plot = sub.getPlot();
            if (plot == null) return null;
            var bb = plot.getBoundingBox();
            long volume = (long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1);
            if (volume > 120000) return null;
            List<Vector3d> out = new ArrayList<>();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                m.set(x, y, z);
                BlockState s = level.getBlockState(m);
                if (s.isAir() || s.is(BlockTags.LEAVES)) continue;
                out.add(new Vector3d(x + 0.5, y + 0.5, z + 0.5));
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Vector3d far(List<Vector3d> pts, Vector3d from) { return far(pts, from, false); }

    private static Vector3d far(List<Vector3d> pts, Vector3d from, boolean nearest) {
        Vector3d best = pts.get(0);
        double bd = nearest ? Double.MAX_VALUE : -1;
        for (Vector3d v : pts) {
            double d = v.distanceSquared(from);
            if (nearest ? d < bd : d > bd) { bd = d; best = v; }
        }
        return best;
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
                settle(e.getValue());
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
                it.remove();
                if (p != null) PacketDistributor.sendToPlayersNear(p.serverLevel(), null, p.getX(), p.getY(), p.getZ(), 96,
                        new HookPayload(p.getId(), false, 0, 0, 0));
            }
        }
    }
}
