package com.ted.physics.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A hanging rope. Climb it like a vine. It hangs from the block above (a solid underside, another rope, or a pulley)
 * and drops if that goes. SPOOLED rope was paid out by a pulley: it winds back in and drops nothing when broken.
 */
public class RopeBlock extends Block implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final BooleanProperty SPOOLED = BooleanProperty.create("spooled");
    /** Tied to the side of a block (the knot shows), rather than hanging from above. */
    public static final BooleanProperty TIED = BooleanProperty.create("tied");
    public static final BooleanProperty WATERLOGGED = net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 16, 10);

    public RopeBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(SPOOLED, false).setValue(TIED, false).setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(SPOOLED, TIED, FACING, WATERLOGGED); }

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState s) {
        return s.getValue(WATERLOGGED) ? net.minecraft.world.level.material.Fluids.WATER.getSource(false) : super.getFluidState(s);
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

    public static boolean canHangFrom(LevelReader level, BlockPos above) {
        BlockState s = level.getBlockState(above);
        if (s.getBlock() instanceof RopeBlock || s.getBlock() instanceof PulleyBlock) return true;
        return Block.canSupportCenter(level, above, Direction.DOWN);
    }

    private static boolean sturdySide(LevelReader level, BlockPos pos, Direction d) {
        BlockPos n = pos.relative(d);
        return level.getBlockState(n).isFaceSturdy(level, n, d.getOpposite());
    }

    /** The rope state for this cell: hanging from above, or tied to a side (preferring the given side). Null if neither. */
    public BlockState stateFor(LevelReader level, BlockPos pos, Direction prefer) {
        if (canHangFrom(level, pos.above())) return defaultBlockState();
        if (prefer != null && prefer.getAxis().isHorizontal() && sturdySide(level, pos, prefer))
            return defaultBlockState().setValue(TIED, true).setValue(FACING, prefer);
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (sturdySide(level, pos, d)) return defaultBlockState().setValue(TIED, true).setValue(FACING, d);
        return null;
    }

    @Override
    protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
        if (canHangFrom(level, pos.above())) return true;
        return s.getValue(TIED) && sturdySide(level, pos, s.getValue(FACING));
    }

    @Override
    protected BlockState updateShape(BlockState s, Direction dir, BlockState n, LevelAccessor level, BlockPos pos, BlockPos npos) {
        if (s.getValue(WATERLOGGED))
            level.scheduleTick(pos, net.minecraft.world.level.material.Fluids.WATER, net.minecraft.world.level.material.Fluids.WATER.getTickDelay(level));
        if (dir != Direction.DOWN && !canSurvive(s, level, pos)) level.scheduleTick(pos, this, 1);
        return s;
    }

    @Override
    protected void neighborChanged(BlockState s, net.minecraft.world.level.Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (!canSurvive(s, level, pos)) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
        if (!canSurvive(s, level, pos)) level.destroyBlock(pos, !s.getValue(SPOOLED));
    }
}
