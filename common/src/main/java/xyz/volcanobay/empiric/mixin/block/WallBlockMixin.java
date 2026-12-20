package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(WallBlock.class)
public abstract class WallBlockMixin {

    @WrapMethod(method = "connectsTo")
    private boolean empiric$connects(BlockState state, boolean sideSolid, Direction direction, Operation<Boolean> original) {
        if (original.call(state, sideSolid, direction)) {
            return true;
        }
        return BlockTypes.actsAs(state, WallBlock.class) || BlockTypes.actsAs(state, IronBarsBlock.class)
                || BlockTypes.actsAs(state, FenceGateBlock.class) && FenceGateBlock.connectsToDirection(state, direction);
    }

    @WrapMethod(method = "shouldRaisePost")
    private boolean empiric$raisePost(BlockState state, BlockState neighbour, VoxelShape shape, Operation<Boolean> original) {
        if (BlockTypes.actsAs(neighbour, WallBlock.class) && neighbour.getValue(BlockStateProperties.UP)) {
            return true;
        }
        return original.call(state, neighbour, shape);
    }
}
