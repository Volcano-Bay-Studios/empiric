package xyz.volcanobay.empiric.api.model;

import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

/**
 * A group of a model that can be posed, such as a Blockbench group. Nested groups are named by their path, like
 * {@code door/handle}.
 *
 * @param path     the group names from the outermost one, joined with {@code /}
 * @param parent   the path of the group it is nested in, or null for a top level group
 * @param pivot    what it turns and scales about, in model pixels
 * @param rotation its rest rotation in degrees, turned about the pivot in the order of {@link GroupTransform}
 * @param bounds   the box around its own elements, not its children's, in model pixels. Empty at the origin if it has none
 */
public record ModelGroup(String path, @Nullable String parent, Vector3fc pivot, Vector3fc rotation, AABB bounds) {
}
