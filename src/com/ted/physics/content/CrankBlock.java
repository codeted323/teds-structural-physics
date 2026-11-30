package com.ted.physics.content;

import com.mojang.serialization.MapCodec;
import com.ted.physics.LiftService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Crank wheel. Put it next to a pulley. Right-click: raise. Sneak + right-click: lower. Again: stop. Tier sets speed. */
public class CrankBlock extends HorizontalDirectionalBlock {
    public final Tier tier;
    public static final MapCodec<CrankBlock> CODEC = simpleCodec(p -> new CrankBlock(Tier.WOOD, p));
    // A thin wheel flat against the basket (the block behind it), so you can still stand in front of it.
    private static final VoxelShape N = Block.box(1, 1, 11, 15, 15, 16), S = Block.box(1, 1, 0, 15, 15, 5),
            E = Block.box(0, 1, 1, 5, 15, 15), W = Block.box(11, 1, 1, 16, 15, 15);

    public CrankBlock(Tier tier, Properties p) {
        super(p);
        this.tier = tier;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (s.getValue(FACING)) { case SOUTH -> S; case EAST -> E; case WEST -> W; default -> N; };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        // Top half of the wheel: up. Bottom half: down. (Sneaking also means down.) Clicking while it moves stops it.
        boolean down = player.isShiftKeyDown() || hit.getLocation().y - pos.getY() < 0.5;
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) LiftService.crank(sl, pos, sp, down);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // Holding something (even another crank) and right-clicking the wheel still turns it rather than placing the item.
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player player,
                                                                  net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        var swap = PartSwap.trySwap(stack, s, level, pos, player);
        if (swap != null) return swap;
        if (player.isShiftKeyDown()) return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        useWithoutItem(s, level, pos, player, hit);
        return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tedphysics.tip.crank", String.format("%.1f", tier.speed())));
        tip.add(Component.translatable("tedphysics.tip.crank2"));
    }
}
