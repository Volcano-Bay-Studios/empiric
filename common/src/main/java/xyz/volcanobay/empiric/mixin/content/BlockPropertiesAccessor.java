package xyz.volcanobay.empiric.mixin.content;

import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockBehaviour.Properties.class)
public interface BlockPropertiesAccessor {

    @Accessor("hasCollision")
    boolean empiric$hasCollision();

    @Accessor("explosionResistance")
    float empiric$explosionResistance();

    @Accessor("isRandomlyTicking")
    boolean empiric$randomlyTicking();

    @Accessor("soundType")
    SoundType empiric$soundType();

    @Accessor("friction")
    float empiric$friction();

    @Accessor("speedFactor")
    float empiric$speedFactor();

    @Accessor("jumpFactor")
    float empiric$jumpFactor();

    @Accessor("dynamicShape")
    boolean empiric$dynamicShape();
}
