package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import xyz.volcanobay.empiric.api.block.BlockHooks;

import java.util.List;

/**
 * Lets a data block hold water like a vanilla waterlogged block. It adds the {@code waterlogged} state, is placed
 * waterlogged in water, and takes and gives water through buckets and flowing water. Type modules that vanilla makes
 * waterloggable, such as slabs, stairs and fences, add the same state themselves, so this type module is only needed
 * for blocks that have none of them.
 */
public class WaterloggableModule extends Module<TypeAttachment> implements BlockHooks {

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.WATERLOGGED);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.WATERLOGGED, false);
    }

}
