package com.ted.physics.content;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** Hangs under a beam; its rope goes straight down to a basket. Tier sets how deep it reaches. */
public class PulleyBlock extends Block {
    public final Tier tier;

    public PulleyBlock(Tier tier, Properties p) { super(p); this.tier = tier; }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tedphysics.tip.pulley", tier.depth()));
    }

    @SuppressWarnings("unused")
    private static final BlockPos UNUSED = BlockPos.ZERO;
}
