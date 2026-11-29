package com.ted.physics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ted.physics.net.NotchPayload;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Partly cut logs: a dark wedge drawn into each cut side, growing with the cut, with grain lines bunched toward
 * the middle. On the last chop the wedge pulses red, and the tree creaks and sheds dust.
 */
public final class ClientNotches {
    /** Cut per side, indexed by Direction.get2DDataValue() (S, W, N, E). */
    public static final Long2ObjectOpenHashMap<float[]> CUT = new Long2ObjectOpenHashMap<>();
    /** At this much cut, one more chop fells it: the wedge goes red. */
    public static final float LAST_CHOP = 0.85f;
    private static long lastCreak = 0;

    // The log being chopped right now, so the wedge grows during the swing, not just after.
    private static long livePos = Long.MIN_VALUE;
    private static int liveFace = 0;
    private static float liveProg = 0f;
    private static java.lang.reflect.Field progressField;
    private static boolean progressFieldTried = false;

    private ClientNotches() {}

    public static void apply(NotchPayload p) {
        float[] f = p.faces();
        if (f[0] + f[1] + f[2] + f[3] <= 0) CUT.remove(p.pos());
        else CUT.put(p.pos(), f);
    }

    static float total(float[] f) { return Math.min(0.97f, f[0] + f[1] + f[2] + f[3]); }

    public static float total(BlockPos pos) {
        float[] f = CUT.get(pos.asLong());
        return f == null ? 0f : total(f);
    }

    /** Stored cut plus the swing in progress (for drawing only; break speed uses the stored cut). */
    static float[] shown(long pos) {
        float[] f = CUT.get(pos);
        if (pos != livePos || liveProg <= 0) return f;
        float[] out = f == null ? new float[4] : f.clone();
        float remaining = 1f - total(out);
        out[liveFace] += liveProg * Math.max(0f, remaining);
        return out;
    }

    private static float destroyProgress(net.minecraft.client.multiplayer.MultiPlayerGameMode gm) {
        if (!progressFieldTried) {
            progressFieldTried = true;
            try {
                progressField = net.minecraft.client.multiplayer.MultiPlayerGameMode.class.getDeclaredField("destroyProgress");
                progressField.setAccessible(true);
            } catch (Throwable t) { progressField = null; }
        }
        if (progressField != null) {
            try { return progressField.getFloat(gm); } catch (Throwable ignored) {}
        }
        int stage = gm.getDestroyStage();
        return stage < 0 ? 0f : stage / 10f;
    }

    private static boolean notchable(ClientLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).is(net.minecraft.tags.BlockTags.LOGS)) return false;
        return level.getBlockState(pos.above()).is(net.minecraft.tags.BlockTags.LOGS)
                && level.getBlockState(pos.above(2)).is(net.minecraft.tags.BlockTags.LOGS);
    }

    /** Every client tick: follow the player's swing on a trunk log and hide vanilla's cracks there. */
    static void tickLive(net.minecraft.client.Minecraft mc) {
        livePos = Long.MIN_VALUE;
        liveProg = 0f;
        var player = mc.player;
        var gm = mc.gameMode;
        if (player == null || gm == null || mc.level == null || player.isCreative()) return;
        try {
            if (com.ted.physics.Config.FELLING_MODE.get() != com.ted.physics.Config.FellingMode.LUMBERJACK) return;
        } catch (Throwable t) { return; }
        if (!gm.isDestroying()) return;
        if (!(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bhr)
                || bhr.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return;
        BlockPos pos = bhr.getBlockPos();
        if (!notchable(mc.level, pos)) return;
        Direction face = bhr.getDirection().getAxis().isHorizontal() ? bhr.getDirection() : player.getDirection().getOpposite();
        livePos = pos.asLong();
        liveFace = face.get2DDataValue();
        liveProg = Math.max(0f, Math.min(1f, destroyProgress(gm)));
        mc.level.destroyBlockProgress(player.getId(), pos, -1); // the wedge replaces the cracks
    }

    /** Creaks and dust when it's down to the last chop. */
    static void tick(ClientLevel level, Vec3 me, int tick) {
        if (CUT.isEmpty()) return;
        RandomSource rand = level.random;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (var e : CUT.long2ObjectEntrySet()) {
            float t = total(e.getValue());
            if (t < LAST_CHOP) continue;
            m.set(e.getLongKey());
            double dsq = me.distanceToSqr(m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5);
            if (dsq > 24 * 24 || !level.isLoaded(m)) continue;
            BlockState s = level.getBlockState(m);
            if (s.isAir()) continue;
            if (rand.nextFloat() < 0.3f) {
                level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, s),
                        m.getX() + rand.nextDouble(), m.getY() + 1 + rand.nextDouble() * 2, m.getZ() + rand.nextDouble(), 0, 0, 0);
            }
            long now = level.getGameTime();
            if (dsq < 16 * 16 && now - lastCreak > 30 && rand.nextFloat() < 0.4f) {
                lastCreak = now;
                level.playLocalSound(m.getX() + 0.5, m.getY() + 2, m.getZ() + 0.5, s.getSoundType().getHitSound(),
                        SoundSource.BLOCKS, 0.9f, 0.4f + rand.nextFloat() * 0.1f, false);
            }
        }
    }

    /** Draws the wedges (quads) and grain lines. Pose stack is already translated to world space. */
    static void render(ClientLevel level, PoseStack ps, VertexConsumer quads, VertexConsumer lines, Vec3 cam, long time, float partial) {
        if (CUT.isEmpty() && livePos == Long.MIN_VALUE) return;
        PoseStack.Pose pose = ps.last();
        for (long key : keys()) {
            BlockPos bp = BlockPos.of(key);
            if (cam.distanceToSqr(bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5) > 40 * 40) continue;
            if (level.getBlockState(bp).isAir()) continue;
            float[] f = shown(key);
            if (f == null) continue;
            boolean last = total(f) >= LAST_CHOP;
            float pulse = (float) (0.5 + 0.5 * Math.sin((time + partial) * 0.45));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                float c = f[d.get2DDataValue()];
                if (c <= 0.01f) continue;
                drawWedge(pose, quads, lines, bp, d, Math.min(1f, c), last, pulse, key);
            }
        }
    }

    private static void drawWedge(PoseStack.Pose pose, VertexConsumer q, VertexConsumer ln, BlockPos bp, Direction d,
                                  float c, boolean last, float pulse, long seed) {
        double eps = 0.004;
        Vec3 n = new Vec3(d.getStepX(), 0, d.getStepZ());
        Vec3 u = new Vec3(-n.z, 0, n.x);
        Vec3 face = new Vec3(bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5).add(n.scale(0.5 + eps));
        double h = Math.min(0.9, 0.12 + c * 0.78) / 2; // half the opening height
        double depth = Math.min(0.97, c * 0.97);
        int r, g, b, a = 235;
        if (last) { r = (int) (150 + 105 * pulse); g = 30; b = 20; }
        else { r = 48; g = 32; b = 18; }

        // Opening on the cut face.
        Vec3 tl = face.add(u.scale(0.5)).add(0, h, 0), tr = face.add(u.scale(-0.5)).add(0, h, 0);
        Vec3 bl = face.add(u.scale(0.5)).add(0, -h, 0), br = face.add(u.scale(-0.5)).add(0, -h, 0);
        quad(pose, q, tl, tr, br, bl, r, g, b, a);
        // Wedge profile on the two side faces: a triangle from the opening to the apex inside the log.
        for (int side = -1; side <= 1; side += 2) {
            Vec3 sideFace = face.add(n.scale(-eps)).add(u.scale(side * (0.5 + eps)));
            Vec3 top = sideFace.add(0, h, 0).add(n.scale(eps)), bot = sideFace.add(0, -h, 0).add(n.scale(eps));
            Vec3 apex = sideFace.add(n.scale(-depth));
            quad(pose, q, top, bot, apex, apex, r, g, b, a);
        }
        // Grain lines across the opening, bunched toward the middle (roughly a bell curve).
        int count = 3 + (int) (c * 14);
        java.util.Random rnd = new java.util.Random(seed * 31 + d.ordinal());
        for (int i = 0; i < count; i++) {
            double y = Math.max(-1, Math.min(1, rnd.nextGaussian() * 0.45)) * h;
            double half = 0.47 * (1 - Math.abs(y) / (h + 1e-6) * 0.5);
            Vec3 p0 = face.add(n.scale(eps)).add(u.scale(half)).add(0, y, 0);
            Vec3 p1 = face.add(n.scale(eps)).add(u.scale(-half)).add(0, y, 0);
            int lr = last ? 255 : 175, lg = last ? 140 : 128, lb = last ? 110 : 72;
            line(pose, ln, p0, p1, lr, lg, lb, 255);
        }
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer q, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int r, int g, int bl, int al) {
        // Both windings so it shows from either side.
        Vec3[] pts = {a, b, c, d};
        for (Vec3 p : pts) q.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, bl, al);
        for (int i = 3; i >= 0; i--) q.addVertex(pose, (float) pts[i].x, (float) pts[i].y, (float) pts[i].z).setColor(r, g, bl, al);
    }

    private static void line(PoseStack.Pose pose, VertexConsumer ln, Vec3 a, Vec3 b, int r, int g, int bl, int al) {
        Vec3 dir = b.subtract(a).normalize();
        ln.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, bl, al).setNormal(pose, (float) dir.x, (float) dir.y, (float) dir.z);
        ln.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(r, g, bl, al).setNormal(pose, (float) dir.x, (float) dir.y, (float) dir.z);
    }

    /** Heatmap: cut logs go green -> yellow -> red, reaching full red at the last chop (same as a span at its limit). */
    static long[] keys() {
        long[] k = CUT.keySet().toLongArray();
        if (livePos != Long.MIN_VALUE && !CUT.containsKey(livePos)) {
            k = java.util.Arrays.copyOf(k, k.length + 1);
            k[k.length - 1] = livePos;
        }
        return k;
    }

    static boolean any() { return !CUT.isEmpty() || livePos != Long.MIN_VALUE; }

    static void renderHeat(PoseStack ps, VertexConsumer vc, Vec3 cam, double range) {
        for (long key : keys()) {
            BlockPos m = BlockPos.of(key);
            float[] fs = shown(key);
            if (fs == null) continue;
            if (cam.distanceToSqr(m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5) > range * range) continue;
            float t = Math.min(1f, total(fs) / LAST_CHOP);
            float r, g;
            if (t < 0.5f) { r = t * 2f; g = 1f; } else { r = 1f; g = 1f - (t - 0.5f) * 2f; }
            double eps = 0.006;
            LevelRenderer.addChainedFilledBoxVertices(ps, vc,
                    m.getX() - eps, m.getY() - eps, m.getZ() - eps,
                    m.getX() + 1 + eps, m.getY() + 1 + eps, m.getZ() + 1 + eps,
                    r, g, 0.1f, 0.25f + 0.3f * t);
        }
    }

    public static void reset() { CUT.clear(); }
}
