package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Implemented by a block type module to make the block grow with bone meal. {@link
 * xyz.volcanobay.empiric.api.content.DataBlock} is a {@link net.minecraft.world.level.block.BonemealableBlock} and asks
 * every type module that has this. The block takes bone meal when any of them says it is a target.
 */
public interface BonemealRule {

    boolean isBonemealTarget(BlockState state, LevelReader level, BlockPos pos);

    default boolean isBonemealSuccess(BlockState state, Level level, RandomSource random, BlockPos pos) {
        return true;
    }

    void performBonemeal(BlockState state, ServerLevel level, RandomSource random, BlockPos pos);
}
