package xyz.volcanobay.empiric;

import xyz.volcanobay.empiric.client.ActionClient;
import xyz.volcanobay.empiric.client.ClientLights;
import xyz.volcanobay.empiric.client.ControlClient;
import xyz.volcanobay.empiric.client.EntityThingClient;
import xyz.volcanobay.empiric.client.content.DataAssets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import xyz.volcanobay.empiric.api.behavior.ClientTickBehavior;
import xyz.volcanobay.empiric.api.behavior.EmpiricBehaviors;
import xyz.volcanobay.empiric.api.behavior.RenderBehavior;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.part.Placement;
import xyz.volcanobay.empiric.api.part.client.PlacementPreview;
import xyz.volcanobay.empiric.api.part.client.ThingGhost;
import xyz.volcanobay.empiric.client.content.JoinTestClient;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.client.ClientRegistrations;
import xyz.volcanobay.empiric.client.WindDrag;
import xyz.volcanobay.empiric.client.emissive.ChunkGlow;
import xyz.volcanobay.empiric.client.flow.FlowTracers;
import xyz.volcanobay.empiric.client.model.ModelRenderer;
import xyz.volcanobay.empiric.client.overlay.OverlayRenderer;
import xyz.volcanobay.empiric.client.ui.PresenceCursors;
import xyz.volcanobay.empiric.client.ui.hud.HudRenderer;
import xyz.volcanobay.empiric.client.ui.UiKeyboard;
import xyz.volcanobay.empiric.client.ui.surface.SurfaceRenderer;
import xyz.volcanobay.empiric.client.ui.tooltip.TooltipSystem;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.system.SystemPhase;
import xyz.volcanobay.empiric.client.studio.StudioClient;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.system.HeldThings;
import xyz.volcanobay.empiric.system.ModuleSyncSystem;

public class EmpiricClient {

    public static void init() {
        Platform.initClient();
        StudioClient.init();
        Placement.clientPlaced = PlacementPreview::placed;
        GraphBehaviors.setLatency(EmpiricClient::latency);
        GraphBehaviors.setLocalActor(() -> Minecraft.getInstance().player);
        DataHosts.onChange(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.hasSingleplayerServer()) {
                minecraft.execute(minecraft::reloadResourcePacks);
            }
        });
    }

    private static int latency() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.getConnection() == null) {
            return 0;
        }
        PlayerInfo info = minecraft.getConnection().getPlayerInfo(minecraft.player.getUUID());
        return info == null ? 0 : info.getLatency();
    }

    /**
     * Registers the classes named by the client only registration annotations. The platform calls it once the common
     * registration has run.
     */
    public static void bindRegistrations() {
        ClientRegistrations.bind();
        DataAssets.registerRenderers();
    }

    /**
     * Called by the platform at each stage of level rendering.
     */
    public static void renderStage(RenderBehavior.Context context) {
        ModelRenderer.renderStage(context.stage(), context.frustumMatrix(), context.projectionMatrix());
        OverlayRenderer.render(context.stage(), context.frustumMatrix(), context.projectionMatrix(), context.camera());
        SurfaceRenderer.render(context.stage(), context.frustumMatrix(), context.projectionMatrix(), context.camera());
        if (context.stage() == RenderBehavior.Stage.AFTER_ENTITIES) {
            ChunkGlow.render(context.camera().getPosition(), context.frustumMatrix(), context.projectionMatrix());
            PlacementPreview.render(context.camera().getPosition());
            ThingGhost.renderShown(context.camera().getPosition());
        }
        if (context.stage() == RenderBehavior.Stage.AFTER_LEVEL) {
            TooltipSystem.captureView(context.frustumMatrix(), context.projectionMatrix(), context.camera().getPosition());
        }
        boolean frameStart = context.stage() == RenderBehavior.Stage.AFTER_SKY;
        if (frameStart) {
            ClientLights.beginFrame();
        }
        ModuleSystem modules = EmpiricCore.modules();
        if (modules.count(Side.CLIENT, EmpiricBehaviors.RENDER) > 0) {
            modules.forEach(Side.CLIENT, EmpiricBehaviors.RENDER, (RenderBehavior behavior) -> behavior.render(context));
        }
        if (frameStart) {
            ClientLights.endFrame();
        }
    }

    public static void clientTick() {
        JoinTestClient.tick();
        if (Minecraft.getInstance().level == null) {
            return;
        }
        ModuleSystem modules = EmpiricCore.modules();
        modules.tick(Side.CLIENT);
        modules.processPending(Side.CLIENT);
        HeldThings.tick(Side.CLIENT, Minecraft.getInstance().level.players());
        EntityThingClient.tick();
        ControlClient.tick();
        ActionClient.tick();
        OverlayRenderer.clientTick();
        SurfaceRenderer.clientTick();
        TooltipSystem.clientTick();
        WindDrag.clientTick();
        FlowTracers.clientTick();
        UiKeyboard.tick();
        PresenceCursors.tick();
        HudRenderer.tick();
        EmpiricCore.engine().systems().run(Side.CLIENT, SystemPhase.DEFAULT, 1.0 / 20);
        modules.forEach(Side.CLIENT, EmpiricBehaviors.CLIENT_TICK, ClientTickBehavior::clientTick);
        EmpiricCore.engine().systems().run(Side.CLIENT, SystemPhase.LATE, 1.0 / 20);
        ModuleSyncSystem.flushClient();
    }
}
