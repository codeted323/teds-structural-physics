package com.ted.physics.content;

import com.ted.physics.Hints;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.block.Blocks;

/**
 * Click a pulley (or the rope hanging from one) with a basket to hook it on: any hanging rope winds up onto the
 * pulley and the basket hangs right under it, ready for a crank and a carriage. Elsewhere it places normally.
 */
public class BasketItem extends BlockItem {
    public BasketItem(Block block, Properties p) { super(block, p); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        BlockPos clicked = ctx.getClickedPos();
        if (player != null && player.isShiftKeyDown()) return super.useOn(ctx);
        BlockPos pulley = null;
        if (Content.isPulley(level.getBlockState(clicked))) pulley = clicked;
        else if (Content.isRope(level.getBlockState(clicked))) {
            BlockPos p = clicked;
            for (int i = 0; i < 1024 && Content.isRope(level.getBlockState(p.above())); i++) p = p.above();
            if (Content.isPulley(level.getBlockState(p.above()))) pulley = p.above();
        }
        if (pulley == null) return super.useOn(ctx);
        BlockPos bottom = RopeItem.bottomOf(level, pulley);
        if (Content.isBasket(level.getBlockState(bottom.below()))) {
            if (player != null && !level.isClientSide) player.displayClientMessage(Component.translatable("tedphysics.lift.has_basket"), true);
            return InteractionResult.FAIL;
        }
        if (level instanceof ServerLevel sl) {
            // Wind the hanging rope up, from the bottom so nothing drops, and hand back rope the player hung.
            int give = 0;
            for (BlockPos p = bottom; !p.equals(pulley); p = p.above()) {
                var s = sl.getBlockState(p);
                if (!Content.isRope(s)) break;
                if (!s.getValue(RopeBlock.SPOOLED)) give++;
                sl.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            BlockPos under = pulley.below();
            if (!sl.getBlockState(under).canBeReplaced()) return InteractionResult.FAIL;
            InteractionResult r = place(BlockPlaceContext.at(new BlockPlaceContext(ctx), under, Direction.DOWN));
            if (give > 0 && player != null) {
                ItemStack back = new ItemStack(Content.ROPE_ITEM.get(), give);
                if (!player.getInventory().add(back)) player.drop(back, false);
            }
            sl.playSound(null, under, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.0f, 0.7f);
            if (player != null) {
                player.displayClientMessage(Component.translatable("tedphysics.lift.hooked"), true);
                if (player instanceof ServerPlayer sp) Hints.once(sp, "basket_hooked");
            }
            return r;
        }
        return InteractionResult.sidedSuccess(true);
    }
}
