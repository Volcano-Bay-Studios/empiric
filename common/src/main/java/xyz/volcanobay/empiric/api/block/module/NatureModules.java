package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.registry.Register;

/**
 * The block type modules that give a data block the behaviour of vanilla's physics and plant blocks. Each one is given
 * in a prototype's {@code "modules"}, such as {@code "empiric:falling": {}}.
 */
public final class NatureModules {

    @Register("falling")
    public static final HolderModuleType<FallingModule, TypeAttachment, Object> FALLING = HolderModuleType.TYPE.builder(FallingModule.class, FallingModule::new).build();
    @Register("leaves")
    public static final HolderModuleType<LeavesModule, TypeAttachment, Object> LEAVES = HolderModuleType.TYPE.builder(LeavesModule.class, LeavesModule::new).build();
    @Register("crop")
    public static final HolderModuleType<CropModule, TypeAttachment, Object> CROP = HolderModuleType.TYPE.builder(CropModule.class, CropModule::new).build();
    @Register("sapling")
    public static final HolderModuleType<SaplingModule, TypeAttachment, Object> SAPLING = HolderModuleType.TYPE.builder(SaplingModule.class, SaplingModule::new).build();

    private NatureModules() {
    }
}
