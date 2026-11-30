package com.ted.physics.mixin;

import com.ted.physics.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Vanilla iron rails (and powered/detector/activator rails) get the config's iron-rail top speed instead of the fixed
 * 8 blocks a second. The mod's wooden and stone rails override this with their own speeds.
 */
@Mixin(BaseRailBlock.class)
public abstract class BaseRailMixin implements net.neoforged.neoforge.common.extensions.IBaseRailBlockExtension {
    @Override
    public float getRailMaxSpeed(BlockState state, Level level, BlockPos pos, AbstractMinecart cart) {
        try {
            if (!Config.RAILS_ENABLED.get()) return 0.4f;
            return (float) (Config.IRON_RAIL_SPEED.get() / 20.0);
        } catch (Throwable notLoaded) {
            return 0.4f;
        }
    }
}
