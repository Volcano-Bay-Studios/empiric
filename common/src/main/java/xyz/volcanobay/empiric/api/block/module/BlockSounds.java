package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;

final class BlockSounds {

    private BlockSounds() {
    }

    static void play(Entity source, Level level, BlockPos pos, String id) {
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.parse(id));
        if (sound == null) {
            return;
        }
        level.playSound(source, pos, sound, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
    }

    static void play(@Nullable Entity source, Level level, BlockPos pos, String id, float volume, float pitch) {
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.parse(id));
        if (sound == null) {
            return;
        }
        level.playSound(source, pos, sound, SoundSource.BLOCKS, volume, pitch);
    }

    static void open(Entity source, Level level, BlockPos pos, boolean open, String openSound, String closeSound) {
        play(source, level, pos, open ? openSound : closeSound);
        level.gameEvent(source, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
    }

    static void power(BlockState state, Level level, BlockPos pos, boolean powered, String openSound, String closeSound) {
        if (powered == state.getValue(BlockStateProperties.POWERED)) {
            return;
        }
        BlockState changed = state.setValue(BlockStateProperties.POWERED, powered);
        if (state.getValue(BlockStateProperties.OPEN) != powered) {
            changed = changed.setValue(BlockStateProperties.OPEN, powered);
            open(null, level, pos, powered, openSound, closeSound);
        }
        level.setBlock(pos, changed, 2);
    }
}
