package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.module.SpatialModuleType;
import xyz.volcanobay.empiric.core.registry.Register;

/**
 * The type modules that give a data block the function of vanilla's storage, redstone, bed and sign blocks. Each one
 * is given in a prototype's {@code "modules"}, such as {@code "empiric:lever": {}}. The container and sign type modules
 * keep their data in block modules that attach by themselves when such a block is placed.
 */
public final class FunctionalModules {

    @Register("container")
    public static final HolderModuleType<ContainerModule, TypeAttachment, Object> CONTAINER = HolderModuleType.TYPE.builder(ContainerModule.class, ContainerModule::new).build();
    @Register("lever")
    public static final HolderModuleType<LeverModule, TypeAttachment, Object> LEVER = HolderModuleType.TYPE.builder(LeverModule.class, LeverModule::new).build();
    @Register("button")
    public static final HolderModuleType<ButtonModule, TypeAttachment, Object> BUTTON = HolderModuleType.TYPE.builder(ButtonModule.class, ButtonModule::new).build();
    @Register("pressure_plate")
    public static final HolderModuleType<PressurePlateModule, TypeAttachment, Object> PRESSURE_PLATE = HolderModuleType.TYPE.builder(PressurePlateModule.class, PressurePlateModule::new).build();
    @Register("redstone_emitter")
    public static final HolderModuleType<RedstoneEmitterModule, TypeAttachment, Object> REDSTONE_EMITTER = HolderModuleType.TYPE.builder(RedstoneEmitterModule.class, RedstoneEmitterModule::new).build();
    @Register("bed")
    public static final HolderModuleType<BedModule, TypeAttachment, Object> BED = HolderModuleType.TYPE.builder(BedModule.class, BedModule::new).build();
    @Register("sign")
    public static final HolderModuleType<SignModule, TypeAttachment, Object> SIGN = HolderModuleType.TYPE.builder(SignModule.class, SignModule::new).build();

    /**
     * Holds the items of a block with the container type module. It attaches when such a block is placed and is saved
     * with the chunk.
     */
    @Register("container_module")
    public static final SpatialModuleType<ContainerContents, BlockAttachment, BlockPos> CONTAINER_MODULE = SpatialModuleType.BLOCK.builder(ContainerContents.class, ContainerContents::new)
            .autoAttach(attachment -> !attachment.level().isClientSide() && CONTAINER.get(attachment.state()) != null)
            .build();
    /**
     * Holds the text of a block with the sign type module, and shows it in the tooltip of the block.
     */
    @Register("sign_module")
    public static final SpatialModuleType<SignText, BlockAttachment, BlockPos> SIGN_MODULE = SpatialModuleType.BLOCK.builder(SignText.class, SignText::new)
            .autoAttach(attachment -> !attachment.level().isClientSide() && SIGN.get(attachment.state()) != null)
            .build();

    private FunctionalModules() {
    }
}
