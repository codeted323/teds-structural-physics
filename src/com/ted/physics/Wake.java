package com.ted.physics;

import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;

import java.lang.reflect.Field;

/**
 * Wake a physics body before changing it. Sable's engine (Rapier) can crash with "island should be awake" when a
 * resting (asleep) body is moved, pushed or reshaped, so everything that touches a body goes through here first.
 */
final class Wake {
    private static Field bodyField, systemField;
    private static boolean tried;

    private Wake() {}

    static void wake(RigidBodyHandle rb) {
        if (rb == null) return;
        try {
            if (!tried) {
                tried = true;
                bodyField = RigidBodyHandle.class.getDeclaredField("body");
                systemField = RigidBodyHandle.class.getDeclaredField("physicsSystem");
                bodyField.setAccessible(true);
                systemField.setAccessible(true);
            }
            if (bodyField == null) return;
            PhysicsPipelineBody body = (PhysicsPipelineBody) bodyField.get(rb);
            SubLevelPhysicsSystem sys = (SubLevelPhysicsSystem) systemField.get(rb);
            if (body != null && sys != null) sys.getPipeline().wakeUp(body);
        } catch (Throwable t) {
            bodyField = null;
        }
    }

    /** Wake, then add velocity (only if it's a real change). */
    static void addVelocity(RigidBodyHandle rb, org.joml.Vector3dc dv, org.joml.Vector3dc dw) {
        if (rb == null) return;
        if (dv.lengthSquared() < 1e-6 && dw.lengthSquared() < 1e-6) return;
        wake(rb);
        rb.addLinearAndAngularVelocity(dv, dw);
    }

    static void teleport(RigidBodyHandle rb, org.joml.Vector3dc pos, org.joml.Quaterniondc q) {
        wake(rb);
        rb.teleport(pos, q);
        wake(rb);
    }
}
