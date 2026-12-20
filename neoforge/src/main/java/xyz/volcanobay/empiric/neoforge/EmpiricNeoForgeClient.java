package xyz.volcanobay.empiric.neoforge;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import foundry.veil.api.quasar.data.ParticleModuleTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;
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
import xyz.volcanobay.empiric.neoforge.client.FullOctUnbakedModel;
import xyz.volcanobay.empiric.registry.EmpiricMenus;
import xyz.volcanobay.empiric.registry.EmpiricRegistration;

@Mod(value = Empiric.MODID, dist = Dist.CLIENT)
public class EmpiricNeoForgeClient {

    public EmpiricNeoForgeClient(IEventBus modEventBus) {
        EmpiricClient.init();
        modEventBus.addListener((RegisterEvent event) -> event.register(ParticleModuleTypeRegistry.REGISTRY_KEY, helper -> helper.register(GasFlowModuleData.ID, GasFlowModuleData.TYPE)));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> EmpiricClient.clientTick());
        modEventBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(EmpiricClient::bindRegistrations));
        modEventBus.addListener(this::registerGeometryLoaders);
        modEventBus.addListener(this::registerRenderers);
        modEventBus.addListener((RegisterGuiLayersEvent event) -> event.registerAbove(VanillaGuiLayers.HOTBAR, Empiric.id("hud"), (graphics, delta) -> HudRenderer.render(graphics, delta.getGameTimeDeltaPartialTick(false))));
        modEventBus.addListener((RegisterMenuScreensEvent event) -> event.register(EmpiricMenus.UI.get(), UiMenuScreen::new));
        StateItemModels.lookup(id -> Minecraft.getInstance().getModelManager().getModel(ModelResourceLocation.standalone(id)));
        modEventBus.addListener((ModelEvent.RegisterAdditional event) -> {
            for (ResourceLocation id : EmpiricModels.jsonIds()) {
                event.register(ModelResourceLocation.standalone(id));
            }
            for (ResourceLocation id : ModelStates.itemModelIds()) {
                event.register(ModelResourceLocation.standalone(id));
            }
        });
        modEventBus.addListener((RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener((ResourceManagerReloadListener) manager -> {
                    ModelRenderer.invalidate();
                    PartItemRendering.invalidate();
                    ClientSoundSystem.reloadResources(manager);
                }));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        for (EmpiricRegistration.PendingRenderer renderer : EmpiricRegistration.renderers()) {
            if (renderer.entity()) {
                event.registerEntityRenderer((EntityType) renderer.type().get(), ClientRendererProviders.entity(renderer.rendererClass()));
            } else {
                event.registerBlockEntityRenderer((BlockEntityType) renderer.type().get(), ClientRendererProviders.blockEntity(renderer.rendererClass()));
            }
        }
    }

    private void registerGeometryLoaders(ModelEvent.RegisterGeometryLoaders event) {
        event.register(Empiric.id("full_oct_block"), new IGeometryLoader<FullOctUnbakedModel>() {
            @Override
            public FullOctUnbakedModel read(JsonObject json, JsonDeserializationContext context) throws JsonParseException {
                return new FullOctUnbakedModel();
            }
        });
    }
}
