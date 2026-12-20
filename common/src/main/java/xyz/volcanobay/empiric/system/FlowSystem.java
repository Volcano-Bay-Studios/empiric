package xyz.volcanobay.empiric.system;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.atmosphere.flow.*;
import xyz.volcanobay.empiric.api.attachment.ChunkAttachment;
import xyz.volcanobay.empiric.api.attachment.LevelAttachment;
import xyz.volcanobay.empiric.api.module.EmpiricDropPolicies;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.core.system.SystemScheduler;

/**
 * The parts of gas flow, each subscribed on its own with {@code EmpiricApi.subscribe(modId, FlowSystem.X)}. A part
 * subscribes the parts it needs by itself. Nothing is built, run or changed for a part nobody subscribes to.
 */
public final class FlowSystem {

    /**
     * Which octs gas can pass through, cached per chunk section. Needed by flow, jets and raycasts through gas.
     */
    @Register("passability")
    public static final HolderModuleType<PassabilityModule, ChunkAttachment, LevelChunk> PASSABILITY = HolderModuleType.CHUNK.builder(PassabilityModule.class, PassabilityModule::new)
            .drop(EmpiricDropPolicies.UNLOAD)
            .build();

    /**
     * Blocks that let some gas through, from the {@code empiric:atmosphere/sealing} block data. Open blocks such as grates
     * and open doors join the rooms on both sides. Semi-sealed blocks keep rooms apart and only seep. Without it every
     * block with a collision shape is airtight. Rooms take the change as their blocks next change.
     */
    @Register(value = "sealing", after = "empiric:atmosphere")
    public static final HolderModuleType<SealingModule, LevelAttachment, Level> SEALING = HolderModuleType.LEVEL.builder(SealingModule.class, SealingModule::new)
            .requires(AtmosphereSystem.ATMOSPHERE.moduleType())
            .onEnable(SealingSystem::changed)
            .onDisable(SealingSystem::changed)
            .build();

    /**
     * Gas moving inside sealed rooms, by pressure and buoyancy. A room wakes when gas or heat is put into one spot of it
     * through {@link RoomFlowSystem#inject} or {@link RoomFlowSystem#heat}, and sleeps again once still.
     */
    @Register(value = "flow", after = "empiric:atmosphere")
    public static final HolderModuleType<FlowModule, LevelAttachment, Level> FLOW = HolderModuleType.LEVEL.builder(FlowModule.class, FlowModule::new)
            .requires(AtmosphereSystem.ATMOSPHERE.moduleType())
            .autoAttach(attachment -> !attachment.level().isClientSide())
            .onDisable(RoomFlowSystem::disabled)
            .build();

    /**
     * Heat between a flowing room's walls and the air cell beside each wall, rather than the room's mean air, faster
     * where the air moves. A wall hot or cold enough to warm or cool some 2 m block of a sleeping room's air by more
     * than {@link AtmosphereThermalSystem#WAKE_KELVIN} in one exchange wakes the room. Without it walls trade heat with
     * the room's single volume and never wake it.
     */
    @Register(value = "wall_heating", after = {"empiric:flow", "empiric:temperature"})
    public static final HolderModuleType<WallHeatingModule, LevelAttachment, Level> WALL_HEATING = HolderModuleType.LEVEL.builder(WallHeatingModule.class, WallHeatingModule::new)
            .requires(FLOW, TemperatureSystem.TEMPERATURE)
            .build();

    /**
     * Moving gas pushes the entities in awake rooms and outdoor wakes, through {@link EntityDragSystem}.
     */
    @Register(value = "entity_drag", after = "empiric:flow")
    public static final HolderModuleType<EntityDragModule, LevelAttachment, Level> ENTITY_DRAG = HolderModuleType.LEVEL.builder(EntityDragModule.class, EntityDragModule::new)
            .requires(FLOW)
            .build();

    /**
     * Jets of gas, through {@link JetSystem}. A {@link xyz.volcanobay.empiric.api.atmosphere.flow.JetSource} adds its gas
     * a little way out of its nozzle, or just short of the wall it hits, bending along that wall. With {@code FLOW} on
     * it also drives the room's or the open air's gas. Its near field always pushes the entities in it.
     */
    @Register(value = "jets", after = "empiric:passability")
    public static final HolderModuleType<JetsModule, LevelAttachment, Level> JETS = HolderModuleType.LEVEL.builder(JetsModule.class, JetsModule::new)
            .requires(PASSABILITY)
            .autoAttach(attachment -> !attachment.level().isClientSide())
            .build();

    /**
     * Gas seeps slowly through semi-sealed blocks such as planks and closed wooden doors, from the room with the higher
     * pressure to the room or open air beyond, through {@link SeepageSystem}. It moves gas and its heat but no momentum,
     * so it never wakes a room. Blocks may filter what crosses.
     */
    @Register(value = "seepage", after = "empiric:sealing")
    public static final HolderModuleType<SeepageModule, LevelAttachment, Level> SEEPAGE = HolderModuleType.LEVEL.builder(SeepageModule.class, SeepageModule::new)
            .requires(SEALING)
            .autoAttach(attachment -> !attachment.level().isClientSide())
            .onDisable(SeepageSystem::changed)
            .build();

    /**
     * Blocks with a {@code maxPressureDiffKpa} in their sealing data break once the pressure difference across them
     * passes it, through {@link SeepageSystem}. The rooms then merge and a breach vents as usual.
     */
    @Register(value = "blowouts", after = "empiric:sealing")
    public static final HolderModuleType<BlowoutModule, LevelAttachment, Level> BLOWOUTS = HolderModuleType.LEVEL.builder(BlowoutModule.class, BlowoutModule::new)
            .requires(SEALING)
            .onDisable(SeepageSystem::changed)
            .build();

    private FlowSystem() {
    }

    /**
     * The level's module of a flow part, attached now if the part is enabled but hasn't attached yet, as in the tick
     * after it was switched on. Null on the client, while the part is off (even before its module detaches), or inside a
     * system wave before it attached.
     */
    @ApiStatus.Internal
    @Nullable
    public static <M extends Module<LevelAttachment>> M module(HolderModuleType<M, LevelAttachment, Level> type, Level level) {
        if (level.isClientSide() || !type.isEnabled()) {
            return null;
        }
        M module = type.get(level);
        if (module != null || SystemScheduler.isRunning()) {
            return module;
        }
        return type.attach(level);
    }
}
