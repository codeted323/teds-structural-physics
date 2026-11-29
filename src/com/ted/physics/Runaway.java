package com.ted.physics;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Speed limiter for physics objects. Now and then the physics solver pops two overlapping bodies apart with a huge
 * burst (trees shooting 100 ft up, players launched into orbit). Nothing a tree does on its own needs more than
 * these limits, so anything past them is bled off. Falling straight down is left alone.
 */
public final class Runaway {
    static final double MAX_UP = 9.0;        // m/s upward
    static final double MAX_SIDEWAYS = 18.0; // m/s horizontal
    static final double MAX_SPIN = 4.0;      // rad/s

    private Runaway() {}

    public static void tick(ServerLevel level) {
        SubLevelContainer c;
        try { c = SubLevelContainer.getContainer(level); } catch (Throwable t) { return; }
        if (c == null) return;
        for (SubLevel s : c.getAllSubLevels()) {
            if (!(s instanceof ServerSubLevel sub) || s.isRemoved()) continue;
            Vector3dc v = sub.latestLinearVelocity;
            Vector3dc w = sub.latestAngularVelocity;
            double horiz = Math.sqrt(v.x() * v.x() + v.z() * v.z());
            double spin = w.length();
            if (v.y() <= MAX_UP && horiz <= MAX_SIDEWAYS && spin <= MAX_SPIN) continue;
            Vector3d dv = new Vector3d();
            if (v.y() > MAX_UP) dv.y = MAX_UP - v.y();
            if (horiz > MAX_SIDEWAYS) {
                double k = MAX_SIDEWAYS / horiz - 1;
                dv.x = v.x() * k;
                dv.z = v.z() * k;
            }
            Vector3d dw = new Vector3d();
            if (spin > MAX_SPIN) dw.set(w).mul(MAX_SPIN / spin - 1);
            try {
                RigidBodyHandle rb = RigidBodyHandle.of(sub);
                if (rb != null && rb.isValid()) rb.addLinearAndAngularVelocity(dv, dw);
            } catch (Throwable ignored) {}
        }
    }
}
