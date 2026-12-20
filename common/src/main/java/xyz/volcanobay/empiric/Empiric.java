package xyz.volcanobay.empiric;

import com.mojang.logging.LogUtils;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import xyz.volcanobay.empiric.content.ContentSyncServer;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.content.DataTabs;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.graph.BehaviorSystem;
import xyz.volcanobay.empiric.api.content.CreativeTabs;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.content.replay.JoinTestServer;
import xyz.volcanobay.empiric.api.behavior.EmpiricBehaviors;
import xyz.volcanobay.empiric.api.behavior.ServerTickBehavior;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.plugin.EmpiricPlugin;
import xyz.volcanobay.empiric.core.registry.ScanResult;
import xyz.volcanobay.empiric.core.system.SystemPhase;
import xyz.volcanobay.empiric.debug.EmpiricDebug;
import xyz.volcanobay.empiric.gametest.EmpiricTestBlocks;
import xyz.volcanobay.empiric.gametest.EmpiricTestModules;
import xyz.volcanobay.empiric.networking.EmpiricMessages;
import xyz.volcanobay.empiric.platform.EmpiricPlatform;
import xyz.volcanobay.empiric.platform.ModCompat;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.registry.EmpiricRegistration;
import xyz.volcanobay.empiric.registry.ScanFilter;
import xyz.volcanobay.empiric.system.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;

public class Empiric {

    public static final String MODID = "empiric";
    public static final Logger LOGGER = LogUtils.getLogger();
    private static final String GAMETEST_PACKAGE = "xyz.volcanobay.empiric.gametest.";

    public static void init(List<? extends EmpiricPlugin> discovered, ScanResult scan, ToIntFunction<String> rank, Function<ResourceKey<Registry<Object>>, Registry<Object>> registryFactory) {
        List<EmpiricPlugin> plugins = new ArrayList<>(discovered);
        if (EmpiricTestModules.enabled()) {
            plugins.add(new EmpiricTestModules());
            EmpiricTestBlocks.bootstrap();
            EmpiricTestBlocks.parts();
        }
        LOGGER.info("Empiric is initializing with {} plugins.", plugins.size());

        GraphBehaviors.registerKinds();
        BlockModuleSystem.bootstrap();
        OctModuleSystem.bootstrap();
        EmpiricRegistration.setup(EmpiricCore.engine(), filtered(scan), rank, registryFactory);
        EmpiricCore.engine().devMode(Platform.isDevelopment() || EmpiricTestModules.enabled());
        McSystems.configure(EmpiricCore.engine().systems());
        EmpiricCore.bootstrap(new EmpiricPlatform(), plugins);
        Prototypes.bootstrap();
        GraphBehaviors.bootstrap();
        BlockTypes.bootstrap();
        ModelStates.bootstrap();
        DataHosts.register();
        DataTabs.register();
        CreativeTabs.bootstrap();
        EmpiricDebug.bootstrap();
        EmpiricRegistration.runVanilla();
        EmpiricMessages.register(Platform.packets("1"));
        ModuleSyncSystem.register();
        UiSystem.register();
        if (ModCompat.SABLE) {
            SubLevelModuleSystem.bootstrap();
        }
        LOGGER.info("Empiric registered {} module types.", EmpiricCore.modules().types().size());
    }

    private static ScanResult filtered(ScanResult scan) {
        if (EmpiricTestModules.enabled()) {
            return scan;
        }
        return ScanFilter.keepClasses(scan, name -> !name.startsWith(GAMETEST_PACKAGE));
    }

    public static void serverTick(MinecraftServer server) {
        EmpiricCore.modules().tick(Side.SERVER);
        EmpiricCore.modules().processPending(Side.SERVER);
        EmpiricCore.engine().systems().run(Side.SERVER, SystemPhase.DEFAULT, 1.0 / 20);
        BehaviorSystem.runWaves();
        JetSystem.beginTick(server);
        EmpiricCore.modules().forEach(Side.SERVER, EmpiricBehaviors.SERVER_TICK, ServerTickBehavior::serverTick);
        for (ServerLevel level : server.getAllLevels()) {
            TemperatureSystem.tick(level);
            OutdoorWakeSystem.tick(level);
            RoomFlowSystem.prepare(level);
        }
        EmpiricCore.engine().systems().run(Side.SERVER, SystemPhase.LATE, 1.0 / 20);
        VolumeSimulationSystem.endTick();
        RoomFlowSystem.endTick();
        EntityDragSystem.tick(server);
        JetSystem.endTick(server);
        SeepageSystem.tick(server);
        NetworkSystem.flush(server);
        NetworkSystem.processDropped();
        NetworkOverlaySystem.tick(server);
        FlowOverlaySystem.tick(server);
        FlowTracerSystem.tick(server);
        UiSystem.tick(server);
        InspectorSystem.tick(server);
        TrackingSystem.tick();
        HeldThings.tick(Side.SERVER, server.getPlayerList().getPlayers());
        ModuleSyncSystem.flush();
        ThingSystem.syncFresh();
        ContentSyncServer.tick(server);
        JoinTestServer.tick(server);
    }

    public static ResourceLocation id(String loc) {
        return ResourceLocation.fromNamespaceAndPath(MODID, loc);
    }
}
