package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ParticleUtils;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.Set;

/**
 * Makes a data block fall when nothing supports it, the way sand and gravel do. It counts as a {@link FallingBlock}
 * and lands through the block's {@link net.minecraft.world.level.block.Fallable} hooks.
 */
public class FallingModule extends Module<TypeAttachment> implements BlockHooks, FallRule {

    /**
     * The color of the dust the falling block gives off, as {@code 0xAARRGGBB}. Zero uses the block's map color.
     */
    @Data(id = "dust_color")
    public int dustColor = 0;
    /**
     * The sound event played where the block lands, or none if not set.
     */
    @Data(id = "land_sound", optional = true)
    public String landSound;
    /**
     * Ticks between the block being placed or disturbed and it starting to fall.
     */
    @Data
    public int delay = 2;

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(FallingBlock.class);
    }

    public int dustColor(BlockState state, BlockGetter level, BlockPos pos) {
        if (dustColor != 0) {
            return dustColor;
        }
        return state.getMapColor(level, pos).col | 0xFF000000;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        level.scheduleTick(pos, state.getBlock(), delay);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        level.scheduleTick(pos, state.getBlock(), delay);
        return state;
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (FallingBlock.isFree(level.getBlockState(pos.below())) && pos.getY() >= level.getMinBuildHeight()) {
            FallingBlockEntity.fall(level, pos, state);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(16) == 0 && FallingBlock.isFree(level.getBlockState(pos.below()))) {
            ParticleUtils.spawnParticleBelow(level, pos, random, new BlockParticleOption(ParticleTypes.FALLING_DUST, state));
        }
    }

    @Override
    public void onLand(Level level, BlockPos pos, BlockState state, BlockState replaced, FallingBlockEntity entity) {
        if (landSound != null && !landSound.isEmpty()) {
            BlockSounds.play(null, level, pos, landSound);
        }
    }
}
