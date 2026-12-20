package xyz.volcanobay.empiric.debug;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import xyz.volcanobay.empiric.api.EmpiricApi;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.module.SpatialModuleType;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.api.ui.UiScreenType;
import xyz.volcanobay.empiric.api.ui.UiScreens;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.debug.module.*;

import java.util.ArrayList;
import java.util.List;

public final class DebugBlocks {

    public static final double DT = 0.05;
    public static final double ROOM_KELVIN = 293.15;

    @Register("debug_fire_module")
    public static final SpatialModuleType<FireModule, BlockAttachment, BlockPos> FIRE = SpatialModuleType.BLOCK.builder(FireModule.class, FireModule::new)
            .uses(FlowSystem.FLOW, FlowSystem.WALL_HEATING, FlowSystem.ENTITY_DRAG)
            .build();
    @Register("debug_jet_module")
    public static final SpatialModuleType<JetModule, BlockAttachment, BlockPos> JET = SpatialModuleType.BLOCK.builder(JetModule.class, JetModule::new)
            .uses(FlowSystem.JETS, FlowSystem.FLOW, FlowSystem.WALL_HEATING, FlowSystem.ENTITY_DRAG)
            .build();
    @Register("debug_fan_module")
    public static final SpatialModuleType<FanModule, BlockAttachment, BlockPos> FAN = SpatialModuleType.BLOCK.builder(FanModule.class, FanModule::new)
            .uses(FlowSystem.FLOW, FlowSystem.WALL_HEATING, FlowSystem.ENTITY_DRAG)
            .build();
    @Register("debug_tracer_module")
    public static final SpatialModuleType<TracerModule, BlockAttachment, BlockPos> TRACER = SpatialModuleType.BLOCK.builder(TracerModule.class, TracerModule::new)
            .uses(FlowSystem.FLOW)
            .build();
    @Register("debug_source_module")
    public static final SpatialModuleType<SourceModule, BlockAttachment, BlockPos> SOURCE = SpatialModuleType.BLOCK.builder(SourceModule.class, SourceModule::new)
            .uses(AtmosphereSystem.VOLUME.moduleType(), FlowSystem.FLOW, FlowSystem.WALL_HEATING, FlowSystem.ENTITY_DRAG)
            .build();
    @Register("debug_void_module")
    public static final SpatialModuleType<VoidModule, BlockAttachment, BlockPos> VOID = SpatialModuleType.BLOCK.builder(VoidModule.class, VoidModule::new)
            .uses(AtmosphereSystem.VOLUME.moduleType(), FlowSystem.FLOW, FlowSystem.WALL_HEATING, FlowSystem.ENTITY_DRAG)
            .build();
    @Register("debug_vent_module")
    public static final SpatialModuleType<VentModule, BlockAttachment, BlockPos> VENT = SpatialModuleType.BLOCK.builder(VentModule.class, VentModule::new)
            .uses(AtmosphereSystem.VOLUME.moduleType(), FlowSystem.FLOW, FlowSystem.WALL_HEATING, FlowSystem.ENTITY_DRAG)
            .build();

    @Register(value = "debug_fire_screen", after = "empiric:debug_fire_module")
    public static final UiScreenType<FireModule> FIRE_SCREEN = UiScreens.define(FIRE, DebugScreen::fire);
    @Register(value = "debug_jet_screen", after = "empiric:debug_jet_module")
    public static final UiScreenType<JetModule> JET_SCREEN = UiScreens.define(JET, DebugScreen::jet);
    @Register(value = "debug_fan_screen", after = "empiric:debug_fan_module")
    public static final UiScreenType<FanModule> FAN_SCREEN = UiScreens.define(FAN, DebugScreen::fan);
    @Register(value = "debug_tracer_screen", after = "empiric:debug_tracer_module")
    public static final UiScreenType<TracerModule> TRACER_SCREEN = UiScreens.define(TRACER, DebugScreen::tracer);
    @Register(value = "debug_source_screen", after = "empiric:debug_source_module")
    public static final UiScreenType<SourceModule> SOURCE_SCREEN = UiScreens.define(SOURCE, DebugScreen::source);
    @Register(value = "debug_void_screen", after = "empiric:debug_void_module")
    public static final UiScreenType<VoidModule> VOID_SCREEN = UiScreens.define(VOID, DebugScreen::drain);
    @Register(value = "debug_vent_screen", after = "empiric:debug_vent_module")
    public static final UiScreenType<VentModule> VENT_SCREEN = UiScreens.define(VENT, DebugScreen::vent);

    private DebugBlocks() {
    }

    public static void subscribe(String modId) {
        EmpiricApi.subscribe(modId, FIRE);
        EmpiricApi.subscribe(modId, JET);
        EmpiricApi.subscribe(modId, FAN);
        EmpiricApi.subscribe(modId, TRACER);
        EmpiricApi.subscribe(modId, SOURCE);
        EmpiricApi.subscribe(modId, VOID);
        EmpiricApi.subscribe(modId, VENT);
    }


    public static OctPos faceOct(BlockPos pos, Direction direction) {
        long x = pos.getX() * 2L + (direction.getStepX() > 0 ? 2 : direction.getStepX() < 0 ? -1 : 0);
        long y = pos.getY() * 2L + (direction.getStepY() > 0 ? 2 : direction.getStepY() < 0 ? -1 : 0);
        long z = pos.getZ() * 2L + (direction.getStepZ() > 0 ? 2 : direction.getStepZ() < 0 ? -1 : 0);
        return new OctPos(x, y, z);
    }

    public static List<String> gases() {
        List<String> gases = new ArrayList<>();
        for (DataEntry<Chemical> entry : ChemicalRegistry.CHEMICALS.entries()) {
            if (entry.id().equals("empiric:water") || entry.value().phaseAt(20) == Volume.State.GAS) {
                gases.add(entry.id());
            }
        }
        gases.sort(String::compareTo);
        return gases;
    }

    public static String gasName(String id) {
        Chemical chemical = ChemicalRegistry.getChemical(id);
        return chemical == null || chemical.getName() == null || chemical.getName().isEmpty() ? id : chemical.getName();
    }

    public static void addGas(Volume volume, Chemical chemical, double moles, double kelvin) {
        double capacity = volume.heatCapacity();
        double incoming = moles * chemical.getHeatCapacity(Volume.State.GAS);
        double before = volume.getTemperature();
        volume.addChemical(chemical, moles, Volume.State.GAS);
        if (capacity <= 0 || before <= 0) {
            volume.setTemperature(kelvin);
        } else {
            volume.setTemperature((capacity * before + incoming * kelvin) / (capacity + incoming));
        }
    }
}
