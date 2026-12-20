package xyz.volcanobay.empiric.api.model;

import net.minecraft.core.BlockPos;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.module.SpatialModuleType;
import xyz.volcanobay.empiric.core.registry.Register;

/**
 * {@link ModelStatesModule} on a block that isn't a thing, such as a content block, under the id
 * {@code empiric:block_model_state}. A multiblock has it on its core.
 */
public final class BlockModelStates extends ModelStatesModule<BlockAttachment> {

    @Register("block_model_state")
    public static final SpatialModuleType<BlockModelStates, BlockAttachment, BlockPos> TYPE = SpatialModuleType.BLOCK.builder(BlockModelStates.class, BlockModelStates::new)
            .autoAttach(block -> !block.level().isClientSide() && DataBlock.corePos(block.state(), block.pos()).equals(block.pos()) && ModelStatesConfig.TYPE.get(block.state()) != null)
            .build();

    @Override
    protected Object typeOf(BlockAttachment block) {
        return block.state();
    }
}
