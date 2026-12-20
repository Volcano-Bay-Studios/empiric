package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(DismountHelper.class)
public abstract class DismountHelperMixin {

    @WrapMethod(method = "nonClimbableShape")
    private static VoxelShape empiric$trapdoor(BlockGetter level, BlockPos pos, Operation<VoxelShape> original) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(BlockTags.CLIMBABLE) && BlockTypes.actsAs(state, TrapDoorBlock.class) && state.getValue(BlockStateProperties.OPEN)) {
            return Shapes.empty();
        }
        return original.call(level, pos);
    }
}
