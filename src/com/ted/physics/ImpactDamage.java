package com.ted.physics;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Fast-moving physics objects (falling trees, collapsing spans) hurt whatever they hit. */
public final class ImpactDamage {
    private static final Int2LongOpenHashMap LAST_HIT = new Int2LongOpenHashMap();
    private static final java.util.Map<SubLevel, Long> BORN = new java.util.WeakHashMap<>();

    /** Newly broken-loose objects get a short grace period: the first jolt as they settle can't hurt anyone. */
    public static void born(SubLevel s) {
        try { BORN.put(s, s.getLevel().getGameTime()); } catch (Throwable ignored) {}
    }

    private ImpactDamage() {}

    public static void tick(ServerLevel level) {
        if (!Config.IMPACT_DAMAGE.get() || level.getGameTime() % 2 != 0) return;
        SubLevelContainer c;
        try {
            c = SubLevelContainer.getContainer(level);
        } catch (Throwable t) {
            return;
        }
        if (c == null) return;
        double minSpeed = Config.IMPACT_MIN_SPEED.get();
        long now = level.getGameTime();
        for (SubLevel s : c.getAllSubLevels()) {
            if (!(s instanceof ServerSubLevel sub) || s.isRemoved() || LiftService.owns(sub)) continue;
            Vector3dc v = sub.latestLinearVelocity;
            Vector3dc w = sub.latestAngularVelocity;
            if (v.length() < minSpeed * 0.5 && w.length() < 0.3) continue;
            Long born = BORN.get(sub);
            if (born != null && now - born < 20) continue;
            BoundingBox3dc bb = sub.boundingBox();
            AABB box = new AABB(bb.minX(), bb.minY(), bb.minZ(), bb.maxX(), bb.maxY(), bb.maxZ()).inflate(0.4);
            if (box.getSize() > 256) continue;
            Pose3dc pose = sub.logicalPose();
            Vector3dc com = pose.position();
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
                if (e.isSpectator() || !e.isAlive()) continue;
                // The log you're dragging can't hurt you (it swings around behind you all the time).
                if (e instanceof net.minecraft.world.entity.player.Player pl && HookService.isHookedBy(sub, pl.getUUID())) continue;
                if (now - LAST_HIT.getOrDefault(e.getId(), -100L) < 10) continue;
                Vec3 hit = contactPoint(level, pose, e);
                if (hit == null) continue;
                // Velocity of the object at the contact point, relative to the entity.
                Vector3d r = new Vector3d(hit.x - com.x(), hit.y - com.y(), hit.z - com.z());
                Vector3d pv = new Vector3d(w).cross(r).add(v);
                Vec3 em = e.getDeltaMovement().scale(20);
                pv.sub(em.x, em.y, em.z);
                double speed = pv.length();
                if (speed < minSpeed) continue;
                float dmg = (float) Math.min(14, (speed - minSpeed) * Config.IMPACT_DAMAGE_MULT.get() + 1);
                if (e.hurt(level.damageSources().fallingBlock(null), dmg)) {
                    LAST_HIT.put(e.getId(), now);
                    Vector3d push = new Vector3d(pv).normalize().mul(Math.min(0.6, speed * 0.05));
                    e.push(push.x, Math.max(0.1, Math.min(0.4, push.y)), push.z);
                    e.hurtMarked = true;
                }
            }
        }
        if (LAST_HIT.size() > 512) LAST_HIT.clear();
    }

    /** Is a solid block of the physics object touching the entity? Returns the world-space contact point. */
    private static Vec3 contactPoint(ServerLevel level, Pose3dc pose, LivingEntity e) {
        AABB eb = e.getBoundingBox();
        double[] xs = {eb.minX, (eb.minX + eb.maxX) / 2, eb.maxX};
        double[] ys = {eb.minY + 0.1, (eb.minY + eb.maxY) / 2, eb.maxY - 0.05};
        double[] zs = {eb.minZ, (eb.minZ + eb.maxZ) / 2, eb.maxZ};
        for (double y : ys) for (double x : xs) for (double z : zs) {
            Vec3 world = new Vec3(x, y, z);
            Vec3 local = pose.transformPositionInverse(world);
            BlockPos lp = BlockPos.containing(local);
            if (!level.isLoaded(lp)) continue;
            BlockState st = level.getBlockState(lp);
            if (!st.isAir() && !st.getCollisionShape(level, lp).isEmpty()) return world;
        }
        return null;
    }
}
