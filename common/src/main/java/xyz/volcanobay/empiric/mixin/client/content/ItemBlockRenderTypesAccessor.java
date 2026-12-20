package xyz.volcanobay.empiric.mixin.client.content;

import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/**
 * The block to chunk layer map both loaders read, so data blocks can join a layer without loader code.
 */
@Mixin(ItemBlockRenderTypes.class)
public interface ItemBlockRenderTypesAccessor {

    @Accessor("TYPE_BY_BLOCK")
    static Map<Block, RenderType> empiric$typeByBlock() {
        throw new AssertionError();
    }
}
