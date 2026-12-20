package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import xyz.volcanobay.empiric.api.part.OrientedBox;
import xyz.volcanobay.empiric.api.part.module.ControlSpec;

/**
 * A control a ray aims at.
 *
 * @param thing    The thing the control is on
 * @param control  The control
 * @param box      The box that was hit, in the pixels of the block
 * @param distance In blocks from the start of the ray
 * @param block    The block the box's pixels are relative to
 * @param hit      Where the ray hit the box, in the pixels of the block
 * @param at       Where the ray hit the box, in the pixels of the control's frame
 * @param entity   The entity the thing is on, or null if it is in the world's blocks
 */
public record ControlTarget(Thing thing, ControlSpec control, OrientedBox box, double distance, BlockPos block, Vec3 hit, Vector2f at, @Nullable Entity entity) {
}
