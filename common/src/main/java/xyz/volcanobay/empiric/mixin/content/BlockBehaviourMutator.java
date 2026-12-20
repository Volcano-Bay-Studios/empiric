package xyz.volcanobay.empiric.mixin.content;

import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lets a data block take new properties while the game runs, when its prototype changes.
 */
@Mixin(BlockBehaviour.class)
public interface BlockBehaviourMutator {

    @Mutable
    @Accessor("properties")
    void empiric$setProperties(BlockBehaviour.Properties properties);

    @Mutable
    @Accessor("hasCollision")
    void empiric$setHasCollision(boolean hasCollision);

    @Mutable
    @Accessor("explosionResistance")
    void empiric$setExplosionResistance(float resistance);

    @Mutable
    @Accessor("isRandomlyTicking")
    void empiric$setRandomlyTicking(boolean ticking);

    @Mutable
    @Accessor("soundType")
    void empiric$setSoundType(SoundType soundType);

    @Mutable
    @Accessor("friction")
    void empiric$setFriction(float friction);

    @Mutable
    @Accessor("speedFactor")
    void empiric$setSpeedFactor(float factor);

    @Mutable
    @Accessor("jumpFactor")
    void empiric$setJumpFactor(float factor);

    @Mutable
    @Accessor("dynamicShape")
    void empiric$setDynamicShape(boolean dynamic);
}
