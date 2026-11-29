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
    int ticks = 0;
    boolean done = false;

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
        return new Vector3d(hinge).sub(off);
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
        ticks++;
        double alpha = (3 * G / (2 * height)) * Math.sin(Math.max(theta, 0.03));
        omega = Math.min(3.2, omega + alpha * DT);
        double next = theta + omega * DT;

        Quaterniond q = orientationAt(next);
        Vector3d pos = positionFor(q);
        Vector3dc rp = sub.logicalPose().rotationPoint();
        PlacedBlocks placed = PlacedBlocks.get(level);

        // Would any log hit something solid? Leaves in the way just break.
        boolean hit = false;
        int brokeLeaves = 0;
        for (Vector3d l : logs) {
            Vector3d c = toWorld(q, pos, rp, l);
            if (c.distance(hinge) < 1.3) continue; // the butt end grinds on the stump; ignore it
            Vector3d motion = new Vector3d(axis).cross(new Vector3d(c).sub(hinge));
            if (motion.lengthSquared() > 1e-9) motion.normalize();
            for (double reach : new double[]{0.0, 0.5}) {
                BlockPos p = BlockPos.containing(c.x + motion.x * reach, c.y + motion.y * reach, c.z + motion.z * reach);
                if (p.equals(stump)) continue;
                BlockState ws = level.getBlockState(p);
                if (ws.is(BlockTags.LEAVES)) {
                    if (brokeLeaves < 40 && !placed.isPlaced(p)) { level.destroyBlock(p, level.random.nextFloat() < 0.2f); brokeLeaves++; }
                } else if (solid(level, p)) {
                    hit = true;
                }
            }
            if (hit) break;
        }
        if (hit || next > 1.95 || ticks > 240) {
            land(level, hit);
            return false;
        }

        // Its own leaves: other trees' leaves they sweep into break; its leaves that hit anything solid snap off.
        int snapped = 0;
        for (int i = leaves.size() - 1; i >= 0 && (snapped < 30 || brokeLeaves < 60); i--) {
            BlockPos lp = leaves.get(i);
            Vector3d c = toWorld(q, pos, rp, new Vector3d(lp.getX() + 0.5, lp.getY() + 0.5, lp.getZ() + 0.5));
            BlockPos p = BlockPos.containing(c.x, c.y, c.z);
            BlockState ws = level.getBlockState(p);
            if (ws.isAir()) continue;
            if (ws.is(BlockTags.LEAVES)) {
                if (brokeLeaves < 60 && !placed.isPlaced(p)) { level.destroyBlock(p, level.random.nextFloat() < 0.15f); brokeLeaves++; }
            } else if (snapped < 30 && solid(level, p)) {
                BlockState own = level.getBlockState(lp);
                if (own.is(BlockTags.LEAVES)) {
                    level.setBlock(lp, Blocks.AIR.defaultBlockState(), 3);
                    if (snapped % 3 == 0) level.levelEvent(2001, p, Block.getId(own));
                    snapped++;
                }
                leaves.remove(i);
            }
        }

        theta = next;
        try {
            RigidBodyHandle rb = RigidBodyHandle.of(sub);
            if (rb == null || !rb.isValid()) { done = true; return false; }
            rb.teleport(pos, q);
            // Match the engine's velocity to the swing so whatever it hits gets hurt and pushed properly.
            Vector3d w = new Vector3d(axis).mul(omega);
            Vector3d v = new Vector3d(w).cross(new Vector3d(pos).sub(hinge));
            Vector3d dv = v.sub(sub.latestLinearVelocity);
            Vector3d dw = new Vector3d(w).sub(sub.latestAngularVelocity);
            rb.addLinearAndAngularVelocity(dv, dw);
        } catch (Throwable e) {
            TedPhysics.LOG.debug("TreeFall teleport failed", e);
            done = true;
            return false;
        }
        return true;
    }

    /** Hit the ground (or something solid): the canopy shatters and the trunk thuds down. */
    private void land(ServerLevel level, boolean hit) {
        done = true;
        int n = 0;
        Pose3dc pose = sub.logicalPose();
        for (BlockPos lp : leaves) {
            BlockState own = level.getBlockState(lp);
            if (!own.is(BlockTags.LEAVES)) continue;
            level.setBlock(lp, Blocks.AIR.defaultBlockState(), 3);
            if (n++ % 4 == 0) {
                Vector3d c = pose.transformPosition(new Vector3d(lp.getX() + 0.5, lp.getY() + 0.5, lp.getZ() + 0.5), new Vector3d());
                level.levelEvent(2001, BlockPos.containing(c.x, c.y, c.z), Block.getId(own));
            }
        }
        leaves.clear();
        try {
            RigidBodyHandle rb = RigidBodyHandle.of(sub);
            if (rb != null && rb.isValid()) {
                // Almost all of the swing's speed is soaked up by the impact: a thud, maybe a small roll.
                Vector3d keepW = new Vector3d(axis).mul(omega * (hit ? 0.08 : 0.5));
                Vector3d dv = new Vector3d(sub.latestLinearVelocity).mul(hit ? -0.92 : -0.5);
                Vector3d dw = new Vector3d(keepW).sub(sub.latestAngularVelocity);
                rb.addLinearAndAngularVelocity(dv, dw);
            }
        } catch (Throwable ignored) {}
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
}
