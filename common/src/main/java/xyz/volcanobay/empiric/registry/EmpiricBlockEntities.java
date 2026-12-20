package xyz.volcanobay.empiric.registry;

import net.minecraft.world.level.block.entity.BlockEntityType;
import xyz.volcanobay.empiric.api.registry.ValidBlocks;
import xyz.volcanobay.empiric.content.LegacyContentBlockEntity;
import xyz.volcanobay.empiric.core.registry.Ref;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.oct.FullOctBlockEntity;

import java.util.function.Supplier;

public final class EmpiricBlockEntities {

    @Register("oct_block")
    @ValidBlocks("oct_block")
    private static final Ref<BlockEntityType<FullOctBlockEntity>> OCT_BLOCK_REF = Ref.create();

    @Register("content_block")
    @ValidBlocks({"content_block", "content_block_partial"})
    private static final Ref<BlockEntityType<LegacyContentBlockEntity>> CONTENT_BLOCK_REF = Ref.create();

    public static final Supplier<BlockEntityType<FullOctBlockEntity>> OCT_BLOCK = OCT_BLOCK_REF;

    public static final Supplier<BlockEntityType<LegacyContentBlockEntity>> CONTENT_BLOCK = CONTENT_BLOCK_REF;

    private EmpiricBlockEntities() {
    }
}
