package com.ted.physics.create;

import com.ted.physics.TedPhysics;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Everything that needs Create to be installed. Nothing outside this package names a Create class, and this package's
 * classes are only loaded after {@link TedPhysics#createLoaded()}, so the mod runs the same without Create.
 */
public final class CreateCompat {
    private CreateCompat() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(TedPhysics.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(TedPhysics.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, TedPhysics.MODID);

    public static final DeferredBlock<WinchAdapterBlock> ADAPTER = BLOCKS.register("winch_adapter",
            () -> new WinchAdapterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> ADAPTER_ITEM = ITEMS.registerSimpleBlockItem("winch_adapter", ADAPTER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WinchAdapterBlockEntity>> ADAPTER_BE = BLOCK_ENTITIES.register("winch_adapter",
            () -> BlockEntityType.Builder.of((pos, state) -> new WinchAdapterBlockEntity(type(), pos, state), ADAPTER.get()).build(null));

    private static BlockEntityType<WinchAdapterBlockEntity> type() { return ADAPTER_BE.get(); }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        TedPhysics.LOG.info("Create found: the winch adapter is available");
    }

    public static void tab(CreativeModeTab.Output out) { out.accept(ADAPTER_ITEM.get()); }
}
