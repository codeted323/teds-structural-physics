package com.ted.physics.content;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.gameevent.GameEvent;

import java.util.List;

/** Puts a wooden or stone cart on any rail. */
public class TedMinecartItem extends Item {
    public final boolean wood;

    public TedMinecartItem(boolean wood, Properties p) { super(p); this.wood = wood; }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        BlockState s = ctx.getLevel().getBlockState(pos);
        if (!s.is(BlockTags.RAILS)) return InteractionResult.FAIL;
        if (ctx.getLevel() instanceof ServerLevel level) {
            double up = 0;
            if (s.getBlock() instanceof BaseRailBlock rail) {
                RailShape shape = rail.getRailDirection(s, level, pos, null);
                if (shape.isAscending()) up = 0.5;
            }
            TedMinecart cart = new TedMinecart(wood ? Content.WOODEN_CART.get() : Content.STONE_CART.get(), level, wood);
            cart.setPos(pos.getX() + 0.5, pos.getY() + 0.0625 + up, pos.getZ() + 0.5);
            level.addFreshEntity(cart);
            level.gameEvent(GameEvent.ENTITY_PLACE, pos, GameEvent.Context.of(ctx.getPlayer(), s));
            ItemStack stack = ctx.getItemInHand();
            if (ctx.getPlayer() == null || !ctx.getPlayer().getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        double v;
        try {
            v = !com.ted.physics.Config.RAILS_ENABLED.get() ? 8.0
                    : wood ? com.ted.physics.Config.WOODEN_CART_SPEED.get() : com.ted.physics.Config.STONE_CART_SPEED.get();
        } catch (Throwable t) { v = 0; }
        tip.add(Component.translatable("tedphysics.tip.cart", String.format("%.0f", v)));
    }
}
