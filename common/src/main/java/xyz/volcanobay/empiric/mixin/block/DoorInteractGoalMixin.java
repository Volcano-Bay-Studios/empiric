package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.DoorInteractGoal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.module.BuildingModules;
import xyz.volcanobay.empiric.api.block.module.DoorModule;

@Mixin(DoorInteractGoal.class)
public abstract class DoorInteractGoalMixin {

    @Shadow
    protected Mob mob;
    @Shadow
    protected BlockPos doorPos;
    @Shadow
    protected boolean hasDoor;

    @WrapMethod(method = "isOpen")
    private boolean empiric$isOpen(Operation<Boolean> original) {
        if (hasDoor) {
            BlockState state = mob.level().getBlockState(doorPos);
            if (state.getBlock() instanceof DataBlock && BuildingModules.DOOR.get(state) != null && state.hasProperty(BlockStateProperties.OPEN)) {
                return state.getValue(BlockStateProperties.OPEN);
            }
        }
        return original.call();
    }

    @WrapMethod(method = "setOpen")
    private void empiric$setOpen(boolean open, Operation<Void> original) {
        if (hasDoor) {
            BlockState state = mob.level().getBlockState(doorPos);
            if (state.getBlock() instanceof DataBlock) {
                DoorModule door = BuildingModules.DOOR.get(state);
                if (door != null && state.hasProperty(BlockStateProperties.OPEN)) {
                    door.setOpen(mob, mob.level(), state, doorPos, open);
                    return;
                }
            }
        }
        original.call(open);
    }
}
