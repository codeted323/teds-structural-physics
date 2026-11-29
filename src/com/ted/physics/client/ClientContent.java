package com.ted.physics.client;

import com.ted.physics.TedPhysics;
import com.ted.physics.content.Content;
import com.ted.physics.content.TedMinecart;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MinecartRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Cart renderers (vanilla minecart model with wood or stone textures). */
@EventBusSubscriber(modid = TedPhysics.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ClientContent {
    private ClientContent() {}

    static final class CartRenderer extends MinecartRenderer<TedMinecart> {
        private final ResourceLocation tex;
        CartRenderer(EntityRendererProvider.Context ctx, String name) {
            super(ctx, ModelLayers.MINECART);
            tex = ResourceLocation.fromNamespaceAndPath(TedPhysics.MODID, "textures/entity/" + name + ".png");
        }
        @Override
        public ResourceLocation getTextureLocation(TedMinecart cart) { return tex; }
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Content.WOODEN_CART.get(), ctx -> new CartRenderer(ctx, "wooden_minecart"));
        e.registerEntityRenderer(Content.STONE_CART.get(), ctx -> new CartRenderer(ctx, "stone_minecart"));
    }
}
