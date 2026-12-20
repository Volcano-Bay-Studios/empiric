package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.EmpiricApi;
import xyz.volcanobay.empiric.api.attachment.*;
import xyz.volcanobay.empiric.api.behavior.BlockChangeBehavior;
import xyz.volcanobay.empiric.api.behavior.ItemRenderBehavior;
import xyz.volcanobay.empiric.api.behavior.ServerTickBehavior;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.module.*;
import xyz.volcanobay.empiric.api.network.NetworkModule;
import xyz.volcanobay.empiric.api.network.NetworkType;
import xyz.volcanobay.empiric.api.oct.OctModule;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.api.thing.BlockThingRoot;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SpecRegistry;
import xyz.volcanobay.empiric.core.data.Track;
import xyz.volcanobay.empiric.core.entry.DataEntrySystem;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.module.Subscribe;
import xyz.volcanobay.empiric.core.plugin.EmpiricPlugin;
import xyz.volcanobay.empiric.platform.ModCompat;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.NetworkSystem;
import xyz.volcanobay.empiric.system.TemperatureSystem;

import java.util.*;

public final class EmpiricTestModules implements EmpiricPlugin {

    public static final String SUBSCRIBER = "empiric_gametest";

    public static HolderModuleType<Ticker, BlockEntityAttachment, BlockEntity> TICKER;
    public static HolderModuleType<Tag, EntityAttachment, Entity> TAG;
    public static ItemModuleType<Count> COUNT;
    public static HolderModuleType<Note, ChunkAttachment, LevelChunk> NOTE;
    public static HolderModuleType<Toggle, LevelAttachment, Level> TOGGLE;
    public static HolderModuleType<Watcher, LevelAttachment, Level> WATCHER;
    public static SpatialModuleType<Marker, BlockAttachment, BlockPos> MARKER;
    public static SpatialModuleType<Transient, BlockAttachment, BlockPos> TRANSIENT;
    public static SpatialModuleType<GlassMark, BlockAttachment, BlockPos> GLASS;
    public static SpatialModuleType<OctMarker, OctAttachment, OctPos> OCT_MARKER;
    public static ItemModuleType<Glow> GLOW;
    public static HolderModuleType<Dial, ChunkAttachment, LevelChunk> DIAL;
    public static HolderModuleType<Radar, ChunkAttachment, LevelChunk> RADAR;
    public static HolderModuleType<Pulse, ChunkAttachment, LevelChunk> PULSE;
    public static HolderModuleType<Signals, ChunkAttachment, LevelChunk> SIGNALS;
    public static HolderModuleType<Toggle, LevelAttachment, Level> DEPENDENCY;
    public static HolderModuleType<Toggle, LevelAttachment, Level> DEPENDENT;
    public static HolderModuleType<Tag, EntityAttachment, Entity> KEPT;
    public static HolderModuleType<Tag, EntityAttachment, Entity> MORTAL;
    public static HolderModuleType<Tag, EntityAttachment, Entity> GROUNDED;
    public static HolderModuleType<Tag, EntityAttachment, Entity> POCKET;
    public static HolderModuleType<Tag, EntityAttachment, Entity> SESSION;
    public static ThingModuleType<ThingValue> THING_VALUE;
    public static HolderModuleType<Global, ServerAttachment, Object> GLOBAL;
    public static HolderModuleType<Global, ServerAttachment, Object> SCRATCH;
    public static final NetworkType<PipeNetwork> PIPES = new NetworkType<>(ResourceLocation.fromNamespaceAndPath("empiric", "test_pipes"), PipeNetwork.class, PipeNetwork::new);
    public static final NetworkType<PipeNetwork> PROBES = new NetworkType<>(ResourceLocation.fromNamespaceAndPath("empiric", "test_probes"), PipeNetwork.class, PipeNetwork::new);

    public static boolean enabled() {
        return System.getProperty("fabric-api.gametest") != null || Boolean.getBoolean("neoforge.gameTestServer");
    }

    @Override
    public void registerSpecs(SpecRegistry specs) {
        specs.fixer(FixedSample.class, 0, data -> data.rename("old", "renamed"));
        specs.polymorphic(ShapeSample.Shape.class)
                .register("empiric_test:circle", ShapeSample.Circle.class)
                .register("empiric_test:square", ShapeSample.Square.class);
    }

    @Override
    public void registerData(DataEntrySystem data) {
        data.register(TargetedDataGameTests.DATA);
        data.register(TargetedDataGameTests.BLOCKS_ONLY);
        data.register(LenientDataGameTests.TUNING);
    }

    @Override
    public void registerModules(ModuleSystem modules) {
        TICKER = modules.register(HolderModuleType.BLOCK_ENTITY.builder(Empiric.id("test_ticker"), Ticker.class, Ticker::new).build());
        TAG = modules.register(HolderModuleType.ENTITY.builder(Empiric.id("test_tag"), Tag.class, Tag::new)
                .autoAttach(attachment -> attachment.entity().getType() == EntityType.PIG)
                .build());
        COUNT = modules.register(ItemModuleType.builder(Empiric.id("test_count"), Count.class, Count::new).build());
        NOTE = modules.register(HolderModuleType.CHUNK.builder(Empiric.id("test_note"), Note.class, Note::new).build());
        TOGGLE = modules.register(HolderModuleType.LEVEL.builder(Empiric.id("test_toggle"), Toggle.class, Toggle::new).build());
        WATCHER = modules.register(HolderModuleType.LEVEL.builder(Empiric.id("test_watcher"), Watcher.class, Watcher::new)
                .autoAttach()
                .build());
        MARKER = modules.register(SpatialModuleType.BLOCK.builder(Empiric.id("test_marker"), Marker.class, Marker::new).build());
        TRANSIENT = modules.register(SpatialModuleType.BLOCK.builder(Empiric.id("test_transient"), Transient.class, Transient::new).drop(EmpiricDropPolicies.UNLOAD).build());
        GLASS = modules.register(SpatialModuleType.BLOCK.builder(Empiric.id("test_glass"), GlassMark.class, GlassMark::new)
                .autoAttach(attachment -> attachment.state().is(Blocks.GLASS))
                .build());
        OCT_MARKER = modules.register(SpatialModuleType.OCT.builder(Empiric.id("test_oct_marker"), OctMarker.class, OctMarker::new).build());
        GLOW = modules.register(ItemModuleType.builder(Empiric.id("test_glow"), Glow.class, Glow::new).build());
        DIAL = modules.register(HolderModuleType.CHUNK.builder(Empiric.id("test_dial"), Dial.class, Dial::new).build());
        PULSE = modules.register(HolderModuleType.CHUNK.builder(Empiric.id("test_pulse"), Pulse.class, Pulse::new).build());
        SIGNALS = modules.register(HolderModuleType.CHUNK.builder(Empiric.id("test_signals"), Signals.class, Signals::new)
                .<Integer, Integer, ServerPlayer>trackEntries("signals.*", ServerPlayer.class, Signals::inRange)
                .build());
        RADAR = modules.register(HolderModuleType.CHUNK.builder(Empiric.id("test_radar"), Radar.class, Radar::new)
                .track(ServerPlayer.class, Radar::visible)
                .track("near", ServerPlayer.class, Radar::near)
                .track("paused", ServerPlayer.class, Radar::paused)
                .build());
        DEPENDENCY = modules.register(HolderModuleType.LEVEL.builder(Empiric.id("test_dependency"), Toggle.class, Toggle::new).build());
        DEPENDENT = modules.register(HolderModuleType.LEVEL.builder(Empiric.id("test_dependent"), Toggle.class, Toggle::new).requires(DEPENDENCY).build());
        KEPT = modules.register(HolderModuleType.ENTITY.builder(Empiric.id("test_kept"), Tag.class, Tag::new).build());
        MORTAL = modules.register(HolderModuleType.ENTITY.builder(Empiric.id("test_mortal"), Tag.class, Tag::new).drop(EmpiricDropPolicies.DEATH).build());
        GROUNDED = modules.register(HolderModuleType.ENTITY.builder(Empiric.id("test_grounded"), Tag.class, Tag::new).drop(EmpiricDropPolicies.LEVEL_CHANGE).build());
        POCKET = modules.register(HolderModuleType.ENTITY.builder(Empiric.id("test_pocket"), Tag.class, Tag::new).drop(EmpiricDropPolicies.INVENTORY_CLEAR).build());
        SESSION = modules.register(HolderModuleType.ENTITY.builder(Empiric.id("test_session"), Tag.class, Tag::new).drop(EmpiricDropPolicies.UNLOAD).build());
        THING_VALUE = modules.register(ThingModuleType.builder(Empiric.id("test_thing_value"), ThingValue.class, ThingValue::new).build());
        GLOBAL = modules.register(HolderModuleType.SERVER.builder(Empiric.id("test_global"), Global.class, Global::new).autoAttach().build());
        SCRATCH = modules.register(HolderModuleType.SERVER.builder(Empiric.id("test_scratch"), Global.class, Global::new).drop(EmpiricDropPolicies.UNLOAD).build());
        NetworkSystem.register(modules, PIPES);
        NetworkSystem.register(modules, PROBES);
        UiGameTests.register(modules);
        EventGameTests.register(modules);
        DataHostGameTests.register(modules);
        GizmoFixtures.register(modules);
        PartGameTests.register(modules);
        if (ModCompat.SABLE) {
            SableGameTests.register(modules);
        }
        modules.followUses(false);
        EmpiricApi.subscribe(SUBSCRIBER, AtmosphereSystem.BLOODSTREAM);
        EmpiricApi.subscribe(SUBSCRIBER, AtmosphereSystem.ITEM_VOLUME);
        EmpiricApi.subscribe(SUBSCRIBER, TemperatureSystem.TEMPERATURE);
        for (ModuleType<?, ?> type : new ModuleType<?, ?>[]{TICKER, TAG, COUNT, NOTE, TOGGLE, WATCHER, MARKER, TRANSIENT, GLASS, OCT_MARKER, GLOW, DIAL, RADAR, PULSE, SIGNALS, KEPT, MORTAL, GROUNDED, POCKET, SESSION, THING_VALUE, GLOBAL, SCRATCH, PIPES.moduleType()}) {
            modules.subscribe(SUBSCRIBER, type);
        }
    }

    public static class Ticker extends Module<BlockEntityAttachment> implements ServerTickBehavior {

        public boolean detached;

        @Data
        public int ticks;

        @Data
        public List<String> strings = new ArrayList<>();

        @Override
        public void serverTick() {
            ticks++;
        }

        @Override
        protected void onDetach() {
            detached = true;
        }
    }

    public static class Tag extends Module<EntityAttachment> {

        public boolean detached;

        @Data
        public String note = "fresh";

        @Override
        protected void onDetach() {
            detached = true;
        }
    }

    public static class ThingValue extends Module<Thing> {

        public int used;
        public int ticked;
        public boolean cancelUse;
        public boolean cancelInsert;
        public boolean cancelSlotUse;
        public int slotUsed;
        public int added;
        public int removed;
        public int parentChanged;
        public boolean lampInBlock;
        public int entered;
        public int left;
        public List<ThingEvents.PortsMoved.Cause> portCauses = new ArrayList<>();
        public List<ThingEvents.DockChanged> dockChanges = new ArrayList<>();
        public List<ThingEvents.FieldChanged> fieldChanges = new ArrayList<>();

        public boolean cancelAction;
        public List<String> actionsRun = new ArrayList<>();
        public boolean cancelPointed;
        public double changeTo = Double.NaN;
        public boolean cancelChange;
        public int pointed;

        @Data
        public int value;
        @Data
        public boolean lamp;
        @Data
        public double level;

        @Subscribe
        void actionRequested(ThingEvents.ActionRequested event) {
            if (cancelAction) {
                event.cancel();
            }
        }

        @Subscribe
        void behaviorEvent(ThingEvents.BehaviorEvent event) {
            if (event.name().startsWith("action:")) {
                actionsRun.add(event.name().substring("action:".length()));
            }
        }

        @Subscribe
        void controlPointed(ThingEvents.ControlPointed event) {
            pointed++;
            if (cancelPointed) {
                event.cancel();
            }
        }

        @Subscribe
        void controlChanging(ThingEvents.ControlChanging event) {
            if (cancelChange) {
                event.cancel();
            } else if (!Double.isNaN(changeTo)) {
                event.setNewValue(changeTo);
            }
        }

        @Subscribe
        void portsMoved(ThingEvents.PortsMoved event) {
            portCauses.add(event.cause());
        }

        @Subscribe
        void inserting(ThingEvents.Inserting event) {
            if (cancelInsert) {
                event.cancel();
            }
        }

        @Subscribe
        void slotUsed(ThingEvents.SlotUsed event) {
            slotUsed++;
            if (cancelSlotUse) {
                event.cancel();
            }
        }

        @Subscribe
        void childAdded(ThingEvents.ChildAdded event) {
            added++;
        }

        @Subscribe
        void childRemoved(ThingEvents.ChildRemoved event) {
            removed++;
        }

        @Subscribe
        void parentChanged(ThingEvents.ParentChanged event) {
            parentChanged++;
            if (lampInBlock) {
                lamp = event.newParent() != null && event.newParent().root() instanceof BlockThingRoot;
            }
        }

        @Subscribe
        void enteredRoot(ThingEvents.EnteredRoot event) {
            entered++;
        }

        @Subscribe
        void dockChanged(ThingEvents.DockChanged event) {
            dockChanges.add(event);
        }

        @Subscribe
        void leftRoot(ThingEvents.LeftRoot event) {
            left++;
        }

        @Subscribe
        void used(ThingEvents.Used event) {
            used++;
            if (cancelUse) {
                event.cancel();
            }
        }

        @Subscribe
        void ticked(ThingEvents.Ticked event) {
            ticked++;
        }

        @Subscribe
        void fieldChanged(ThingEvents.FieldChanged event) {
            fieldChanges.add(event);
        }
    }

    public static class Count extends Module<ItemStackAttachment> {

        @Data
        public int count;
    }

    public static class Dial extends Module<ChunkAttachment> {

        @Data(clientMutable = true)
        public int setting;
        @Data
        public int locked;
    }

    public static class Pulse extends Module<ChunkAttachment> {

        @Data(interval = 3)
        public int slow;
        @Data
        public int fast;
    }

    public static class Signals extends Module<ChunkAttachment> {

        public static final double RANGE = 32;

        /**
         * Signal id to the x it sits at.
         */
        @Data(delta = true)
        public Map<Integer, Integer> signals = new HashMap<>();

        public Track inRange(Integer id, Integer x, ServerPlayer player) {
            return Math.abs(player.getX() - x) < RANGE ? Track.SYNC : Track.CLEAR;
        }
    }

    public static class Radar extends Module<ChunkAttachment> {

        public static final double RANGE = 32;

        @Data
        public int near;
        @Data
        public int paused;
        @Data
        public int plain;
        public Vec3 origin = Vec3.ZERO;
        public boolean hidden;

        private boolean within(ServerPlayer player) {
            return player.position().distanceToSqr(origin) < RANGE * RANGE;
        }

        public Track visible(ServerPlayer player) {
            return hidden ? Track.CLEAR : Track.SYNC;
        }

        public Track near(ServerPlayer player) {
            return within(player) ? Track.SYNC : Track.CLEAR;
        }

        public Track paused(ServerPlayer player) {
            return within(player) ? Track.SYNC : Track.PAUSE;
        }
    }

    public static class Note extends Module<ChunkAttachment> {

        @Data
        public String note = "";
    }

    public static class Global extends Module<ServerAttachment> {

        @Data
        public int value;
    }

    public static class Toggle extends Module<LevelAttachment> {

        @Data
        public int value;
    }

    public static class Marker extends BlockModule implements ServerTickBehavior {

        public boolean detached;
        public int stateChanges;

        @Data
        public int ticks;
        @Data
        public String label = "";

        @Override
        public void serverTick() {
            ticks++;
        }

        @Override
        public void onStateChanged(BlockState oldState, BlockState newState) {
            stateChanges++;
        }

        @Override
        protected void onDetach() {
            detached = true;
        }
    }

    public static class GlassMark extends BlockModule {
    }

    public static class Transient extends BlockModule {

        @Data
        public int value;
    }

    public static class OctMarker extends OctModule {

        public boolean detached;

        @Data
        public String label = "";

        @Override
        protected void onDetach() {
            detached = true;
        }
    }

    public static class PipeNetwork extends NetworkModule {

        @Data
        public int size;
        public int merges;
        public int splits;

        @Override
        public void update() {
            size = (int) octCount();
        }

        @Override
        public void onMerged(NetworkModule absorbed) {
            merges++;
        }

        @Override
        public void onSplit(NetworkModule split) {
            splits++;
        }
    }

    public static class Glow extends Module<ItemStackAttachment> implements ItemRenderBehavior {

        @Data
        public float scale = 1.5f;
    }

    public static class Watcher extends Module<LevelAttachment> implements BlockChangeBehavior {

        public final Set<BlockPos> changed = new HashSet<>();

        @Override
        public void onBlockChanged(BlockPos pos, BlockState oldState, BlockState newState) {
            changed.add(pos);
        }
    }
}
