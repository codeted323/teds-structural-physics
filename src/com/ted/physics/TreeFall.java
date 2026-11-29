package com.ted.physics;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/**
 * A felled tree pivoting over on its hinge, the way a real one does: the uncut wood at the stump acts as a hinge on
 * the notch side, and the tree swings down toward the notch like a falling stick, slow at first and faster as it
 * goes (theta'' = 3g/2L * sin theta). The engine isn't allowed to improvise: every tick the tree is placed exactly
 * where the swing says. Leaves in the way (its own or other trees') just break. The swing stops when a log would hit
 * something solid; then the canopy shatters and the trunk is handed back to the physics engine with almost no speed,
 * so it lands with a thud instead of bouncing away.
 */
final class TreeFall {
    private static final double G = 9.81, DT = 0.05;

    final ServerSubLevel sub;
    final Vector3d hinge;      // world point the tree pivots on (top of the stump, notch side)
    final Vector3d axis;       // rotation axis; positive angle tips the top toward the fall direction
    final Quaterniond q0;      // orientation when upright
    final Vector3d anchor;     // the tree's own (plot) coordinates of the point that sits on the hinge
    final List<Vector3d> logs = new ArrayList<>();   // plot-space block centers
    final List<BlockPos> leaves = new ArrayList<>(); // plot-space positions
    final double height;
    final BlockPos stump;
    double theta = 0, omega = 0.35;
    double drop = -1;   // first ticks: the trunk settles down onto the stump gradually instead of snapping
    String hitWhat = "";
    Vector3d lastRp; int rpStable = 0; int waited = 0; // wait for the engine to finish working out the new body
    int ticks = 0;
    boolean done = false;
    int hold = -1;      // ticks left holding the landed trunk still (engine catches up), then
    int settle = -1;    // ticks left of gentle speed limits after release
    Vector3d restPos; Quaterniond restQ;
    BlockState leaf;    // the canopy's leaf block, for the leaves drifting off as it falls (visual only)

    private TreeFall(ServerSubLevel sub, Vector3d hinge, Vector3d axis, Quaterniond q0, Vector3d anchor, double height, BlockPos stump) {
        this.sub = sub; this.hinge = hinge; this.axis = axis; this.q0 = q0; this.anchor = anchor; this.height = height; this.stump = stump;
    }

    /** Set up the fall for a freshly cut tree. Returns null if it doesn't look like a tree we can swing. */
    static TreeFall create(ServerLevel level, ServerSubLevel sub, BlockPos cut, Vector3d dir) {
        try {
            var plot = sub.getPlot();
            if (plot == null) return null;
            var bb = plot.getBoundingBox();
            long volume = (long) (bb.maxX() - bb.minX() + 1) * (bb.maxY() - bb.minY() + 1) * (bb.maxZ() - bb.minZ() + 1);
            if (volume > 120000) return null;
            Pose3dc pose = sub.logicalPose();
            Vector3d d = new Vector3d(dir.x, 0, dir.z);
            if (d.lengthSquared() < 1e-6) d.set(1, 0, 0);
            d.normalize();
            Vector3d hinge = new Vector3d(cut.getX() + 0.5 + d.x * 0.5, cut.getY(), cut.getZ() + 0.5 + d.z * 0.5);
            Vector3d axis = new Vector3d(d.z, 0, -d.x); // up x dir: the top swings toward dir

            List<Vector3d> logs = new ArrayList<>();
            List<BlockPos> leaves = new ArrayList<>();
            double minY = Double.MAX_VALUE;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                m.set(x, y, z);
                BlockState s = level.getBlockState(m);
                if (s.isAir()) continue;
                if (s.is(BlockTags.LEAVES)) { leaves.add(m.immutable()); continue; }
                logs.add(new Vector3d(x + 0.5, y + 0.5, z + 0.5));
                minY = Math.min(minY, y);
            }
            if (logs.isEmpty()) return null;
            // The point on the tree's bottom face that sits over the hinge (plot space). The tree was assembled
            // upright, so plot "up" is world up; find the hinge column in plot space and take the bottom face.
            Vector3d hingeLocal = pose.transformPositionInverse(new Vector3d(hinge.x, hinge.y + 1, hinge.z), new Vector3d());
            Vector3d anchor = new Vector3d(hingeLocal.x, minY, hingeLocal.z);
            double h = 1;
            for (Vector3d l : logs) h = Math.max(h, l.distance(anchor));
            TreeFall f = new TreeFall(sub, hinge, axis, new Quaterniond(pose.orientation()), anchor, h, cut.below());
            f.logs.addAll(logs);
            f.leaves.addAll(leaves);
            return f;
        } catch (Throwable t) {
            TedPhysics.LOG.debug("TreeFall setup failed", t);
            return null;
        }
    }

    private Quaterniond orientationAt(double th) {
        return new Quaterniond().rotationAxis(th, axis.x, axis.y, axis.z).mul(q0);
    }

    private Vector3d positionFor(Quaterniond q) {
        Vector3dc rp = sub.logicalPose().rotationPoint();
        Vector3d off = new Vector3d(anchor).sub(rp);
        q.transform(off);
        return new Vector3d(hinge).sub(off).add(0, Math.max(0, drop), 0);
    }

    private static Vector3d toWorld(Quaterniond q, Vector3d pos, Vector3dc rp, Vector3dc local) {
        Vector3d v = new Vector3d(local).sub(rp);
        q.transform(v);
        return v.add(pos);
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir() || s.is(BlockTags.LEAVES) || s.canBeReplaced()) return false;
        return !s.getCollisionShape(level, p).isEmpty();
    }

    /** One tick of the swing. Returns false once the tree has landed (or given up) and physics has it. */
    boolean tick(ServerLevel level) {
        if (done) return false;
        if (sub.isRemoved()) { done = true; return false; }
        if (hold >= 0 || settle >= 0) return afterLanding();
        if (rpStable < 2 && waited < 10) {
            // The engine computes a new body's centre of mass over its first tick or two. Placing it before that
            // settles makes it jump, so let it sit (it just settles onto the stump) until the numbers stop moving.
            waited++;
            Vector3d rpNow = new Vector3d(sub.logicalPose().rotationPoint());
            if (lastRp != null && lastRp.distance(rpNow) < 1e-4) rpStable++; else rpStable = 0;
            lastRp = rpNow;
            if (rpStable < 2) return true;
        }
        if (drop < 0) {
            Vector3d a = sub.logicalPose().transformPosition(new Vector3d(anchor), new Vector3d());
            drop = Math.max(0, Math.min(2, a.y - hinge.y));
        } else {
            drop = Math.max(0, drop - 0.2);
        }
        ticks++;
        double alpha = (3 * G / (2 * height)) * Math.sin(Math.max(theta, 0.03));
        omega = Math.min(3.2, omega + alpha * DT);
        double next = theta + omega * DT;

        Quaterniond q = orientationAt(next);
        Vector3d pos = positionFor(q);
        Vector3dc rp = sub.logicalPose().rotationPoint();
        PlacedBlocks placed = PlacedBlocks.get(level);

        // Would any log hit something solid (the world, or another fallen trunk)? Leaves in the way just break.
        boolean hit = false;
        java.util.List<ServerSubLevel> others = Bodies.around(level, sub, hinge, height + 6);
        int brokeLeaves = 0;
        for (Vector3d l : logs) {
            Vector3d c = toWorld(q, pos, rp, l);
            if (c.distance(hinge) < 1.3) continue; // the butt end grinds on the stump; ignore it
            // Every corner of the log (and its centre): none may end up inside anything solid.
            for (int k = 0; k < 9; k++) {
                Vector3d pt = k == 8 ? c : toWorld(q, pos, rp, new Vector3d(l).add(
                        ((k & 1) == 0 ? -0.49 : 0.49), ((k & 2) == 0 ? -0.49 : 0.49), ((k & 4) == 0 ? -0.49 : 0.49)));
                BlockPos p = BlockPos.containing(pt.x, pt.y, pt.z);
                if (p.equals(stump)) continue;
                if (k < 8 && Bodies.inside(level, others, pt.x, pt.y, pt.z)) {
                    hit = true;
                    hitWhat = "another physics object at " + String.format("%.1f,%.1f,%.1f", pt.x, pt.y, pt.z);
                    break;
                }
                BlockState ws = level.getBlockState(p);
                if (ws.is(BlockTags.LEAVES)) {
                    if (brokeLeaves < 40 && !placed.isPlaced(p)) { level.destroyBlock(p, level.random.nextFloat() < 0.2f); brokeLeaves++; }
                } else if (solid(level, p)) {
                    hit = true;
                    hitWhat = p.toShortString() + " " + ws.getBlock().getName().getString() + " (log at " + String.format("%.1f,%.1f,%.1f", c.x, c.y, c.z) + ")";
                }
            }
            if (hit) break;
        }
        if (hit || next > 1.95 || ticks > 240) {
            land(level, hit);
            return false;
        }

        theta = next;
        if (leaf != null && ticks % 2 == 0) shedLeaves(level, q, pos, 3);
        try {
            RigidBodyHandle rb = RigidBodyHandle.of(sub);
            if (rb == null || !rb.isValid()) { done = true; return false; }
            Wake.teleport(rb, pos, q);
            // Match the engine's velocity to the swing so whatever it hits gets hurt and pushed properly.
            Vector3d w = new Vector3d(axis).mul(omega);
            Vector3d v = new Vector3d(w).cross(new Vector3d(pos).sub(hinge));
            Wake.setVelocity(rb, v, w);
        } catch (Throwable e) {
            TedPhysics.LOG.debug("TreeFall teleport failed", e);
            done = true;
            return false;
        }
        return true;
    }

    /** Leaves drifting down off the upper trunk as it falls. Particles only: no blocks, no collisions. */
    private void shedLeaves(ServerLevel level, Quaterniond q, Vector3d pos, int spots) {
        Vector3dc rp = sub.logicalPose().rotationPoint();
        var particle = new BlockParticleOption(ParticleTypes.FALLING_DUST, leaf);
        for (int i = 0; i < spots; i++) {
            Vector3d l = logs.get(level.random.nextInt(logs.size()));
            if (l.distance(anchor) < height * 0.45) continue; // only from the crown half
            Vector3d c = toWorld(q, pos, rp, l);
            level.sendParticles(particle, c.x, c.y, c.z, 4, 1.6, 0.8, 1.6, 0.0);
        }
    }

    /** Hit the ground (or something solid). */
    private void land(ServerLevel level, boolean hit) {
        if (TestTools.active()) TestTools.log(String.format("treefall landed theta=%.2f ticks=%d hit=%b omega=%.2f height=%.1f logs=%d on=%s",
                theta, ticks, hit, omega, height, logs.size(), hitWhat));
        Pose3dc pose = sub.logicalPose();
        RigidBodyHandle rb = null;
        try { rb = RigidBodyHandle.of(sub); } catch (Throwable ignored) {}
        if (rb == null || !rb.isValid()) { done = true; return; }
        if (hit && theta < 0.9) {
            // Caught early on something low (a slope, a rock, a branch touching down): put it back at the last
            // position checked clear, then let the engine keep tipping it from there, gently. (Handing it over
            // where the engine had already pushed it, partly sunk into the ground, is what launched trees.)
            Quaterniond q = orientationAt(theta);
            Wake.teleport(rb, positionFor(q), q);
            Wake.setVelocity(rb, new Vector3d(), new Vector3d(axis).mul(Math.min(omega, 0.45)));
            settle = 80;
        } else {
            // Down. Hold it at the last swing position that was checked clear (not where the engine drifted it
            // to, which can be partly sunk into the ground) with no speed, then let go: a thud, not a bounce.
            restQ = orientationAt(theta);
            restPos = positionFor(restQ);
            hold = 6;
        }
        if (leaf != null) shedLeaves(level, new Quaterniond(pose.orientation()), new Vector3d(pose.position()), 12);
        if (hit && !logs.isEmpty()) {
            Vector3d mid = pose.transformPosition(new Vector3d(logs.get(logs.size() / 2)), new Vector3d());
            BlockState logState = level.getBlockState(BlockPos.containing(logs.get(0).x, logs.get(0).y, logs.get(0).z));
            level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.BLOCKS, 1.4f, 0.45f);
            level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.WOOD_FALL, SoundSource.BLOCKS, 2.0f, 0.5f);
            if (!logState.isAir()) {
                for (Vector3d l : logs) {
                    Vector3d c = pose.transformPosition(new Vector3d(l), new Vector3d());
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, logState), c.x, c.y - 0.4, c.z, 6, 0.4, 0.1, 0.4, 0.1);
                }
            }
        }
    }

    /** Still swinging down or being held at its landing spot (not yet free to be picked up). */
    boolean swinging() { return !done && settle < 0; }

    /** Holding still after landing, then a few seconds of speed limits so nothing can launch it. */
    private boolean afterLanding() {
        RigidBodyHandle rb;
        try { rb = RigidBodyHandle.of(sub); } catch (Throwable t) { done = true; return false; }
        if (rb == null || !rb.isValid()) { done = true; return false; }
        if (settle >= 0 && HookService.isHooked(sub)) { done = true; return false; } // picked up: the hook has it now
        Vector3dc v = Wake.linear(rb, sub.latestLinearVelocity), w = Wake.angular(rb, sub.latestAngularVelocity);
        if (hold >= 0) {
            Wake.teleport(rb, restPos, restQ);
            Wake.stop(rb);
            if (--hold < 0) settle = 60;
            return true;
        }
        double sp = v.length(), spin = w.length();
        Vector3d dv = new Vector3d(), dw = new Vector3d();
        if (sp > 3.0) dv.set(v).mul(3.0 / sp - 1);
        if (v.y() > 1.0) dv.y += 1.0 - v.y() - (sp > 3.0 ? v.y() * (3.0 / sp - 1) : 0);
        if (spin > 1.2) dw.set(w).mul(1.2 / spin - 1);
        if (dv.lengthSquared() > 1e-6 || dw.lengthSquared() > 1e-6) Wake.setVelocity(rb, new Vector3d(v).add(dv), new Vector3d(w).add(dw));
        if (--settle < 0) { done = true; return false; }
        return true;
    }
}
