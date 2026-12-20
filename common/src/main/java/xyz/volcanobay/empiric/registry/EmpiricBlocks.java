package xyz.volcanobay.empiric.registry;

import xyz.volcanobay.empiric.api.oct.OctBlockComplement;
import xyz.volcanobay.empiric.api.part.PartOctBlock;
import xyz.volcanobay.empiric.oct.FullOctBlock;

import java.util.function.Supplier;

public final class EmpiricBlocks {

    public static final Supplier<FullOctBlock> OCT_BLOCK = FullOctBlock.REF;
    public static final Supplier<PartOctBlock> PART = PartOctBlock.REF;
    public static final Supplier<OctBlockComplement> OCT_BLOCK_COMPLEMENT = OctBlockComplement.REF;

    private EmpiricBlocks() {
    }
}
