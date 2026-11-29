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

    private static PhysicsPipelineBody body(RigidBodyHandle rb) throws Exception {
        if (!tried) wake(rb);
        return bodyField == null ? null : (PhysicsPipelineBody) bodyField.get(rb);
    }

    private static dev.ryanhcode.sable.api.physics.PhysicsPipeline pipeline(RigidBodyHandle rb) throws Exception {
        if (!tried) wake(rb);
        if (systemField == null) return null;
        SubLevelPhysicsSystem sys = (SubLevelPhysicsSystem) systemField.get(rb);
        return sys == null ? null : sys.getPipeline();
    }

    /** Set the body's speed to exactly zero (no feedback from readings that include our own moves). */
    static void stop(RigidBodyHandle rb) {
        try {
            var pl = pipeline(rb); var b = body(rb);
            if (pl != null && b != null) { pl.wakeUp(b); pl.resetVelocity(b); return; }
        } catch (Throwable ignored) {}
    }

    /** Set the body's speed to exactly these values. */
    static void setVelocity(RigidBodyHandle rb, org.joml.Vector3dc v, org.joml.Vector3dc w) {
        stop(rb);
        if (v.lengthSquared() > 1e-9 || w.lengthSquared() > 1e-9) rb.addLinearAndAngularVelocity(v, w);
    }

    /** The engine's own current velocity (not one worked out from how far the body moved). */
    static org.joml.Vector3d linear(RigidBodyHandle rb, org.joml.Vector3dc fallback) {
        try {
            var pl = pipeline(rb); var b = body(rb);
            if (pl != null && b != null) return pl.getLinearVelocity(b, new org.joml.Vector3d());
        } catch (Throwable ignored) {}
        return new org.joml.Vector3d(fallback);
    }

    static org.joml.Vector3d angular(RigidBodyHandle rb, org.joml.Vector3dc fallback) {
        try {
            var pl = pipeline(rb); var b = body(rb);
            if (pl != null && b != null) return pl.getAngularVelocity(b, new org.joml.Vector3d());
        } catch (Throwable ignored) {}
        return new org.joml.Vector3d(fallback);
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
