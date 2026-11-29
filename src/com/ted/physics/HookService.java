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
        Vector3d heldPos; Quaterniond heldQ; // where it was last put: holding still means staying exactly here
        List<Vector3d> wood;                  // the object's own blocks (plot space), branches and all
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
    static String lastRefusal = "";

    public static boolean start(ServerPlayer p, ServerSubLevel sub) {
        if (TreeService.isFalling(sub)) { lastRefusal = "still falling"; return false; }
        if (isHooked(sub)) { lastRefusal = "already hooked"; return false; }
        ServerLevel level = p.serverLevel();
        List<Vector3d> wood = woodBlocks(level, sub);
        if (wood == null || wood.isEmpty() || wood.size() > 400) {
            lastRefusal = "size " + (wood == null ? "too big a plot" : wood.size() + " blocks");
            return false;
        }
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
        hk.wood = wood;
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
                Wake.stop(rb);
            }
        } catch (Throwable ignored) {}
    }

    /** Tests: where the hooked point is right now, or null. */
    public static Vec3 hookPoint(ServerPlayer p) {
        Hook h = HOOKS.get(p.getUUID());
        return h == null ? null : attachWorld(h);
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
            lastClash = "";
            clearSelf = sub;
            groundOthers = Bodies.around(level, sub, hW, h.lenF + h.lenN + 4);
            Placement pl = place(level, h, hW, fW, target, player);
            if (TestTools.active() && TestTools.hookDebug && h.ticks % 3 == 0) TestTools.log(String.format(
                    "hookdbg t=%d hW=(%.2f,%.2f,%.2f) fW=(%.2f,%.2f,%.2f) v=%.1f player=(%.2f,%.2f,%.2f) -> %s", h.ticks, hW.x, hW.y, hW.z, fW.x, fW.y, fW.z,
                    sub.latestLinearVelocity.length(), player.x, player.y, player.z, pl == null ? "blocked " + lastClash : lastClash + " | " + String.format("h=(%.2f,%.2f,%.2f) dir=(%.2f,%.2f,%.2f)", pl.h.x, pl.h.y, pl.h.z, pl.dir.x, pl.dir.y, pl.dir.z)));
            if (pl != null) {
                moveTo(rb, sub, h, pl);
                moved = true;
                h.blocked = 0;
            } else {
                h.blocked++;
            }
        }
        if (!moved && h.heldPos != null) {
            // Hold it exactly where it was last put. (Cancelling its speed instead fed back on itself and blew up.)
            Wake.teleport(rb, h.heldPos, h.heldQ);
            Wake.stop(rb);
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
        lastLowY = Double.NaN;
        Placement first = placeAt(level, h, hW, fW, target, player, Double.NaN);
        if (first != null) return first;
        if (!Double.isNaN(lastLowY) && lastLowY < hW.y - 0.01) {
            // Over a drop: droop the hooked end only as far as the log can go without catching on the ledge.
            for (double y = lastLowY + 0.1; y <= hW.y + 0.001; y += 0.1) {
                Placement p = placeAt(level, h, hW, fW, target, player, y);
                if (p != null) return p;
            }
        }
        return liftOver(level, h, hW, fW, target, player);
    }

    /**
     * Something's in the way (a step's edge, another trunk): find the smallest lift, within the limit, that gets the
     * log over it, and rise toward that in place, a little each tick. It moves forward again once it's clear.
     */
    private static Placement liftOver(ServerLevel level, Hook h, Vector3d hW, Vector3d fW, Vector3d target, Vector3d player) {
        Vector3d cur = new Vector3d(fW).sub(hW);
        if (cur.lengthSquared() < 1e-6) return null;
        Vector3d curDir = cur.normalize();
        double base = groundTop(level, hW.x, hW.z, hW.y - 0.5);
        if (Double.isNaN(base)) base = hW.y - 0.5;
        for (double lift = 0.2; lift <= MAX_LIFT + 0.15; lift += 0.1) {
            Vector3d test = new Vector3d(target.x, hW.y + lift, target.z);
            if (test.y - 0.5 - base > MAX_LIFT + 0.15) return null;
            double gT = groundTop(level, target.x, target.z, hW.y - 0.5);
            if (test.y > player.y + 2.0 && (Double.isNaN(gT) || test.y > gT + 0.6)) return null; // not raised over your head
            if (clear(level, test, curDir, h.lenF, h.lenN) && clearShape(level, h, test, curDir)) {
                Vector3d up = new Vector3d(hW.x, hW.y + Math.min(lift, 0.3), hW.z);
                return new Placement(up, curDir); // rising in place: at most a sliver of overlap on the way up
            }
        }
        return null;
    }

    private static double lastLowY = Double.NaN;

    private static Placement placeAt(ServerLevel level, Hook h, Vector3d hW, Vector3d fW, Vector3d target, Vector3d player, double forceY) {
        double curBottom = hW.y - 0.5;
        // Ground under the whole end of the log (its front face can be over a step before its centre is).
        Vector3d along0 = new Vector3d(hW.x - fW.x, 0, hW.z - fW.z);
        if (along0.lengthSquared() < 1e-6) along0.set(player.x - hW.x, 0, player.z - hW.z);
        if (along0.lengthSquared() < 1e-6) along0.set(1, 0, 0);
        along0.normalize();
        double g = Double.NEGATIVE_INFINITY;
        for (double[] o : new double[][]{{0, 0}, {0.49, 0}, {0.49, 0.47}, {0.49, -0.47}, {0, 0.47}, {0, -0.47}}) {
            double px = target.x + along0.x * o[0] - along0.z * o[1], pz = target.z + along0.z * o[0] + along0.x * o[1];
            double gi = groundTop(level, px, pz, curBottom);
            if (Double.isNaN(gi)) return null;                 // wall taller than the lift limit
            double gb = groundBelow(level, px, pz, curBottom + MAX_LIFT);
            if (!Double.isNaN(gb)) gi = Math.max(gi, gb);
            g = Math.max(g, gi);
        }
        double y = g + 0.5;
        if (y < hW.y - 0.05) {
            // Ground drops away ahead. A log slid off a ledge stays level until its middle is past the edge,
            // then tips down. (Lowering the end straight away seesaws it and throws the far end up.)
            double mid = (h.lenF - h.lenN) / 2;
            Vector3d back = new Vector3d(fW.x - hW.x, 0, fW.z - hW.z);
            if (back.lengthSquared() > 1e-6) back.normalize();
            double gm = groundTop(level, target.x + back.x * mid, target.z + back.z * mid, hW.y - 0.5);
            if (!Double.isNaN(gm) && gm >= hW.y - 0.6) y = hW.y;
        }
        y = Math.min(y, hW.y + 0.3);
        y = Math.max(y, hW.y - 0.6); // drop down smoothly
        if (Double.isNaN(forceY)) lastLowY = y; else y = forceY;
        if (y > hW.y + 0.01 && y > player.y + 2.0 && y > g + 0.6) return null; // never raised over the player's head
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
            for (double t = 0.5; t <= reachF + 0.5; t = (t + 0.5 > reachF + 0.47 && t < reachF + 0.47) ? reachF + 0.47 : t + 0.5) {
                double gt = Math.max(groundBelow(level, hNew.x + u.x * t, hNew.z + u.z * t, hNew.y + MAX_LIFT),
                        Math.max(groundBelow(level, hNew.x + u.x * t - u.z * 0.47, hNew.z + u.z * t + u.x * 0.47, hNew.y + MAX_LIFT),
                                 groundBelow(level, hNew.x + u.x * t + u.z * 0.47, hNew.z + u.z * t - u.x * 0.47, hNew.y + MAX_LIFT)));
                if (Double.isNaN(gt)) return null;
                lo = Math.max(lo, (gt + 0.53 - hNew.y) / t);
            }
            for (double t = 0.5; reachN > 0.25 && t <= reachN + 0.5; t = (t + 0.5 > reachN + 0.47 && t < reachN + 0.47) ? reachN + 0.47 : t + 0.5) {
                double gt = Math.max(groundBelow(level, hNew.x - u.x * t, hNew.z - u.z * t, hNew.y + MAX_LIFT),
                        Math.max(groundBelow(level, hNew.x - u.x * t - u.z * 0.47, hNew.z - u.z * t + u.x * 0.47, hNew.y + MAX_LIFT),
                                 groundBelow(level, hNew.x - u.x * t + u.z * 0.47, hNew.z - u.z * t - u.x * 0.47, hNew.y + MAX_LIFT)));
                if (Double.isNaN(gt)) return null;
                hi = Math.min(hi, (hNew.y - gt - 0.53) / t);
            }
            if (lo > hi) {
                // A bump under the near side: lift the hooked point a bit (within the lift limit) and try again.
                if (hNew.y + 0.25 > hW.y + 0.35 || hNew.y + 0.25 > player.y + 2.0) return null;
                hNew.y += 0.25;
                pass--;
                if (hNew.y - (g + 0.5) > MAX_LIFT) return null;
                continue;
            }
            slope = lo;
        }
        if (slope > 1.4) return null; // would have to stand up on end: too steep, it's stuck
        Vector3d dir = new Vector3d(u.x, slope, u.z).normalize();
        if (!clear(level, hNew, dir, h.lenF, h.lenN) || !clearShape(level, h, hNew, dir)) {
            // Tilted over an edge, its corners can catch where its centre line doesn't: pivot it a little more
            // over the edge (the far end rides higher) until it rests clear.
            for (double s2 = slope + 0.1; s2 <= 1.4; s2 += 0.1) {
                Vector3d d2 = new Vector3d(u.x, s2, u.z).normalize();
                if (clear(level, hNew, d2, h.lenF, h.lenN) && clearShape(level, h, hNew, d2)) { dir = d2; break; }
            }
        }
        if (!clear(level, hNew, dir, h.lenF, h.lenN) || !clearShape(level, h, hNew, dir)) {
            return null;
        }
        clearPath(level, hNew, dir, h.lenF, h.lenN);
        return new Placement(hNew, dir);
    }

    /** Would the log (a 1x1 beam through `h` along `dir`) overlap anything solid? Leaves and plants don't count. */
    static String lastClash = "";

    static ServerSubLevel clearSelf; // the object being placed (not an obstacle to itself)

    private static boolean clear(ServerLevel level, Vector3d h, Vector3d dir, double lenF, double lenN) {
        java.util.List<ServerSubLevel> others = clearSelf == null ? java.util.List.of()
                : Bodies.around(level, clearSelf, h, lenF + lenN + 4);
        Vector3d side = new Vector3d(dir).cross(0, 1, 0);
        if (side.lengthSquared() < 1e-6) side.set(1, 0, 0);
        side.normalize();
        Vector3d upv = new Vector3d(side).cross(dir).normalize();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        double from = -lenN - 0.47, to = lenF + 0.47;
        int steps = Math.max(1, (int) Math.ceil((to - from) / 0.45));
        for (int i = 0; i <= steps; i++) {
            double t = from + (to - from) * i / steps;
            for (double a : new double[]{-0.47, 0.47}) for (double b : new double[]{-0.47, 0.47}) {
                double x = h.x + dir.x * t + side.x * a + upv.x * b;
                double y = h.y + dir.y * t + side.y * a + upv.y * b;
                double z = h.z + dir.z * t + side.z * a + upv.z * b;
                if (Bodies.inside(level, others, x, y, z)) {
                    if (TestTools.active()) lastClash = String.format("t=%.2f pt=(%.2f,%.2f,%.2f) in another object", t, x, y, z);
                    return false;
                }
                m.set(Math.floor(x), Math.floor(y), Math.floor(z));
                BlockState s = level.getBlockState(m);
                if (s.isAir() || s.is(BlockTags.LEAVES) || isBrush(s)) continue;
                var shape = s.getCollisionShape(level, m);
                if (shape.isEmpty()) continue;
                double top = m.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
                if (y < top - 0.06) {
                    if (TestTools.active()) lastClash = String.format("t=%.2f pt=(%.2f,%.2f,%.2f) in %s %s", t, x, y, z, m.toShortString(), s.getBlock().getName().getString());
                    return false;
                }
            }
        }
        return true;
    }

    /** Orientation the log would have lying along `dir` (keeping its roll). */
    private static Quaterniond orientationFor(ServerSubLevel sub, Hook h, Vector3d dir) {
        Quaterniond q = new Quaterniond(sub.logicalPose().orientation());
        Vector3d along = new Vector3d(h.fLocal).sub(h.hLocal);
        if (along.lengthSquared() > 1e-6) {
            Vector3d cur = q.transform(new Vector3d(along)).normalize();
            Quaterniond turn = new Quaterniond().rotationTo(cur, dir);
            q = turn.mul(q, new Quaterniond());
        }
        return q;
    }

    /** Would any of the object's actual blocks (branches included) overlap the world or another object here? */
    private static boolean clearShape(ServerLevel level, Hook h, Vector3d hp, Vector3d dir) {
        if (h.wood == null || clearSelf == null) return true;
        Quaterniond q = orientationFor(clearSelf, h, dir);
        Vector3dc rp = clearSelf.logicalPose().rotationPoint();
        Vector3d hOff = q.transform(new Vector3d(h.hLocal).sub(rp));
        Vector3d c = new Vector3d();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        java.util.List<ServerSubLevel> others = groundOthers;
        for (Vector3d w : h.wood) {
            for (int k = 0; k < 8; k++) {
                c.set(w.x + ((k & 1) == 0 ? -0.4 : 0.4), w.y + ((k & 2) == 0 ? -0.4 : 0.4), w.z + ((k & 4) == 0 ? -0.4 : 0.4)).sub(rp);
                q.transform(c);
                c.sub(hOff).add(hp);
                m.set(Math.floor(c.x), Math.floor(c.y), Math.floor(c.z));
                BlockState s = level.getBlockState(m);
                if (!s.isAir() && !s.is(BlockTags.LEAVES) && !isBrush(s)) {
                    var shape = s.getCollisionShape(level, m);
                    if (!shape.isEmpty() && c.y < m.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) - 0.2) {
                        if (TestTools.active()) lastClash = String.format("shape pt=(%.2f,%.2f,%.2f) in %s", c.x, c.y, c.z, m.toShortString());
                        return false;
                    }
                }
                if (Bodies.inside(level, others, c.x, c.y, c.z)) {
                    if (TestTools.active()) lastClash = String.format("shape pt=(%.2f,%.2f,%.2f) in another object", c.x, c.y, c.z);
                    return false;
                }
            }
        }
        return true;
    }

    /** Put the log at a placement, keeping its roll, with no speed. */
    private static void moveTo(RigidBodyHandle rb, ServerSubLevel sub, Hook h, Placement pl) {
        Pose3dc pose = sub.logicalPose();
        Quaterniond q = orientationFor(sub, h, pl.dir);
        Vector3dc rp = pose.rotationPoint();
        Vector3d off = q.transform(new Vector3d(h.hLocal).sub(rp));
        Vector3d pos = new Vector3d(pl.h).sub(off);
        Wake.teleport(rb, pos, q);
        h.heldPos = pos; h.heldQ = q;
        Wake.stop(rb);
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

    static java.util.List<ServerSubLevel> groundOthers = java.util.List.of();

    /** Like groundBelow, but other loose objects (a fallen trunk in the way) count as ground too. */
    private static double groundBelow(ServerLevel level, double x, double z, double from) {
        double g = worldGroundBelow(level, x, z, from);
        if (Double.isNaN(g) || groundOthers.isEmpty()) return g;
        for (double y = from; y > g + 0.05; y -= 0.1) {
            if (Bodies.inside(level, groundOthers, x, y, z)) {
                if (y >= from - 0.01) return Double.NaN; // solid right at the top: a wall of logs
                return Math.min(from, y + 0.1);
            }
        }
        return g;
    }

    /** Top of the highest solid block at (x, z) from height `from` down 12 blocks. NaN if `from` itself is solid. */
    private static double worldGroundBelow(ServerLevel level, double x, double z, double from) {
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
