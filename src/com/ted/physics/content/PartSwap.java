package com.ted.physics.content;

import com.ted.physics.PlacedBlocks;
import com.ted.physics.StressEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Right-click a basket, pulley or crank with a different tier of the same part: it's swapped in place. Nothing is
 * broken in between, so the carriage, the rope and whatever you built stay exactly as they are. The old part comes
 * back to you.
 */
public final class PartSwap {
    private PartSwap() {}

    private static int kind(Block b) {
        if (b instanceof BasketBlock) return 1;
        if (b instanceof PulleyBlock) return 2;
        if (b instanceof CrankBlock) return 3;
        return 0;
    }

    /** Null when the item in hand isn't another tier of this part (the caller carries on as usual). */
    public static ItemInteractionResult trySwap(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player) {
        if (!(stack.getItem() instanceof BlockItem bi)) return null;
        Block now = state.getBlock(), next = bi.getBlock();
        int k = kind(now);
        if (k == 0 || kind(next) != k || next == now) return null;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        ServerLevel sl = (ServerLevel) level;
        if (StressEngine.inSubLevelPlot(sl, pos)) {
            player.displayClientMessage(Component.translatable("tedphysics.lift.swap_moving"), true);
            return ItemInteractionResult.FAIL;
        }
        BlockState ns = next.defaultBlockState();
        if (state.hasProperty(HorizontalDirectionalBlock.FACING) && ns.hasProperty(HorizontalDirectionalBlock.FACING))
            ns = ns.setValue(HorizontalDirectionalBlock.FACING, state.getValue(HorizontalDirectionalBlock.FACING));
        boolean placed = PlacedBlocks.get(sl).isPlaced(pos.asLong());
        // Flag 2: no neighbour updates, so nothing around it re-checks its support mid-swap.
        sl.setBlock(pos, ns, 2 | 16);
        if (placed) PlacedBlocks.get(sl).add(pos);
        sl.sendBlockUpdated(pos, state, ns, 3);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
            ItemStack old = new ItemStack(now.asItem());
            if (!player.getInventory().add(old)) player.drop(old, false);
        }
        sl.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0f, 0.8f);
        player.displayClientMessage(Component.translatable("tedphysics.lift.swapped", next.getName()), true);
        com.ted.physics.TestTools.log("swap " + pos.toShortString() + " " + now + " -> " + next);
        return ItemInteractionResult.SUCCESS;
    }
}
