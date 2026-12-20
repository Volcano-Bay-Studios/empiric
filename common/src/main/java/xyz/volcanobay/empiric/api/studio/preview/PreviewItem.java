package xyz.volcanobay.empiric.api.studio.preview;

import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Something Studio's Preview outlines and lets you pick and edit, with its path in the document and its box in its own
 * frame.
 *
 * @param path  where its entry is in the document
 * @param name  the name shown when it is picked
 * @param frame from the box's frame to the part's pixels
 * @param box   the outline, in the box's frame
 * @param color the outline colour as ARGB
 * @param edit  how the Preview's tools change its entry
 * @param pivot the point it turns about in the box's frame, or null to use the frame's origin
 */
public record PreviewItem(List<String> path, String name, Matrix4f frame, AABB box, int color, PreviewEdit edit, @Nullable Vector3f pivot) {
}
