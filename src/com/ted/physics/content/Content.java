package com.ted.physics.content;

import com.ted.physics.TedPhysics;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** Blocks, items and carts for the rope, lift and rails modules. */
public final class Content {
    private Content() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(TedPhysics.MODID);
    public static final DeferredRegister.Items ITEMS = TedPhysics.ITEMS;
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, TedPhysics.MODID);
    public static final DeferredRegister<com.mojang.serialization.MapCodec<? extends net.neoforged.neoforge.common.conditions.ICondition>> CONDITIONS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, TedPhysics.MODID);

    static {
        CONDITIONS.register("module", () -> ModuleCondition.CODEC);
    }

    // ---- rope ----
    /** Waxed rope for tethers (tethers.treatedRopeHolds). Not placeable: it only ties spans. */
    public static final DeferredItem<Item> TREATED_ROPE = ITEMS.registerSimpleItem("treated_rope");
    public static final DeferredItem<GrappleItem> GRAPPLE = ITEMS.register("grapple_hook", () -> new GrappleItem(new Item.Properties().durability(64).stacksTo(1)));
    public static final DeferredItem<ZipHandleItem> ZIP_HANDLE = ITEMS.register("zip_handle", () -> new ZipHandleItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> PLANT_FIBER = ITEMS.registerSimpleItem("plant_fiber");
    public static final DeferredBlock<RopeBlock> ROPE = BLOCKS.register("rope", () -> new RopeBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.3f).sound(SoundType.WOOL)
                    .noCollission().noOcclusion().pushReaction(PushReaction.DESTROY)));
    public static final DeferredItem<RopeItem> ROPE_ITEM = ITEMS.register("rope", () -> new RopeItem(ROPE.get(), new Item.Properties()));

    // ---- lift ----
    public static final List<DeferredBlock<PulleyBlock>> PULLEYS = new ArrayList<>();
    public static final List<DeferredBlock<CrankBlock>> CRANKS = new ArrayList<>();
    public static final List<DeferredBlock<BasketBlock>> BASKETS = new ArrayList<>();
    public static final List<DeferredItem<BlockItem>> LIFT_ITEMS = new ArrayList<>();

    private static BlockBehaviour.Properties tierProps(Tier t) {
        return switch (t) {
            case WOOD -> BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f).sound(SoundType.WOOD).noOcclusion().forceSolidOn();
            case STONE -> BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(2.5f).sound(SoundType.STONE).noOcclusion().forceSolidOn();
            case IRON -> BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4.0f).sound(SoundType.METAL).noOcclusion().forceSolidOn();
        };
    }

    static {
        for (Tier t : Tier.values()) {
            var p = BLOCKS.register(t.prefix + "_pulley", () -> new PulleyBlock(t, tierProps(t)));
            var c = BLOCKS.register(t.prefix + "_crank", () -> new CrankBlock(t, tierProps(t)));
            var b = BLOCKS.register(t.prefix + "_basket", () -> new BasketBlock(t, tierProps(t)));
            PULLEYS.add(p); CRANKS.add(c); BASKETS.add(b);
            LIFT_ITEMS.add(ITEMS.registerSimpleBlockItem(p));
            LIFT_ITEMS.add(ITEMS.registerSimpleBlockItem(c));
            LIFT_ITEMS.add(ITEMS.register(t.prefix + "_basket", () -> new BasketItem(b.get(), new Item.Properties())));
        }
    }

    // ---- rails ----
    public static final DeferredBlock<TedRailBlock> WOODEN_RAIL = BLOCKS.register("wooden_rail", () -> new TedRailBlock(true,
            BlockBehaviour.Properties.of().noCollission().strength(0.6f).sound(SoundType.WOOD).pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<TedRailBlock> STONE_RAIL = BLOCKS.register("stone_rail", () -> new TedRailBlock(false,
            BlockBehaviour.Properties.of().noCollission().strength(0.9f).sound(SoundType.STONE).pushReaction(PushReaction.DESTROY)));
    public static final DeferredItem<BlockItem> WOODEN_RAIL_ITEM = ITEMS.registerSimpleBlockItem(WOODEN_RAIL);
    public static final DeferredItem<BlockItem> STONE_RAIL_ITEM = ITEMS.registerSimpleBlockItem(STONE_RAIL);

    public static final DeferredHolder<EntityType<?>, EntityType<TedMinecart>> WOODEN_CART = ENTITIES.register("wooden_minecart",
            () -> EntityType.Builder.<TedMinecart>of((type, level) -> new TedMinecart(type, level, true), MobCategory.MISC)
                    .sized(0.98f, 0.7f).passengerAttachments(0.1875f).clientTrackingRange(8).build("wooden_minecart"));
    public static final DeferredHolder<EntityType<?>, EntityType<TedMinecart>> STONE_CART = ENTITIES.register("stone_minecart",
            () -> EntityType.Builder.<TedMinecart>of((type, level) -> new TedMinecart(type, level, false), MobCategory.MISC)
                    .sized(0.98f, 0.7f).passengerAttachments(0.1875f).clientTrackingRange(8).build("stone_minecart"));
    public static final DeferredItem<TedMinecartItem> WOODEN_CART_ITEM = ITEMS.register("wooden_minecart",
            () -> new TedMinecartItem(true, new Item.Properties().stacksTo(1)));
    public static final DeferredItem<TedMinecartItem> STONE_CART_ITEM = ITEMS.register("stone_minecart",
            () -> new TedMinecartItem(false, new Item.Properties().stacksTo(1)));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ENTITIES.register(modBus);
        CONDITIONS.register(modBus);
    }

    public static boolean isRope(BlockState s) { return s.getBlock() instanceof RopeBlock; }
    public static boolean isPulley(BlockState s) { return s.getBlock() instanceof PulleyBlock; }
    public static boolean isBasket(BlockState s) { return s.getBlock() instanceof BasketBlock; }
    public static boolean isCrank(BlockState s) { return s.getBlock() instanceof CrankBlock; }
    public static boolean isLiftPart(Block b) { return b instanceof PulleyBlock || b instanceof RopeBlock; }
}
