package xyz.volcanobay.empiric.api.studio.preview;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.List;

/**
 * A shape Preview can show and edit for a {@link Gizmo}, such as a point or a box. Register one with
 * {@link GizmoKinds#register}.
 */
public interface GizmoKind {

    /**
     * The outline colour as ARGB, used when the {@link Gizmo} gives none.
     */
    int defaultColor();

    /**
     * Makes the item for a value in the prototype. The item's edit has to write the value back in the same shape, and
     * has to work when the value isn't in the document yet. For that, give the edit a {@link Seed} made from the value.
     *
     * @param path  where the value is in the document
     * @param name  the name shown when the item is picked
     * @param value the value as the prototype gives it, filled in from the defaults, or null when there is none
     * @param color the outline colour as ARGB
     * @return the item, or null to show nothing for this value
     */
    @Nullable PreviewItem item(List<String> path, String name, @Nullable DataNode value, int color);
}
