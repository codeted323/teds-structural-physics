package com.ted.physics.content;

import com.ted.physics.Zip;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Zip handle: right-click beside a rope line that slopes downhill and ride it to the low end. Sneak to let go. */
public class ZipHandleItem extends Item {
    public ZipHandleItem(Properties p) { super(p); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack self = p.getItemInHand(hand);
        if (!(p instanceof ServerPlayer sp)) return InteractionResultHolder.success(self);
        if (!Zip.start(sp)) {
            sp.displayClientMessage(Component.translatable("tedphysics.zip.noline"), true);
            return InteractionResultHolder.fail(self);
        }
        return InteractionResultHolder.consume(self);
    }
}
