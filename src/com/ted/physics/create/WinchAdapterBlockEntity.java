package com.ted.physics.create;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.ted.physics.LiftService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Hands the shaft's speed to the lift code every tick; all the lift logic stays in {@link LiftService}. */
public class WinchAdapterBlockEntity extends KineticBlockEntity {
    public WinchAdapterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    @Override
    public void tick() {
        super.tick();
        if (level instanceof ServerLevel sl) LiftService.driveFromAdapter(sl, getBlockPos(), getSpeed());
    }
}
