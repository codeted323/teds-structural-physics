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
        HookService.start(sp, target);
        player.displayClientMessage(Component.translatable("tedphysics.log_hook.hooked"), true);
        sl.playSound(null, player.blockPosition(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1f, 0.8f);
        sl.playSound(null, player.blockPosition(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1f, 1f);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    static ServerSubLevel findTarget(ServerLevel sl, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        ServerSubLevel best = null;
        double bestScore = -1;
        for (ServerSubLevel s : TreeService.nearby(sl, eye, 14)) {
            Vector3dc p = s.logicalPose().position();
            Vec3 to = new Vec3(p.x() - eye.x, p.y() - eye.y, p.z() - eye.z);
            double dist = to.length();
            if (dist < 0.5) continue;
            double dot = to.normalize().dot(look);
            if (dot < 0.7) continue;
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
            if (!built) msg = Component.translatable("tedphysics.inspect.natural", state.getBlock().getName());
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
