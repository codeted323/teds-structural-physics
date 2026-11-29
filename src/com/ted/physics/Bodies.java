package com.ted.physics;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/** Other physics objects near something we're steering, so it can treat them as solid instead of pushing into them. */
final class Bodies {
    private Bodies() {}

    static List<ServerSubLevel> around(ServerLevel level, ServerSubLevel self, Vector3d at, double radius) {
        List<ServerSubLevel> out = new ArrayList<>();
        for (ServerSubLevel s : TreeService.nearby(level, new net.minecraft.world.phys.Vec3(at.x, at.y, at.z), radius)) {
            if (s != self && !s.isRemoved()) out.add(s);
        }
        return out;
    }

    /** Is this world point inside a (non-leaf) block of any of these objects? */
    static boolean inside(ServerLevel level, List<ServerSubLevel> others, double x, double y, double z) {
        if (others.isEmpty()) return false;
        Vector3d p = new Vector3d();
        for (ServerSubLevel s : others) {
            try {
                var bb = s.boundingBox();
                if (x < bb.minX() - 0.1 || x > bb.maxX() + 0.1 || y < bb.minY() - 0.1 || y > bb.maxY() + 0.1
                        || z < bb.minZ() - 0.1 || z > bb.maxZ() + 0.1) continue;
                s.logicalPose().transformPositionInverse(p.set(x, y, z));
                BlockState st = level.getBlockState(BlockPos.containing(p.x, p.y, p.z));
                if (!st.isAir() && !st.is(BlockTags.LEAVES)) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }
}
