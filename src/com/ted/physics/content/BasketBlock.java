package com.ted.physics.content;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Hangs on the rope end. Anything you build onto it rides along. Tier sets how many blocks it can carry. */
public class BasketBlock extends Block {
    public final Tier tier;
    private static final VoxelShape SHAPE = Shapes.join(Block.box(1, 0, 1, 15, 10, 15), Block.box(3, 2, 3, 13, 10, 13), BooleanOp.ONLY_FIRST);
    private static final VoxelShape OUTLINE = Shapes.or(SHAPE, Block.box(7, 10, 7, 9, 16, 9));

    public BasketBlock(Tier tier, Properties p) { super(p); this.tier = tier; }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return OUTLINE; }

    @Override
    protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

    /** What the basket comes with underneath, so there's something to build the carriage floor out from. */
    public BlockState baseBlock() {
        return switch (tier) {
            case WOOD -> net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState();
            case STONE -> net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState();
            case IRON -> net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState();
        };
    }

    @Override
    public void setPlacedBy(net.minecraft.world.level.Level level, BlockPos pos, BlockState state,
                            net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
        BlockPos below = pos.below();
        BlockState there = sl.getBlockState(below);
        if (there.isAir() || (there.canBeReplaced() && there.getFluidState().isEmpty())) {
            sl.setBlock(below, baseBlock(), 3);
            com.ted.physics.PlacedBlocks.get(sl).add(below);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tedphysics.tip.basket", tier.capacity()));
    }

    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState s, net.minecraft.world.level.Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        var swap = PartSwap.trySwap(stack, s, level, pos, player);
        return swap != null ? swap : net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
}
