package com.ted.physics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ted.physics.net.HookPayload;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Draws a sagging rope from each hooking player's hand to what they've hooked. */
public final class ClientHooks {
    private static final Int2ObjectOpenHashMap<Vec3> TARGETS = new Int2ObjectOpenHashMap<>();

    private ClientHooks() {}

    public static void apply(HookPayload p) {
        if (p.active()) TARGETS.put(p.playerId(), new Vec3(p.x(), p.y(), p.z()));
        else TARGETS.remove(p.playerId());
    }

    public static void reset() { TARGETS.clear(); }

    /** How far the rope lets you get from the hooked point before it goes taut (horizontal, from your feet). */
    private static final double ROPE = com.ted.physics.HookService.TETHER + 0.6;

    /** Holding an item normally slows you to a crawl; dragging a log you walk at about 60% speed instead. */
    public static void onInput(net.neoforged.neoforge.client.event.MovementInputUpdateEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.getEntity() != mc.player || !TARGETS.containsKey(mc.player.getId())) return;
        if (!mc.player.isUsingItem()) return;
        var in = e.getInput();
        in.forwardImpulse *= 3f;  // vanilla multiplies by 0.2 right after this
        in.leftImpulse *= 3f;
    }

    /** The rope doesn't stretch: once it's taut you can't walk farther away, you pull the log along instead. */
    public static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.getEntity() != mc.player) return;
        Player p = mc.player;
        limitLaunch(p);
        Vec3 t = TARGETS.get(p.getId());
        if (t == null) return;
        double dx = p.getX() - t.x, dz = p.getZ() - t.z;
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d <= ROPE || d < 1e-4) return;
        double nx = dx / d, nz = dz / d;
        Vec3 v = p.getDeltaMovement();
        double out = v.x * nx + v.z * nz;
        // Mostly blocks walking away, but lets you strain against a wedged log; the rope slips off
        // after a second of that rather than pinning you in place.
        double remove = Math.max(0, out) * 0.8;
        p.setDeltaMovement(v.x - nx * remove, v.y, v.z - nz * remove);
    }

    /** Cap the odd physics launch (a spinning tree flicking you a mile). Elytra and riptide are left alone. */
    private static void limitLaunch(Player p) {
        if (p.isFallFlying() || p.isAutoSpinAttack() || p.isPassenger() || p.getAbilities().flying) return;
        Vec3 v = p.getDeltaMovement();
        double h = Math.sqrt(v.x * v.x + v.z * v.z);
        double maxH = 1.1, maxUp = 0.9; // blocks per tick (a strong knockback is about 0.5)
        if (h <= maxH && v.y <= maxUp) return;
        double k = h > maxH ? maxH / h : 1;
        p.setDeltaMovement(v.x * k, Math.min(v.y, maxUp), v.z * k);
    }

    static void render(PoseStack ps, VertexConsumer vc, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || TARGETS.isEmpty()) return;
        PoseStack.Pose pose = ps.last();
        for (var e : TARGETS.int2ObjectEntrySet()) {
            Entity ent = mc.level.getEntity(e.getIntKey());
            if (!(ent instanceof Player pl)) continue;
            Vec3 base = pl.getPosition(partial);
            Vec3 look = pl.getViewVector(partial);
            Vec3 side = new Vec3(-look.z, 0, look.x).normalize();
            Vec3 hand = base.add(0, pl.getEyeHeight() * 0.72, 0).add(look.scale(0.6)).add(side.scale(0.35));
            Vec3 end = e.getValue();
            int segs = 12;
            double len = hand.distanceTo(end);
            double sag = Math.min(1.2, len * 0.06);
            Vec3 prev = hand;
            for (int i = 1; i <= segs; i++) {
                double t = i / (double) segs;
                Vec3 pt = hand.lerp(end, t).add(0, -sag * 4 * t * (1 - t), 0);
                Vec3 d = pt.subtract(prev).normalize();
                vc.addVertex(pose, (float) prev.x, (float) prev.y, (float) prev.z).setColor(120, 85, 50, 255)
                        .setNormal(pose, (float) d.x, (float) d.y, (float) d.z);
                vc.addVertex(pose, (float) pt.x, (float) pt.y, (float) pt.z).setColor(120, 85, 50, 255)
                        .setNormal(pose, (float) d.x, (float) d.y, (float) d.z);
                prev = pt;
            }
        }
    }
}
