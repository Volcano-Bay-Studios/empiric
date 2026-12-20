package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Placement;
import xyz.volcanobay.empiric.api.part.Spot;

/**
 * Hooks for a mod's own drag of a thing, such as a cursor mode. Empiric has no drag of its own. Each frame the mod asks
 * {@link #find} where the thing would land under the pointer, shows it with
 * {@link xyz.volcanobay.empiric.api.part.client.ThingGhost}, and on release moves it with {@link ThingMoves#request}.
 */
public final class ThingDrag {

    private ThingDrag() {
    }

    /**
     * Where a dragged thing would land.
     *
     * @param fits Whether the place takes it now, so letting go would move it there
     */
    public record Target(ThingPlace place, boolean fits) {
    }

    /**
     * Finds where the thing would land along a ray. That is an empty slot or body point the ray aims at, or else a spot
     * in the grid on the block face it hits. A thing whose type is a registered block lands as a block there instead.
     * Works on either side.
     *
     * @param from In world coordinates
     * @param turn Degrees the thing is turned about y, for the grid
     * @return Where it would land, or null if the ray aims at neither
     */
    public static @Nullable Target find(Player player, Thing thing, Vec3 from, Vec3 to, float turn) {
        Level level = player.level();
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        boolean blocked = hit.getType() == HitResult.Type.BLOCK;
        ThingTarget aimed = ThingAim.pick(level, from, to);
        if (aimed != null && aimed.thing() == null && (!blocked || holdsThings(level, hit) || !ThingAim.isBehind(hit, from, aimed.distance()))) {
            ThingPlace place = ThingUse.placeFor(aimed, thing.type());
            if (place != null) {
                return new Target(place, Things.canMove(thing, place, Things.RemoveReason.PLAYER));
            }
        }
        if (!blocked) {
            return null;
        }
        if (BlockThings.blockOf(thing.type()) != null) {
            BlockPos hitPos = hit.getBlockPos();
            BlockPos at = level.getBlockState(hitPos).canBeReplaced() ? hitPos : hitPos.relative(hit.getDirection());
            ThingPlace.AsBlock block = new ThingPlace.AsBlock(level, at);
            return new Target(block, Things.canMove(thing, block, Things.RemoveReason.PLAYER));
        }
        Placement.Result result = Placement.find(level, thing.type(), hit, player.getDirection(), turn);
        Spot spot = result.ok() ? result.spot() : result.wanted();
        if (spot == null) {
            return null;
        }
        ThingPlace place = new ThingPlace.InGrid(level, spot);
        return new Target(place, result.ok() && Things.canMove(thing, place, Things.RemoveReason.PLAYER));
    }

    // Slots of parts and block things lie inside their own block's hit, so that hit doesn't hide them
    private static boolean holdsThings(Level level, BlockHitResult hit) {
        return BlockThings.root(level, hit.getBlockPos()) != null || Parts.isPart(level, hit);
    }
}
