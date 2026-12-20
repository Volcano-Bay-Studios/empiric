package xyz.volcanobay.empiric.api.studio.preview;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

/**
 * How the Preview's move, rotate, resize and pivot tools change the document entry of a {@link PreviewItem}. Build one
 * from primitives with {@link #builder()}, or use one of the {@link PreviewEdits}. Every position and amount is in the
 * part's pixels, and angles are in degrees.
 */
public interface PreviewEdit {

    /**
     * The Preview's gizmo tools.
     */
    enum Tool {
        MOVE("Move"), ROTATE("Rotate"), RESIZE("Resize"), PIVOT("Pivot");

        public final String title;

        Tool(String title) {
            this.title = title;
        }
    }

    /**
     * Starts an edit made of primitives. With nothing set it supports no tool.
     */
    static PreviewEditBuilder builder() {
        return new PreviewEditBuilder();
    }

    /**
     * Whether the item can be changed with the tool.
     */
    boolean supports(Tool tool);

    /**
     * The turns the rotate tool offers, outermost first. Empty when the item can't be rotated.
     */
    Turns turns();

    /**
     * Where the item's handles centre, in the part's pixels.
     *
     * @param entry the item's entry as the game sees it, or null when it has none
     */
    Vector3f centre(PreviewItem item, @Nullable DataNode entry);

    /**
     * The value to make the entry from before a drag starts, or null to leave the entry as it is. An object seed only
     * fills keys the entry lacks. See {@link xyz.volcanobay.empiric.client.studio.StudioDocument#ownCopy}.
     *
     * @param type  the part type the Preview shows
     * @param entry the item's entry as the game sees it, or null when it has none
     */
    @Nullable DataNode seed(PreviewItem item, Tool tool, PartType type, @Nullable DataNode entry);

    /**
     * The entry after dragging a handle by an amount. Always starts from the entry as it was when the drag began, so
     * snapping never drifts. The start is not changed.
     *
     * @param handle the axis for move and pivot, the turn for rotate, and the face for resize (axis times two, plus one
     *               for the maximum side)
     * @param amount pixels along the handle, or degrees for rotate
     */
    DataNode apply(PreviewItem item, DataNode start, Tool tool, int handle, float amount);

    /**
     * Whether the item points somewhere, so the Preview draws its direction.
     */
    default boolean aims() {
        return false;
    }

    /**
     * Whether a click picks the item only when it hits nothing else, as for the part's own box.
     */
    default boolean fallback() {
        return false;
    }
}
