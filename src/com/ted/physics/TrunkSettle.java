package com.ted.physics;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/**
 * A felled trunk lying still is a loose physics object: blocks built onto it would sit in its own tilted frame (torches
 * on their side, pulleys sideways). So the first time you try to build on a resting trunk, it settles into the world
 * as ordinary blocks, turned to the nearest square orientation, and then you build on it like any other log.
 */
public final class TrunkSettle {
    private TrunkSettle() {}

    private static final double MAX_TILT_DEG = 18;

    public static ServerSubLevel trunkAt(ServerLevel level, BlockPos plotPos) {
        try {
            SubLevelContainer c = SubLevelContainer.getContainer(level);
            if (c == null || !c.inBounds(plotPos)) return null;
            for (SubLevel s : c.getAllSubLevels()) {
                if (!(s instanceof ServerSubLevel ss) || ss.isRemoved() || ss.getPlot() == null) continue;
                var bb = ss.getPlot().getBoundingBox();
                if (plotPos.getX() < bb.minX() || plotPos.getX() > bb.maxX() || plotPos.getY() < bb.minY() || plotPos.getY() > bb.maxY()
                        || plotPos.getZ() < bb.minZ() || plotPos.getZ() > bb.maxZ()) continue;
                return ss;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** True when the click was on a resting trunk and it was settled (or refused with a message): the click is used up. */
    public static boolean tryBuildOn(ServerLevel level, ServerPlayer player, BlockPos plotPos) {
        ServerSubLevel sub = trunkAt(level, plotPos);
        if (sub == null || LiftService.owns(sub) || !TreeService.isLooseTrunk(sub)) return false;
        if (HookService.isHooked(sub) || TreeService.isFalling(sub)) return false;
        if (sub.latestLinearVelocity.length() > 0.3 || sub.latestAngularVelocity.length() > 0.3) {
            player.displayClientMessage(Component.translatable("tedphysics.trunk.moving"), true);
            return true;
        }
        int n = settle(level, sub);
        if (n < 0) {
            player.displayClientMessage(Component.translatable("tedphysics.trunk.tilted"), true);
        } else {
            player.displayClientMessage(Component.translatable("tedphysics.trunk.settled"), true);
        }
        return true;
    }

    /** Turns the trunk into world blocks. Returns the number of blocks placed, or -1 if it's too tilted. */
    public static int settle(ServerLevel level, ServerSubLevel sub) {
        Pose3dc pose = sub.logicalPose();
        Quaterniond q = new Quaterniond(pose.orientation());
        int[][] rot = new int[3][3]; // rot[col][row]: where local axis col goes
        double minDot = 1;
        boolean[] used = new boolean[3];
        for (int a = 0; a < 3; a++) {
            Vector3d v = q.transform(new Vector3d(a == 0 ? 1 : 0, a == 1 ? 1 : 0, a == 2 ? 1 : 0));
            double[] c = {v.x, v.y, v.z};
            int best = 0;
            for (int i = 1; i < 3; i++) if (Math.abs(c[i]) > Math.abs(c[best])) best = i;
            if (used[best]) return -1;
            used[best] = true;
            rot[a][best] = c[best] > 0 ? 1 : -1;
            minDot = Math.min(minDot, Math.abs(c[best]));
        }
        if (minDot < Math.cos(Math.toRadians(MAX_TILT_DEG))) return -1;
        Vector3dc pos = pose.position();
        Vector3dc rp = pose.rotationPoint();
        var bb = sub.getPlot().getBoundingBox();
        record Move(BlockPos from, BlockPos to, BlockState state) {}
        List<Move> moves = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = bb.minX(); x <= bb.maxX(); x++) for (int y = bb.minY(); y <= bb.maxY(); y++) for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
            BlockState st = level.getBlockState(m.set(x, y, z));
            if (st.isAir()) continue;
            double lx = x + 0.5 - rp.x(), ly = y + 0.5 - rp.y(), lz = z + 0.5 - rp.z();
            double wx = pos.x() + rot[0][0] * lx + rot[1][0] * ly + rot[2][0] * lz;
            double wy = pos.y() + rot[0][1] * lx + rot[1][1] * ly + rot[2][1] * lz;
            double wz = pos.z() + rot[0][2] * lx + rot[1][2] * ly + rot[2][2] * lz;
            moves.add(new Move(m.immutable(), BlockPos.containing(wx, wy, wz), turn(st, rot)));
        }
        PlacedBlocks placed = PlacedBlocks.get(level);
        List<ItemStack> leftover = new ArrayList<>();
        // Copy first, then remove the moving object, then place: nothing ever overlaps a physics step.
        List<Move> place = new ArrayList<>();
        for (Move mv : moves) {
            BlockState there = level.getBlockState(mv.to);
            boolean wasPlaced = placed.isPlaced(mv.from.asLong());
            if (there.isAir() || there.canBeReplaced()) place.add(mv);
            else leftover.addAll(Block.getDrops(mv.state, level, mv.to, null));
            if (wasPlaced) placed.remove(mv.from.asLong());
        }
        TreeService.ownRemoval(sub);
        try {
            SubLevelContainer.getContainer(level).removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
        } catch (Throwable t) {
            TedPhysics.LOG.warn("Trunk settle: could not remove the physics object: {}", t.toString());
            return -1;
        }
        for (Move mv : place) {
            level.setBlock(mv.to, mv.state, 3);
            // The trunk itself counts as solid ground (like a fallen log); anything else you'd built on it stays yours.
            if (!mv.state.is(BlockTags.LOGS) && !mv.state.is(BlockTags.LEAVES)) {
                placed.add(mv.to);
                StressEngine.markDirty(level, mv.to);
            }
        }
        for (ItemStack it : leftover) {
            BlockPos p = place.isEmpty() ? BlockPos.containing(pos.x(), pos.y(), pos.z()) : place.get(0).to;
            level.addFreshEntity(new ItemEntity(level, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, it));
        }
        level.playSound(null, BlockPos.containing(pos.x(), pos.y(), pos.z()), SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.2f, 0.6f);
        for (int i = 0; i < Math.min(3, place.size()); i++) TestTools.log("trunk sample " + place.get(i).to.toShortString() + " " + place.get(i).state);
        TestTools.log("trunk settled: " + place.size() + " block(s), " + leftover.size() + " drop(s)");
        return place.size();
    }

    private static Direction turn(Direction d, int[][] rot) {
        int a = d.getAxis().ordinal(); // X=0, Y=1, Z=2
        int sign = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : -1;
        for (int i = 0; i < 3; i++) {
            if (rot[a][i] == 0) continue;
            int s = rot[a][i] * sign;
            Direction.Axis ax = Direction.Axis.values()[i];
            return Direction.fromAxisAndDirection(ax, s > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
        }
        return d;
    }

    private static BlockState turn(BlockState st, int[][] rot) {
        if (st.hasProperty(BlockStateProperties.AXIS)) {
            Direction.Axis ax = st.getValue(BlockStateProperties.AXIS);
            Direction d = turn(Direction.fromAxisAndDirection(ax, Direction.AxisDirection.POSITIVE), rot);
            st = st.setValue(BlockStateProperties.AXIS, d.getAxis());
        }
        for (var prop : st.getProperties()) {
            if (prop instanceof DirectionProperty dp) {
                Direction nd = turn(st.getValue(dp), rot);
                if (dp.getPossibleValues().contains(nd)) st = st.setValue(dp, nd);
            }
        }
        return st;
    }
}
