package com.ted.physics;

import com.ted.physics.net.StressPayload;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(TedPhysics.MODID)
public class TedPhysics {
    public static final String MODID = "tedphysics";
    public static final Logger LOG = LoggerFactory.getLogger("TedPhysics");

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredItem<LogHookItem> LOG_HOOK =
            ITEMS.register("log_hook", () -> new LogHookItem(new Item.Properties().durability(250)));

    public TedPhysics(IEventBus modBus, ModContainer container) {
        ITEMS.register(modBus);
        com.ted.physics.content.Content.register(modBus);
        if (createLoaded()) com.ted.physics.create.CreateCompat.register(modBus);   // only then is any class that mentions Create loaded
        TABS.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, Config.COMMON_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
        modBus.addListener(TedPhysics::registerPayloads);
        modBus.addListener(TedPhysics::creativeTabs);
        NeoForge.EVENT_BUS.register(new ServerEvents());
        NeoForge.EVENT_BUS.register(new com.ted.physics.Zip.Events());
        ShutdownTidy.install();
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) com.ted.physics.client.ClientSetup.init(container);
    }

    /** Is Create installed? Everything that touches Create lives in com.ted.physics.create and is only reached when this is true. */
    public static boolean createLoaded() {
        var ml = net.neoforged.fml.ModList.get();
        return ml != null && ml.isLoaded("create");
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1").optional();
        r.playToClient(StressPayload.TYPE, StressPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientStress.apply(payload)));
        r.playToClient(com.ted.physics.net.HintPayload.TYPE, com.ted.physics.net.HintPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientHints.show(payload.key())));
        r.playToClient(com.ted.physics.net.NotchPayload.TYPE, com.ted.physics.net.NotchPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientNotches.apply(payload)));
        r.playToClient(com.ted.physics.net.TetherPayload.TYPE, com.ted.physics.net.TetherPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientTethers.apply(payload)));
        r.playToClient(com.ted.physics.net.TetherPendingPayload.TYPE, com.ted.physics.net.TetherPendingPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientTethers.pending(payload)));
        r.playToClient(com.ted.physics.net.HookPayload.TYPE, com.ted.physics.net.HookPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientHooks.apply(payload)));
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        // Everything lives in its own "Ted's Structural Physics" tab (see TAB).
    }

    public static final DeferredRegister<net.minecraft.world.item.CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.item.CreativeModeTab, net.minecraft.world.item.CreativeModeTab> TAB =
            TABS.register("main", () -> net.minecraft.world.item.CreativeModeTab.builder()
                    .title(net.minecraft.network.chat.Component.translatable("itemGroup.tedphysics"))
                    .icon(() -> new net.minecraft.world.item.ItemStack(LOG_HOOK.get()))
                    .displayItems((params, out) -> {
                        out.accept(LOG_HOOK.get());
                        out.accept(com.ted.physics.content.Content.PLANT_FIBER.get());
                        out.accept(com.ted.physics.content.Content.TREATED_ROPE.get());
                        out.accept(com.ted.physics.content.Content.GRAPPLE.get());
                        out.accept(com.ted.physics.content.Content.ZIP_HANDLE.get());
                        out.accept(com.ted.physics.content.Content.ROPE_ITEM.get());
                        for (var i : com.ted.physics.content.Content.LIFT_ITEMS) out.accept(i.get());
                        out.accept(com.ted.physics.content.Content.WOODEN_RAIL_ITEM.get());
                        out.accept(com.ted.physics.content.Content.STONE_RAIL_ITEM.get());
                        out.accept(com.ted.physics.content.Content.WOODEN_CART_ITEM.get());
                        out.accept(com.ted.physics.content.Content.STONE_CART_ITEM.get());
                        if (createLoaded()) com.ted.physics.create.CreateCompat.tab(out);
                    }).build());

}
