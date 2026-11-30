package com.ted.physics.client;

import com.ted.physics.TedPhysics;
import com.ted.physics.content.Content;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** Look at a rope or pulley: a line under the crosshair says how long the rope is and how far it is to the bottom. */
@EventBusSubscriber(modid = TedPhysics.MODID, value = Dist.CLIENT)
public final class ClientRopeHud {
    private ClientRopeHud() {}

    private static Component line;
    private static int tick;

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        if (++tick % 2 != 0) return;
        Minecraft mc = Minecraft.getInstance();
        line = null;
        if (mc.level == null || mc.player == null || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.BLOCK) return;
        BlockPos hit = ((BlockHitResult) mc.hitResult).getBlockPos();
        Level level = mc.level;
        BlockState s = level.getBlockState(hit);
        if (Content.isCrank(s)) {
            boolean down = mc.player.isShiftKeyDown() || mc.hitResult.getLocation().y - hit.getY() < 0.5;
            line = Component.translatable(down ? "tedphysics.crank.hud_down" : "tedphysics.crank.hud_up");
            return;
        }
        boolean pulley = Content.isPulley(s);
        if (!pulley && !Content.isRope(s)) return;
        BlockPos top = hit;
        if (!pulley) while (Content.isRope(level.getBlockState(top.above()))) top = top.above();
        int len = 0;
        BlockPos p = pulley ? hit.below() : top;
        while (len < 1024 && Content.isRope(level.getBlockState(p))) { len++; p = p.below(); }
        // p is now the first cell below the rope's end
        int gap = 0;
        boolean found = false;
        BlockPos q = p;
        while (gap < 320 && !level.isOutsideBuildHeight(q)) {
            BlockState b = level.getBlockState(q);
            boolean open = b.isAir() || (b.canBeReplaced() && b.getFluidState().isEmpty());
            if (!open) { found = true; break; }
            gap++;
            q = q.below();
        }
        String pre = pulley ? "tedphysics.pulley.hud" : "tedphysics.rope.hud";
        if (found && gap == 0) line = Component.translatable(pre + "_bottom", len);
        else if (found) line = Component.translatable(pre, len, gap);
        else line = Component.translatable("tedphysics.rope.hud_far", len);
    }

    @SubscribeEvent
    public static void onRender(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (line == null || mc.options.hideGui || mc.screen != null) return;
        var g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        g.drawCenteredString(mc.font, line, w / 2, h / 2 + 12, 0xFFE8D7A8);
    }
}
