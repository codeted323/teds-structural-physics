package com.ted.physics.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** Right-click a hanging rope (or a pulley) with rope to add a length at the bottom end. */
public class RopeItem extends BlockItem {
    public RopeItem(Block block, Properties p) { super(block, p); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos clicked = ctx.getClickedPos();
        var s = level.getBlockState(clicked);
        if ((Content.isRope(s) || Content.isPulley(s)) && !(ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown())) {
            BlockPos p = clicked;
            for (int i = 0; i < 384 && Content.isRope(level.getBlockState(p.below())); i++) p = p.below();
            BlockPos target = p.below();
            if (level.isOutsideBuildHeight(target) || !level.getBlockState(target).canBeReplaced()) return InteractionResult.FAIL;
            BlockPlaceContext bpc = BlockPlaceContext.at(new BlockPlaceContext(ctx), target, Direction.DOWN);
            return place(bpc);
        }
        return super.useOn(ctx);
    }
}
