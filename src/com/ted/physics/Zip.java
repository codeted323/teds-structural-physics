package com.ted.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Riding a rope line downhill, hanging from a zip handle. */
public final class Zip {
    private Zip() {}

    private record Ride(Vec3 from, Vec3 to, double length, double at) {}
    private static final Map<UUID, Ride> RIDES = new HashMap<>();
    private static final double HANG = 1.9;

    public static boolean riding(ServerPlayer p) { return RIDES.containsKey(p.getUUID()); }

    /** Distance from a point to the segment a-b, and how far along (0 to 1) the nearest point is. */
    private static double[] along(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double t = Math.max(0, Math.min(1, p.subtract(a).dot(ab) / Math.max(1e-6, ab.lengthSqr())));
        return new double[]{p.distanceTo(a.add(ab.scale(t))), t};
    }

    /** Start riding the nearest rope line that slopes down. False if there is none close enough. */
    public static boolean start(ServerPlayer p) {
        if (!Config.ZIP_ENABLED.get() || riding(p)) return false;
        ServerLevel level = p.serverLevel();
        Vec3 hand = p.getEyePosition().add(0, 0.4, 0);
        double best = Config.ZIP_GRAB.get();
        Ride pick = null;
        for (var t : Tethers.all(level)) {
            if (t.kind == Tethers.CHAIN) continue;
            BlockPos pa = BlockPos.of(t.a), pb = BlockPos.of(t.b);
            Vec3 a = Tethers.anchorPoint(pa, pb), b = Tethers.anchorPoint(pb, pa);
            if (Math.abs(a.y - b.y) < 1.0) continue;
            Vec3 hi = a.y > b.y ? a : b, lo = a.y > b.y ? b : a;
            double[] d = along(hand, hi, lo);
            if (d[0] > best) continue;
            best = d[0];
            pick = new Ride(hi, lo, hi.distanceTo(lo), d[1] * hi.distanceTo(lo));
        }
        if (pick == null) return false;
        RIDES.put(p.getUUID(), pick);
        TestTools.log("zip start length " + String.format("%.1f", pick.length));
        return true;
    }

    /** One tick of the ride. Returns false when it is over. */
    public static boolean tick(ServerPlayer p) {
        Ride r = RIDES.get(p.getUUID());
        if (r == null) return false;
        double speed = Config.ZIP_SPEED.get() / 20.0;
        double at = r.at + speed;
        if (p.isShiftKeyDown() || p.isRemoved() || at >= r.length) {
            RIDES.remove(p.getUUID());
            TestTools.log("zip end " + (at >= r.length ? "arrived" : "let go"));
            return false;
        }
        RIDES.put(p.getUUID(), new Ride(r.from, r.to, r.length, at));
        Vec3 pos = r.from.add(r.to.subtract(r.from).scale(at / r.length)).add(0, -HANG, 0);
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        if (p instanceof net.neoforged.neoforge.common.util.FakePlayer) p.setPos(pos.x, pos.y, pos.z);
        else p.teleportTo(p.serverLevel(), pos.x, pos.y, pos.z, p.getYRot(), p.getXRot());
        return true;
    }

    /** Where the last ride was (tests). */
    public static void clear(ServerPlayer p) { RIDES.remove(p.getUUID()); }

    public static final class Events {
        @SubscribeEvent
        public void onTick(PlayerTickEvent.Post e) {
            if (e.getEntity() instanceof ServerPlayer p && riding(p)) tick(p);
        }
    }
}
