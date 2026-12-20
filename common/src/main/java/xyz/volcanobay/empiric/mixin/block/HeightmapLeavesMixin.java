package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.block.BlockTypes;

import java.util.function.Predicate;

@Mixin(Heightmap.class)
public abstract class HeightmapLeavesMixin {

    @WrapOperation(method = "update", at = @At(value = "INVOKE", target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z"))
    private boolean empiric$leaves(Predicate<BlockState> predicate, Object state, Operation<Boolean> original) {
        if (!original.call(predicate, state)) {
            return false;
        }
        return !(predicate == Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque() && state instanceof BlockState blockState && BlockTypes.actsAs(blockState, LeavesBlock.class));
    }
}
