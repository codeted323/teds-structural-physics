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
            if (TreeService.isFalling(sub) || HookService.isHooked(sub) || LiftService.owns(sub)) continue; // steered directly, not by the engine
            RigidBodyHandle rb0;
            try { rb0 = RigidBodyHandle.of(sub); } catch (Throwable t) { continue; }
            if (rb0 == null || !rb0.isValid()) continue;
            Vector3dc v = Wake.linear(rb0, sub.latestLinearVelocity);
            Vector3dc w = Wake.angular(rb0, sub.latestAngularVelocity);
            double horiz = Math.sqrt(v.x() * v.x() + v.z() * v.z());
            double spin = w.length();
            // Something on a rope is only ever walked along: much tighter limits.
            boolean hooked = HookService.isHooked(sub);
            double maxUp = hooked ? 2.5 : MAX_UP, maxSide = hooked ? 7.0 : MAX_SIDEWAYS, maxSpin = hooked ? 1.2 : MAX_SPIN;
            if (v.y() <= maxUp && horiz <= maxSide && spin <= maxSpin) continue;
            Vector3d dv = new Vector3d();
            if (v.y() > maxUp) dv.y = maxUp - v.y();
            if (horiz > maxSide) {
                double k = maxSide / horiz - 1;
                dv.x = v.x() * k;
                dv.z = v.z() * k;
            }
            Vector3d dw = new Vector3d();
            if (spin > maxSpin) dw.set(w).mul(maxSpin / spin - 1);
            try {
                Wake.setVelocity(rb0, new Vector3d(v).add(dv), new Vector3d(w).add(dw));
            } catch (Throwable ignored) {}
        }
    }
}
