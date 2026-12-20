package xyz.volcanobay.empiric.fabric.client;

import foundry.veil.api.quasar.data.ParticleModuleTypeRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.EmpiricClient;
import xyz.volcanobay.empiric.api.model.EmpiricModels;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.part.client.PartItemRendering;
import xyz.volcanobay.empiric.client.ClientRendererProviders;
import xyz.volcanobay.empiric.client.StateItemModels;
import xyz.volcanobay.empiric.client.flow.GasFlowModuleData;
import xyz.volcanobay.empiric.client.model.ModelRenderer;
import xyz.volcanobay.empiric.client.sound.ClientSoundSystem;
import xyz.volcanobay.empiric.client.ui.UiMenuScreen;
import xyz.volcanobay.empiric.client.ui.hud.HudRenderer;
import xyz.volcanobay.empiric.fabric.client.oct.FullOctUnbakedModel;
import xyz.volcanobay.empiric.fabric.content.FabricContentClient;
import xyz.volcanobay.empiric.oct.FullOctBlockEntity;
import xyz.volcanobay.empiric.registry.EmpiricMenus;
import xyz.volcanobay.empiric.registry.EmpiricRegistration;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

public class EmpiricFabricClient implements ClientModInitializer {

    private static final ResourceLocation FULL_OCT_MODEL = Empiric.id("block/full_oct_block");

    @Override
    public void onInitializeClient() {
        FabricContentClient.register();
        EmpiricClient.init();
        Registry.register(ParticleModuleTypeRegistry.REGISTRY, GasFlowModuleData.ID, GasFlowModuleData.TYPE);
        EmpiricClient.bindRegistrations();
        for (EmpiricRegistration.PendingRenderer renderer : EmpiricRegistration.renderers()) {
            registerRenderer(renderer);
        }
        MenuScreens.register(EmpiricMenus.UI.get(), UiMenuScreen::new);

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> EmpiricRegistration.requireResolved());
        ClientTickEvents.END_CLIENT_TICK.register(client -> EmpiricClient.clientTick());
        HudRenderCallback.EVENT.register((graphics, delta) -> HudRenderer.render(graphics, delta.getGameTimeDeltaPartialTick(false)));
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, level) -> {
            if (blockEntity instanceof FullOctBlockEntity octBlockEntity) {
                octBlockEntity.onLoad();
            }
        });
        StateItemModels.lookup(id -> Minecraft.getInstance().getModelManager().getModel(id));
        ModelLoadingPlugin.register(context -> {
            context.addModels(EmpiricModels.jsonIds());
            context.addModels(ModelStates.itemModelIds());
            context.modifyModelOnLoad().register((model, modelContext) -> {
                if (FULL_OCT_MODEL.equals(modelContext.resourceId())) {
                    return new FullOctUnbakedModel();
                }
                return model;
            });
        });
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return Empiric.id("models");
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                ModelRenderer.invalidate();
                PartItemRendering.invalidate();
                ClientSoundSystem.reloadResources(manager);
            }
        });
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> WorldModuleSystem.chunkLoaded(chunk));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> WorldModuleSystem.chunkUnloaded(chunk));
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> WorldModuleSystem.entityLoaded(entity));
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> WorldModuleSystem.entityUnloaded(entity));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerRenderer(EmpiricRegistration.PendingRenderer renderer) {
        if (renderer.entity()) {
            EntityRendererRegistry.register((EntityType) renderer.type().get(), ClientRendererProviders.entity(renderer.rendererClass()));
        } else {
            BlockEntityRenderers.register((BlockEntityType) renderer.type().get(), ClientRendererProviders.blockEntity(renderer.rendererClass()));
        }
    }
}
