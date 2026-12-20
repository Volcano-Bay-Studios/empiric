package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.module.BuildingModules;
import xyz.volcanobay.empiric.api.block.module.DoorModule;

@Mixin(DoorBlock.class)
public abstract class DoorBlockMixin {

    @WrapMethod(method = "isWoodenDoor(Lnet/minecraft/world/level/block/state/BlockState;)Z")
    private static boolean empiric$woodenDoor(BlockState state, Operation<Boolean> original) {
        if (original.call(state)) {
            return true;
        }
        if (!(state.getBlock() instanceof DataBlock)) {
            return false;
        }
        DoorModule door = BuildingModules.DOOR.get(state);
        return door != null && door.opensByHand;
    }
}
