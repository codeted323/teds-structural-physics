package com.ted.physics;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;

import java.util.List;

/**
 * Hold right-click on a fallen log or loose chunk to hook it and drag it along the ground.
 * Sneak + right-click a block to read its stress.
 */
public class LogHookItem extends Item {
    public LogHookItem(Properties props) { super(props); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }
        ServerSubLevel target = findTarget(sl, player);
        if (target == null) {
            player.displayClientMessage(Component.translatable("tedphysics.log_hook.nothing"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (!HookService.start(sp, target)) {
            player.displayClientMessage(Component.translatable("tedphysics.log_hook.nothing"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.displayClientMessage(Component.translatable("tedphysics.log_hook.hooked"), true);
        sl.playSound(null, player.blockPosition(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1f, 0.8f);
        sl.playSound(null, player.blockPosition(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1f, 1f);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    /** Whatever loose object the crosshair is on (any of its blocks, not just its middle), within 6 blocks. */
    static ServerSubLevel findTarget(ServerLevel sl, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        java.util.List<ServerSubLevel> near = TreeService.nearby(sl, eye, 40);
        if (near.isEmpty()) return null;
        // Stop at the first real (world) block in the way.
        double maxReach = 6.0;
        var hit = sl.clip(new net.minecraft.world.level.ClipContext(eye, eye.add(look.scale(maxReach)),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) maxReach = hit.getLocation().distanceTo(eye) + 0.3;
        for (double d = 0.3; d <= maxReach; d += 0.2) {
            Vec3 pt = eye.add(look.scale(d));
            for (ServerSubLevel s : near) {
                try {
                    var bb = s.boundingBox();
                    if (pt.x < bb.minX() - 0.5 || pt.x > bb.maxX() + 0.5 || pt.y < bb.minY() - 0.5 || pt.y > bb.maxY() + 0.5
                            || pt.z < bb.minZ() - 0.5 || pt.z > bb.maxZ() + 0.5) continue;
                    Vec3 local = s.logicalPose().transformPositionInverse(pt);
                    if (!sl.getBlockState(net.minecraft.core.BlockPos.containing(local)).isAir()) return s;
                } catch (Throwable ignored) {}
            }
        }
        // Fallback: roughly looking at its middle, close by.
        ServerSubLevel best = null;
        double bestScore = -1;
        for (ServerSubLevel s : near) {
            Vector3dc p = s.logicalPose().position();
            Vec3 to = new Vec3(p.x() - eye.x, p.y() - eye.y, p.z() - eye.z);
            double dist = to.length();
            if (dist < 0.5 || dist > 14) continue;
            double dot = to.normalize().dot(look);
            if (dot < 0.8) continue;
            double score = dot - dist * 0.01;
            if (score > bestScore) { bestScore = score; best = s; }
        }
        return best;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) { return 72000; }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.SPEAR; }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (!(entity instanceof ServerPlayer sp)) return;
        if (!HookService.pull(sp)) {
            sp.stopUsingItem();
            return;
        }
        int held = getUseDuration(stack, entity) - remaining;
        if (held % 30 == 0) {
            stack.hurtAndBreak(1, sp, LivingEntity.getSlotForHand(sp.getUsedItemHand()));
            sp.serverLevel().playSound(null, sp.blockPosition(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 0.4f, 0.7f);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
        if (entity instanceof ServerPlayer sp) {
            HookService.stop(sp);
            sp.serverLevel().playSound(null, sp.blockPosition(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.8f, 0.9f);
        }
    }

    /** Sneak + right-click a block to read its stress. */
    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || !player.isShiftKeyDown()) return InteractionResult.PASS;
        if (ctx.getLevel() instanceof ServerLevel sl) {
            var pos = ctx.getClickedPos();
            var state = sl.getBlockState(pos);
            boolean built = PlacedBlocks.get(sl).isPlaced(pos);
            int pct = StressEngine.stressAt(sl, pos);
            int limit = Materials.limit(state);
            Component msg;
            int roof = SoilRoofs.stressAt(sl, pos);
            if (!built && roof >= 0) {
                double left = SoilRoofs.secondsLeft(sl, pos);
                if (left >= 0) msg = Component.translatable("tedphysics.inspect.roof_failing", state.getBlock().getName(), (int) Math.ceil(left));
                else if (roof <= 10) msg = Component.translatable("tedphysics.inspect.roof_held", state.getBlock().getName());
                else msg = Component.translatable("tedphysics.inspect.roof", state.getBlock().getName(), roof);
            } else if (!built) msg = Component.translatable("tedphysics.inspect.natural", state.getBlock().getName());
            else if (pct < 0) msg = Component.translatable("tedphysics.inspect.unknown", state.getBlock().getName(), limit);
            else msg = Component.translatable("tedphysics.inspect.stress", state.getBlock().getName(), pct, limit);
            player.displayClientMessage(msg, true);
            StressEngine.markDirty(sl, pos);
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tedphysics.log_hook.tip"));
        tooltip.add(Component.translatable("tedphysics.log_hook.tip2"));
    }
}
