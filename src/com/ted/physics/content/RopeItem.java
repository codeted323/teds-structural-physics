package com.ted.physics.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Rope pays out downward, up to 10 per click (or whatever you're carrying), until it reaches the bottom.
 * Click a hanging rope or a pulley to add to the bottom end, or a block's underside or side to start a new rope.
 */
public class RopeItem extends BlockItem {
    public static final int PER_CLICK = 10;

    public RopeItem(Block block, Properties p) { super(block, p); }

    /** Room for rope at this cell: air, something like grass, or still water (the rope hangs in it). Not lava. */
    public static boolean open(Level level, BlockPos p) {
        if (level.isOutsideBuildHeight(p)) return false;
        BlockState s = level.getBlockState(p);
        if (s.isAir()) return true;
        if (!s.canBeReplaced()) return false;
        var f = s.getFluidState();
        return f.isEmpty() || (f.is(net.minecraft.tags.FluidTags.WATER) && f.isSource());
    }

    /** The rope state for a cell, waterlogged if it's in water. */
    public static BlockState inCell(Level level, BlockPos p, BlockState rope) {
        return rope.setValue(RopeBlock.WATERLOGGED, level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER));
    }

    /** The lowest rope (or the pulley) in a hanging chain that includes pos. */
    public static BlockPos bottomOf(Level level, BlockPos pos) {
        BlockPos p = pos;
        for (int i = 0; i < 1024 && Content.isRope(level.getBlockState(p.below())); i++) p = p.below();
        return p;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        BlockPos clicked = ctx.getClickedPos();
        BlockState s = level.getBlockState(clicked);
        BlockPos start;
        Direction tie = null;
        if ((Content.isRope(s) || Content.isPulley(s)) && !(player != null && player.isShiftKeyDown())) {
            start = bottomOf(level, clicked).below();
        } else if (ctx.getClickedFace() == Direction.UP && player != null
                && open(level, clicked.relative(player.getDirection())) && open(level, clicked.relative(player.getDirection()).below())) {
            // Clicked the top of a block at a drop: the rope goes over the edge in front of you, tied to that block.
            start = clicked.relative(player.getDirection());
            tie = player.getDirection().getOpposite();
        } else {
            BlockPlaceContext bpc = new BlockPlaceContext(ctx);
            start = bpc.getClickedPos();
            tie = ctx.getClickedFace().getOpposite();
            if (!bpc.canPlace()) return InteractionResult.FAIL;
        }
        if (!open(level, start)) {
            if (player != null && !level.isClientSide) player.displayClientMessage(Component.translatable("tedphysics.rope.bottom"), true);
            return InteractionResult.FAIL;
        }
        BlockState first = ((RopeBlock) getBlock()).stateFor(level, start, tie);
        if (first == null) return InteractionResult.FAIL;
        BlockState rope = getBlock().defaultBlockState();
        if (level instanceof ServerLevel sl) {
            ItemStack stack = ctx.getItemInHand();
            boolean creative = player != null && player.getAbilities().instabuild;
            int budget = creative ? PER_CLICK : Math.min(PER_CLICK, stack.getCount());
            int placed = 0;
            BlockPos p = start;
            while (placed < budget && open(sl, p)) {
                sl.setBlock(p, inCell(sl, p, placed == 0 ? first : rope), 3);
                placed++;
                p = p.below();
            }
            if (!creative) stack.shrink(placed);
            sl.playSound(null, start, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.0f, 0.8f);
            if (placed > 1) sl.playSound(null, p, SoundEvents.WOOL_STEP, SoundSource.BLOCKS, 0.8f, 0.6f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
