package com.ted.physics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ted.physics.Config;
import com.ted.physics.TedPhysics;
import com.ted.physics.Tethers;
import com.ted.physics.content.Content;
import com.ted.physics.net.TetherPayload;
import com.ted.physics.net.TetherPendingPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Draws rope and chain tethers as sagging lines, tinted by load in stress view, and the "how much rope" line. */
@EventBusSubscriber(modid = TedPhysics.MODID, value = Dist.CLIENT)
public final class ClientTethers {
    private ClientTethers() {}

    private static long[] A = new long[0], B = new long[0];
    private static byte[] KIND = new byte[0], LOAD = new byte[0];
    private static long pendingPos;
    private static int pendingKind = -1;

    private static final ResourceLocation ROPE_TEX = ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "textures/block/rope.png");
    private static final ResourceLocation CHAIN_TEX = ResourceLocation.withDefaultNamespace("textures/block/chain.png");

    public static void apply(TetherPayload p) { A = p.a(); B = p.b(); KIND = p.kind(); LOAD = p.load(); }

    public static void pending(TetherPendingPayload p) { pendingPos = p.pos(); pendingKind = p.kind(); }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        A = new long[0]; B = new long[0]; KIND = new byte[0]; LOAD = new byte[0]; pendingKind = -1;
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || A.length == 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource bs = mc.renderBuffers().bufferSource();
        boolean heat = StressEffects.heatmapOn();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        for (int kind = 0; kind < 2; kind++) {
            VertexConsumer vc = bs.getBuffer(RenderType.entityCutoutNoCull(kind == Tethers.CHAIN ? CHAIN_TEX : ROPE_TEX));
            for (int i = 0; i < A.length; i++) {
                if (KIND[i] != kind) continue;
                BlockPos a = BlockPos.of(A[i]), b = BlockPos.of(B[i]);
                Vec3 pa = Tethers.anchorPoint(a, b), pb = Tethers.anchorPoint(b, a);
                if (pa.distanceToSqr(cam) > 160 * 160 && pb.distanceToSqr(cam) > 160 * 160) continue;
                draw(ps, vc, mc, pa, pb, kind, heat ? LOAD[i] : -1);
            }
            bs.endBatch(RenderType.entityCutoutNoCull(kind == Tethers.CHAIN ? CHAIN_TEX : ROPE_TEX));
        }
        ps.popPose();
    }

    private static void draw(PoseStack ps, VertexConsumer vc, Minecraft mc, Vec3 pa, Vec3 pb, int kind, int load) {
        double len = pa.distanceTo(pb);
        double tight = load < 0 ? 0.3 : Math.min(1, load / 100.0);
        double sag = len * (kind == Tethers.CHAIN ? 0.06 : 0.05) * (1 - 0.7 * tight);
        int n = Math.max(2, (int) Math.ceil(len));
        float w = kind == Tethers.CHAIN ? 0.19f : 0.11f;
        float u0 = kind == Tethers.CHAIN ? 0f : 6 / 16f, u1 = kind == Tethers.CHAIN ? 3 / 16f : 10 / 16f;
        int r = 255, g = 255, bl = 255;
        if (load >= 0) {
            float t = load / 100f;
            if (t < 0.5f) { r = (int) (t * 2 * 255); g = 255; } else { r = 255; g = (int) ((1 - (t - 0.5f) * 2) * 255); }
            bl = 40;
        }
        Matrix4f mat = ps.last().pose();
        Vec3 prev = pa;
        for (int k = 1; k <= n; k++) {
            double t = k / (double) n;
            Vec3 cur = pa.lerp(pb, t).subtract(0, sag * 4 * t * (1 - t), 0);
            Vec3 d = cur.subtract(prev);
            Vec3 s1 = d.cross(new Vec3(0, 1, 0));
            if (s1.lengthSqr() < 1e-6) s1 = new Vec3(1, 0, 0);
            s1 = s1.normalize().scale(w / 2);
            Vec3 s2 = d.cross(s1).normalize().scale(w / 2);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(prev.add(cur).scale(0.5)));
            float v1 = (float) Math.min(1, d.length());
            quad(vc, mat, prev, cur, s1, u0, u1, v1, r, g, bl, light);
            quad(vc, mat, prev, cur, s2, u0, u1, v1, r, g, bl, light);
            prev = cur;
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Vec3 p0, Vec3 p1, Vec3 s, float u0, float u1, float v1,
                             int r, int g, int b, int light) {
        vert(vc, m, p0.subtract(s), u0, 0, r, g, b, light);
        vert(vc, m, p0.add(s), u1, 0, r, g, b, light);
        vert(vc, m, p1.add(s), u1, v1, r, g, b, light);
        vert(vc, m, p1.subtract(s), u0, v1, r, g, b, light);
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float v, int r, int g, int b, int light) {
        vc.addVertex(m, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post e) {
        if (pendingKind < 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) return;
        if (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.BLOCK) return;
        BlockPos target = ((BlockHitResult) mc.hitResult).getBlockPos();
        BlockPos a = BlockPos.of(pendingPos);
        if (target.equals(a)) return;
        int len = Tethers.length(a, target);
        int max = Config.TETHER_MAX_LENGTH.get();
        boolean creative = mc.player.getAbilities().instabuild;
        int have = 0;
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (pendingKind == Tethers.CHAIN ? s.is(net.minecraft.world.item.Items.CHAIN) : s.is(Content.ROPE_ITEM.get())) have += s.getCount();
        }
        Component line;
        int color = 0xFFE8D7A8;
        if (len > max) { line = Component.translatable("tedphysics.tether.hud_long", len, max); color = 0xFFFF6A5A; }
        else if (!creative && len > have) { line = Component.translatable("tedphysics.tether.hud_short", len, have); color = 0xFFFF6A5A; }
        else line = Component.translatable("tedphysics.tether.hud", len, creative ? "∞" : String.valueOf(have - len));
        var g = e.getGuiGraphics();
        g.drawCenteredString(mc.font, line, g.guiWidth() / 2, g.guiHeight() / 2 + 24, color);
    }
}
