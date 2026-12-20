package xyz.volcanobay.empiric.mixin.sable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.system.BlockMoveSystem;
import xyz.volcanobay.empiric.system.SubLevelModuleSystem;

/**
 * Carries what Empiric keeps by position along with world blocks that Sable assembles into a sub-level, for every
 * assembler that goes through {@link SubLevelAssemblyHelper#assembleBlocks}.
 */
@Mixin(value = SubLevelAssemblyHelper.class, remap = false)
public class SubLevelAssemblyHelperMixin {

    @WrapMethod(method = "assembleBlocks")
    private static ServerSubLevel empiric$carry(ServerLevel level, BlockPos anchor, Iterable<BlockPos> blocks, BoundingBox3ic bounds, Operation<ServerSubLevel> original) {
        BlockMoveSystem.Captured carried = SubLevelModuleSystem.assembling(level, blocks);
        ServerSubLevel subLevel = original.call(level, anchor, blocks, bounds);
        SubLevelModuleSystem.assembled(subLevel, anchor, blocks, carried);
        return subLevel;
    }
}
