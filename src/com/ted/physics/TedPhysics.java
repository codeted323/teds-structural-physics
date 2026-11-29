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
        container.registerConfig(ModConfig.Type.COMMON, Config.COMMON_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
        modBus.addListener(TedPhysics::registerPayloads);
        modBus.addListener(TedPhysics::creativeTabs);
        NeoForge.EVENT_BUS.register(new ServerEvents());
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) com.ted.physics.client.ClientSetup.init(container);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1").optional();
        r.playToClient(StressPayload.TYPE, StressPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientStress.apply(payload)));
        r.playToClient(com.ted.physics.net.HintPayload.TYPE, com.ted.physics.net.HintPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientHints.show(payload.key())));
        r.playToClient(com.ted.physics.net.NotchPayload.TYPE, com.ted.physics.net.NotchPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientNotches.apply(payload)));
        r.playToClient(com.ted.physics.net.HookPayload.TYPE, com.ted.physics.net.HookPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> com.ted.physics.client.ClientHooks.apply(payload)));
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().location().equals(net.minecraft.resources.ResourceLocation.withDefaultNamespace("tools_and_utilities"))) {
            event.accept(LOG_HOOK.get());
            var C = com.ted.physics.content.Content.class;
            event.accept(com.ted.physics.content.Content.ROPE_ITEM.get());
            for (var i : com.ted.physics.content.Content.LIFT_ITEMS) event.accept(i.get());
            event.accept(com.ted.physics.content.Content.WOODEN_RAIL_ITEM.get());
            event.accept(com.ted.physics.content.Content.STONE_RAIL_ITEM.get());
            event.accept(com.ted.physics.content.Content.WOODEN_CART_ITEM.get());
            event.accept(com.ted.physics.content.Content.STONE_CART_ITEM.get());
        }
        if (event.getTabKey().location().equals(net.minecraft.resources.ResourceLocation.withDefaultNamespace("ingredients"))) {
            event.accept(com.ted.physics.content.Content.PLANT_FIBER.get());
        }
    }
}
