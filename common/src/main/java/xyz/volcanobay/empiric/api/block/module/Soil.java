package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

final class Soil {

    private Soil() {
    }

    static boolean matches(String soil, BlockState state) {
        boolean tag = soil.startsWith("#");
        ResourceLocation id = ResourceLocation.parse(tag ? soil.substring(1) : soil);
        if (!tag && BuiltInRegistries.BLOCK.containsKey(id)) {
            return state.is(BuiltInRegistries.BLOCK.get(id));
        }
        return state.is(TagKey.create(Registries.BLOCK, id));
    }

    static boolean isBushSoil(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(Blocks.FARMLAND);
    }

    static BlockState breakWithoutSupport(BlockState state, LevelReader level, BlockPos pos) {
        return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
    }
}
