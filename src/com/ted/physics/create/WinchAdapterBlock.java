package com.ted.physics.create;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * The winch adapter: a small gearbox with a Create shaft port at each end of its axis. Put it against a tedphysics crank
 * wheel (the one beside a pulley); a spinning shaft turns the crank. It adds no stress of its own beyond what Create
 * assigns the block.
 */
public class WinchAdapterBlock extends RotatedPillarKineticBlock implements IBE<WinchAdapterBlockEntity> {
    public WinchAdapterBlock(Properties p) { super(p); }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) { return state.getValue(AXIS); }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) { return face.getAxis() == state.getValue(AXIS); }

    @Override
    public Class<WinchAdapterBlockEntity> getBlockEntityClass() { return WinchAdapterBlockEntity.class; }

    @Override
    public BlockEntityType<? extends WinchAdapterBlockEntity> getBlockEntityType() { return CreateCompat.ADAPTER_BE.get(); }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tedphysics.tip.winch"));
        tip.add(Component.translatable("tedphysics.tip.winch2"));
    }
}
