package xyz.volcanobay.empiric.fabric.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.api.block.BlockTypes;

import java.util.Optional;

/**
 * Vanilla wakes an entity from a bed inside a lambda that checks for a {@link BedBlock}, so data beds are handled here
 * first. NeoForge asks the block instead, which the bed type module answers.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityBedMixin {

    @Inject(method = "stopSleeping", at = @At("HEAD"))
    private void empiric$leaveDataBed(CallbackInfo ci) {
        LivingEntity entity = (LivingEntity) (Object) this;
        Level level = entity.level();
        Optional<BlockPos> sleeping = entity.getSleepingPos();
        if (sleeping.isEmpty() || !level.hasChunkAt(sleeping.get())) {
            return;
        }
        BlockPos pos = sleeping.get();
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof BedBlock || !BlockTypes.actsAs(state, BedBlock.class)) {
            return;
        }
        Direction direction = state.getValue(BedBlock.FACING);
        level.setBlock(pos, state.setValue(BedBlock.OCCUPIED, false), 3);
        Vec3 stand = BedBlock.findStandUpPosition(entity.getType(), level, pos, direction, entity.getYRot()).orElseGet(() -> {
            BlockPos above = pos.above();
            return new Vec3(above.getX() + 0.5, above.getY() + 0.1, above.getZ() + 0.5);
        });
        Vec3 look = Vec3.atBottomCenterOf(pos).subtract(stand).normalize();
        float yaw = (float) Mth.wrapDegrees(Mth.atan2(look.z, look.x) * 180.0F / (float) Math.PI - 90.0);
        entity.setPos(stand.x, stand.y, stand.z);
        entity.setYRot(yaw);
        entity.setXRot(0.0F);
    }
}
