package com.ted.physics.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ted.physics.Config;
import com.ted.physics.TedPhysics;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = TedPhysics.MODID, value = Dist.CLIENT)
public final class StressEffects {
    public static final KeyMapping STRESS_VIEW = new KeyMapping("key.tedphysics.stress_view",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, "key.categories.tedphysics");

    /** No key by default (J belongs to the Backwoods journal, which has a Field Guide button); bind one in Controls. */
    public static final KeyMapping FIELD_GUIDE = new KeyMapping("key.tedphysics.field_guide",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.tedphysics");

    private static boolean heatmap = false;
    public static boolean heatmapOn() { return heatmap; }
    private static boolean initialized = false;
    private static int tick = 0;
    private static long lastCreak = 0;
    private static final Long2IntOpenHashMap CRACK_IDS = new Long2IntOpenHashMap();
    private static int nextCrackId = 0x7A000000;

    private StressEffects() {}

    @EventBusSubscriber(modid = TedPhysics.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) { e.register(STRESS_VIEW); e.register(FIELD_GUIDE); }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        ClientStress.reset();
        ClientHooks.reset();
        ClientNotches.reset();
    }

    @SubscribeEvent
    public static void onInput(net.neoforged.neoforge.client.event.MovementInputUpdateEvent e) { ClientHooks.onInput(e); }

    @SubscribeEvent
    public static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Pre e) {
        if (e.getEntity().level().isClientSide) ClientHooks.onPlayerTick(e);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!initialized) {
            initialized = true;
            heatmap = Config.INDICATOR_LEVEL.get() >= 2;
        }
        while (STRESS_VIEW.consumeClick()) {
            heatmap = !heatmap;
            if (mc.player != null) mc.player.displayClientMessage(
                    Component.translatable(heatmap ? "tedphysics.stress_view.on" : "tedphysics.stress_view.off"), true);
        }
        while (FIELD_GUIDE.consumeClick()) openGuide(mc);
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()) return;
        ClientNotches.tickLive(mc);
        if (++tick % 5 != 0) return;
        ClientNotches.tick(level, mc.player.position(), tick);
        int levelSetting = Config.INDICATOR_LEVEL.get();
        if (levelSetting <= 0) {
            if (!CRACK_IDS.isEmpty()) clearAllCracks();
            return;
        }
        double range = Config.INDICATOR_RANGE.get();
        double crackRange = Math.min(range, 32);
        Vec3 me = mc.player.position();
        RandomSource rand = level.random;
        LongArrayList gone = new LongArrayList();
        LongArrayList creakCandidates = new LongArrayList();
        boolean refreshCracks = tick % 20 == 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (Long2ByteMap.Entry en : ClientStress.STRESS.long2ByteEntrySet()) {
            long key = en.getLongKey();
            int pct = en.getByteValue();
            m.set(key);
            double dsq = me.distanceToSqr(m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5);
            if (dsq > range * range) {
                if (CRACK_IDS.containsKey(key)) clearCrack(key);
                continue;
            }
            if (!level.isLoaded(m)) continue;
            BlockState state = level.getBlockState(m);
            if (state.isAir()) { gone.add(key); continue; }

            // Fractures: vanilla crack overlay, deeper as stress rises.
            if (pct >= 50 && dsq <= crackRange * crackRange) {
                if (refreshCracks || !CRACK_IDS.containsKey(key)) {
                    int id = CRACK_IDS.computeIfAbsent(key, k -> nextCrackId++);
                    int stage = Math.min(9, (pct - 50) * 10 / 50);
                    mc.levelRenderer.destroyBlockProgress(id, m.immutable(), stage);
                }
            } else if (CRACK_IDS.containsKey(key)) {
                clearCrack(key);
            }
            // Dust trickling out from underneath.
            if (pct >= 60 && rand.nextFloat() < (pct - 60) / 40f * 0.25f) {
                level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, state),
                        m.getX() + rand.nextDouble(), m.getY() - 0.05, m.getZ() + rand.nextDouble(), 0, 0, 0);
            }
            // Smoke-like puffs when it's about to go.
            if (pct >= 85 && rand.nextFloat() < 0.06f) {
                level.addParticle(ParticleTypes.SMOKE,
                        m.getX() + rand.nextDouble(), m.getY() + rand.nextDouble(), m.getZ() + rand.nextDouble(), 0, 0.01, 0);
            }
            if (pct >= 75 && dsq < 20 * 20) creakCandidates.add(key);
        }
        for (long g : gone) { ClientStress.STRESS.remove(g); clearCrack(g); }

        // Creaks and groans, at most one every ~1.5 s.
        long now = level.getGameTime();
        if (!creakCandidates.isEmpty() && now - lastCreak > 30 && rand.nextFloat() < 0.35f) {
            lastCreak = now;
            m.set(creakCandidates.getLong(rand.nextInt(creakCandidates.size())));
            BlockState s = level.getBlockState(m);
            level.playLocalSound(m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5, s.getSoundType().getHitSound(),
                    SoundSource.BLOCKS, 0.7f, 0.45f + rand.nextFloat() * 0.15f, false);
            if (rand.nextBoolean()) {
                level.playLocalSound(m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5, s.getSoundType().getStepSound(),
                        SoundSource.BLOCKS, 0.5f, 0.4f, false);
            }
        }
    }

    private static void openGuide(Minecraft mc) {
        if (mc.player == null || mc.screen != null) return;
        var adv = mc.player.connection.getAdvancements();
        var root = adv.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "guide/root"));
        if (root != null) adv.setSelectedTab(root, true);
        mc.setScreen(new net.minecraft.client.gui.screens.advancements.AdvancementsScreen(adv));
    }

    static void clearCrack(long key) {
        if (!CRACK_IDS.containsKey(key)) return;
        int id = CRACK_IDS.remove(key);
        Minecraft mc = Minecraft.getInstance();
        if (mc.levelRenderer != null) mc.levelRenderer.destroyBlockProgress(id, BlockPos.of(key), -1);
    }

    static void clearAllCracks() {
        for (long k : CRACK_IDS.keySet().toLongArray()) clearCrack(k);
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = e.getCamera().getPosition();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource bs = mc.renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);

        // Log Hook ropes (always shown) and, in stress view, outlines of loose physics objects.
        VertexConsumer lines = bs.getBuffer(RenderType.lines());
        ClientHooks.render(ps, lines, partial);
        if (heatmap) {
            try {
                var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(mc.level);
                if (container != null) {
                    double range = Config.INDICATOR_RANGE.get();
                    for (var sub : container.getAllSubLevels()) {
                        var bb = sub.boundingBox();
                        double cx = (bb.minX() + bb.maxX()) / 2, cy = (bb.minY() + bb.maxY()) / 2, cz = (bb.minZ() + bb.maxZ()) / 2;
                        if (cam.distanceToSqr(cx, cy, cz) > range * range) continue;
                        if ((bb.maxX() - bb.minX()) * (bb.maxY() - bb.minY()) * (bb.maxZ() - bb.minZ()) > 65536) continue;
                        LevelRenderer.renderLineBox(ps, lines, new net.minecraft.world.phys.AABB(
                                bb.minX(), bb.minY(), bb.minZ(), bb.maxX(), bb.maxY(), bb.maxZ()).inflate(0.02),
                                0.72f, 0.45f, 1.0f, 1.0f);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        // Notched logs: wedge + grain lines.
        VertexConsumer quads = bs.getBuffer(RenderType.debugQuads());
        ClientNotches.render(mc.level, ps, quads, lines, cam, mc.level.getGameTime(), partial);
        bs.endBatch(RenderType.debugQuads());
        bs.endBatch(RenderType.lines());

        if (heatmap && ClientNotches.any()) {
            VertexConsumer heat = bs.getBuffer(RenderType.debugFilledBox());
            ClientNotches.renderHeat(ps, heat, cam, Config.INDICATOR_RANGE.get());
            bs.endBatch(RenderType.debugFilledBox());
        }

        if (heatmap && !ClientStress.STRESS.isEmpty()) {
            double range = Config.INDICATOR_RANGE.get();
            VertexConsumer vc = bs.getBuffer(RenderType.debugFilledBox());
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (Long2ByteMap.Entry en : ClientStress.STRESS.long2ByteEntrySet()) {
                m.set(en.getLongKey());
                if (cam.distanceToSqr(m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5) > range * range) continue;
                float t = Math.max(0, Math.min(100, en.getByteValue())) / 100f;
                float r, g;
                if (t < 0.5f) { r = t * 2f; g = 1f; } else { r = 1f; g = 1f - (t - 0.5f) * 2f; }
                float a = 0.22f + 0.28f * t;
                double eps = 0.003;
                LevelRenderer.addChainedFilledBoxVertices(ps, vc,
                        m.getX() - eps, m.getY() - eps, m.getZ() - eps,
                        m.getX() + 1 + eps, m.getY() + 1 + eps, m.getZ() + 1 + eps,
                        r, g, 0.1f, a);
            }
            bs.endBatch(RenderType.debugFilledBox());
        }
        ps.popPose();
    }
}
