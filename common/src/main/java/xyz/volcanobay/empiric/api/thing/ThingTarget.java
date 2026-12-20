package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.part.OrientedBox;

/**
 * What {@link ThingAim#pick} found along a ray. If {@code thing} is not null, a thing was hit. Otherwise
 * {@code slot} names an empty slot of {@code owner}, or the free room of a bay or surface, or an empty body point of
 * {@code entity} when there is no owner.
 *
 * @param owner    The thing the target is in, which is the parent of {@code thing}. Null for a thing on a body point,
 *                 whose {@code slot} is the point, and for an empty body point
 * @param entity   The entity whose body holds the target, or null if it is in a part
 * @param box      In the pixels of {@code block}
 * @param distance In blocks from the start of the ray
 * @param block    The block whose pixels {@code box} and {@code hit} are in
 * @param hit      Where the ray met the box, in the pixels of {@code block}
 */
public record ThingTarget(@Nullable Thing owner, @Nullable Thing thing, @Nullable String slot, OrientedBox box, double distance, BlockPos block, Vec3 hit, @Nullable Entity entity) {
}
