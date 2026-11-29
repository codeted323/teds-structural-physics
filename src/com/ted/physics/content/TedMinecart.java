package com.ted.physics.content;

import com.ted.physics.Config;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** A rideable cart made of wood or stone, with a lower top speed than the iron minecart. */
public class TedMinecart extends Minecart {
    public final boolean wood;

    public TedMinecart(EntityType<?> type, Level level, boolean wood) {
        super(type, level);
        this.wood = wood;
    }

    /** Top speed in blocks per second. */
    public double topSpeed() {
        if (!Config.RAILS_ENABLED.get()) return 8.0;
        return wood ? Config.WOODEN_CART_SPEED.get() : Config.STONE_CART_SPEED.get();
    }

    @Override
    public float getMaxCartSpeedOnRail() { return (float) (topSpeed() / 20.0); }

    // (the stored cap is set while the cart is still being constructed, before it knows what it's made of)
    @Override
    public float getCurrentCartSpeedCapOnRail() { return getMaxCartSpeedOnRail(); }

    @Override
    protected Item getDropItem() { return wood ? Content.WOODEN_CART_ITEM.get() : Content.STONE_CART_ITEM.get(); }

    @Override
    public ItemStack getPickResult() { return new ItemStack(getDropItem()); }
}
