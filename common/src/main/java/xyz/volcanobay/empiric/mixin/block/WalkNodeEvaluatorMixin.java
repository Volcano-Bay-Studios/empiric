package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.module.BuildingModules;
import xyz.volcanobay.empiric.api.block.module.DoorModule;

@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeEvaluatorMixin {

    @Definition(id = "target", type = FenceGateBlock.class)
    @Expression("? instanceof target")
    @ModifyExpressionValue(method = "getPathTypeFromState", at = @At("MIXINEXTRAS:EXPRESSION"), require = 0)
    private static boolean empiric$gate(boolean original, @Local BlockState state) {
        return original || BlockTypes.actsAs(state, FenceGateBlock.class);
    }

    @WrapMethod(method = "getPathTypeFromState")
    private static PathType empiric$door(BlockGetter level, BlockPos pos, Operation<PathType> original) {
        BlockState state = level.getBlockState(pos);
        DoorModule door = state.getBlock() instanceof DataBlock ? BuildingModules.DOOR.get(state) : null;
        if (door == null || !state.hasProperty(BlockStateProperties.OPEN)) {
            return original.call(level, pos);
        }
        if (state.getValue(BlockStateProperties.OPEN)) {
            return PathType.DOOR_OPEN;
        }
        return door.opensByHand ? PathType.DOOR_WOOD_CLOSED : PathType.DOOR_IRON_CLOSED;
    }
}
