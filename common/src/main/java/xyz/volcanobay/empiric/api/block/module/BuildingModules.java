package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.core.registry.Register;

/**
 * The block type modules that give a data block the shape and behaviour of vanilla's building blocks. Each one is given
 * in a prototype's {@code "modules"}, such as {@code "empiric:slab": {}}. A type module that vanilla makes
 * waterloggable adds the {@code waterlogged} state itself, so {@link #WATERLOGGABLE} is only for other blocks.
 */
public final class BuildingModules {

    @Register("waterloggable")
    public static final HolderModuleType<WaterloggableModule, TypeAttachment, Object> WATERLOGGABLE = HolderModuleType.TYPE.builder(WaterloggableModule.class, WaterloggableModule::new).build();
    @Register("slab")
    public static final HolderModuleType<SlabModule, TypeAttachment, Object> SLAB = HolderModuleType.TYPE.builder(SlabModule.class, SlabModule::new).build();
    @Register("stairs")
    public static final HolderModuleType<StairsModule, TypeAttachment, Object> STAIRS = HolderModuleType.TYPE.builder(StairsModule.class, StairsModule::new).build();
    @Register("fence")
    public static final HolderModuleType<FenceModule, TypeAttachment, Object> FENCE = HolderModuleType.TYPE.builder(FenceModule.class, FenceModule::new).build();
    @Register("fence_gate")
    public static final HolderModuleType<FenceGateModule, TypeAttachment, Object> FENCE_GATE = HolderModuleType.TYPE.builder(FenceGateModule.class, FenceGateModule::new).build();
    @Register("wall")
    public static final HolderModuleType<WallModule, TypeAttachment, Object> WALL = HolderModuleType.TYPE.builder(WallModule.class, WallModule::new).build();
    @Register("pane")
    public static final HolderModuleType<PaneModule, TypeAttachment, Object> PANE = HolderModuleType.TYPE.builder(PaneModule.class, PaneModule::new).build();
    @Register("door")
    public static final HolderModuleType<DoorModule, TypeAttachment, Object> DOOR = HolderModuleType.TYPE.builder(DoorModule.class, DoorModule::new).build();
    @Register("trapdoor")
    public static final HolderModuleType<TrapdoorModule, TypeAttachment, Object> TRAPDOOR = HolderModuleType.TYPE.builder(TrapdoorModule.class, TrapdoorModule::new).build();
    @Register("state_shapes")
    public static final HolderModuleType<ShapesModule, TypeAttachment, Object> SHAPES = HolderModuleType.TYPE.builder(ShapesModule.class, ShapesModule::new).build();
    @Register("multiblock")
    public static final HolderModuleType<MultiblockModule, TypeAttachment, Object> MULTIBLOCK = HolderModuleType.TYPE.builder(MultiblockModule.class, MultiblockModule::new).build();
    @Register("edge_mount")
    public static final HolderModuleType<EdgeMountModule, TypeAttachment, Object> EDGE_MOUNT = HolderModuleType.TYPE.builder(EdgeMountModule.class, EdgeMountModule::new).build();

    private BuildingModules() {
    }
}
