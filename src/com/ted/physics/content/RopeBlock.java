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
public class RopeBlock extends Block {
    public static final BooleanProperty SPOOLED = BooleanProperty.create("spooled");
    private static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 16, 10);

    public RopeBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(SPOOLED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(SPOOLED); }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

    public static boolean canHangFrom(LevelReader level, BlockPos above) {
        BlockState s = level.getBlockState(above);
        if (s.getBlock() instanceof RopeBlock || s.getBlock() instanceof PulleyBlock) return true;
        return Block.canSupportCenter(level, above, Direction.DOWN);
    }

    /** Tied to the side of a solid block (e.g. over a cliff edge). */
    public static boolean tiedToSide(LevelReader level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = pos.relative(d);
            if (level.getBlockState(n).isFaceSturdy(level, n, d.getOpposite())) return true;
        }
        return false;
    }

    @Override
    protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
        return canHangFrom(level, pos.above()) || tiedToSide(level, pos);
    }

    @Override
    protected BlockState updateShape(BlockState s, Direction dir, BlockState n, LevelAccessor level, BlockPos pos, BlockPos npos) {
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
