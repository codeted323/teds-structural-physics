package com.ted.physics.content;

import com.ted.physics.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Cheap rail with a lower top speed. Wood is slowest, stone in between, vanilla iron fastest. */
public class TedRailBlock extends RailBlock {
    public final boolean wood;

    public TedRailBlock(boolean wood, Properties p) { super(p); this.wood = wood; }

    /** Top speed in blocks per second. */
    public double topSpeed() {
        if (!Config.RAILS_ENABLED.get()) return 8.0;
        return wood ? Config.WOODEN_RAIL_SPEED.get() : Config.STONE_RAIL_SPEED.get();
    }

    @Override
    public float getRailMaxSpeed(BlockState state, Level level, BlockPos pos, AbstractMinecart cart) {
        return (float) Math.min(0.4, topSpeed() / 20.0);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tedphysics.tip.rail", String.format("%.0f", topSpeed())));
    }
}
