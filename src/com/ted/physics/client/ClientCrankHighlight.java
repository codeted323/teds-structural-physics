package com.ted.physics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ted.physics.TedPhysics;
import com.ted.physics.content.CrankBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

/** Looking at a crank wheel: only the half you'd turn lights up (green = up, orange = down). */
@EventBusSubscriber(modid = TedPhysics.MODID, value = Dist.CLIENT)
public final class ClientCrankHighlight {
    private ClientCrankHighlight() {}

    @SubscribeEvent
    public static void onHighlight(RenderHighlightEvent.Block e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        BlockHitResult hit = e.getTarget();
        BlockPos pos = hit.getBlockPos();
        BlockState s = mc.level.getBlockState(pos);
        if (!(s.getBlock() instanceof CrankBlock)) return;
        Vec3 cam = e.getCamera().getPosition();
        // A crank riding a moving lift lives elsewhere (the physics engine draws it moved); leave those alone.
        if (cam.distanceToSqr(Vec3.atCenterOf(pos)) > 12 * 12) return;
        boolean down = mc.player.isShiftKeyDown() || hit.getLocation().y - pos.getY() < 0.5;
        var shape = s.getShape(mc.level, pos);
        if (shape.isEmpty()) return;
        AABB b = shape.bounds();
        AABB half = down ? new AABB(b.minX, b.minY, b.minZ, b.maxX, 0.5, b.maxZ) : new AABB(b.minX, 0.5, b.minZ, b.maxX, b.maxY, b.maxZ);
        e.setCanceled(true);
        PoseStack ps = e.getPoseStack();
        VertexConsumer vc = e.getMultiBufferSource().getBuffer(RenderType.lines());
        ps.pushPose();
        ps.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
        LevelRenderer.renderLineBox(ps, vc, b, 0f, 0f, 0f, 0.35f);
        if (down) LevelRenderer.renderLineBox(ps, vc, half.inflate(0.004), 1f, 0.55f, 0.1f, 1f);
        else LevelRenderer.renderLineBox(ps, vc, half.inflate(0.004), 0.35f, 1f, 0.35f, 1f);
        ps.popPose();
    }
}
