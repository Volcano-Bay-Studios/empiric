package xyz.volcanobay.empiric.client.studio.preview;

import net.minecraft.world.phys.AABB;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdit;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.studio.preview.PreviewValues;
import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Keys;

/**
 * Picks items, drags the selected item's handles and moves the camera of a Preview.
 */
public final class PreviewGestures {

    private enum Drag {
        NONE, ORBIT, PAN, HANDLE
    }

    private final PreviewSceneBuilder scene;
    private PreviewEdit.Tool tool = PreviewEdit.Tool.MOVE;
    private Drag drag = Drag.NONE;
    private PreviewGizmo.Handle handle;
    private PreviewGizmo.Handle hovered;
    private DataNode dragStartEntry;
    private StudioDocument gestureDocument;
    private boolean dragChanged;
    private boolean dragRebuild;
    private float dragStart;

    public PreviewGestures(PreviewSceneBuilder scene) {
        this.scene = scene;
    }

    public PreviewEdit.Tool tool() {
        return tool;
    }

    public void tool(PreviewEdit.Tool chosen) {
        tool = chosen;
    }

    /**
     * Whether a handle is being dragged.
     */
    public boolean editing() {
        return drag == Drag.HANDLE;
    }

    /**
     * Whether the drag changed the document since this was last asked, so the scene has to be built again.
     */
    public boolean takeRebuild() {
        boolean rebuild = dragRebuild;
        dragRebuild = false;
        return rebuild;
    }

    PreviewGizmo.Handle handle() {
        return handle;
    }

    PreviewGizmo.Handle hovered() {
        return hovered;
    }

    public void hover(double x, double y, int width, int height) {
        hovered = null;
        PreviewItem item = scene.selectedItem();
        if (drag != Drag.NONE || scene.type() == null || item == null || !scene.document().writable() || !item.edit().supports(tool)) {
            return;
        }
        hovered = handleAt(item, scene.camera().ray(x, y, width, height));
    }

    public void clearHover() {
        hovered = null;
    }

    public boolean pointerDown(double x, double y, int button, int width, int height) {
        if (scene.type() == null) {
            return false;
        }
        PreviewGizmo.Ray ray = scene.camera().ray(x, y, width, height);
        if (button == Keys.LEFT_BUTTON) {
            PreviewItem item = scene.selectedItem();
            if (item != null && scene.document().writable() && item.edit().supports(tool)) {
                PreviewGizmo.Handle hit = handleAt(item, ray);
                if (hit != null) {
                    beginEdit(item, hit, ray);
                    return true;
                }
            }
            PreviewItem picked = pick(ray);
            if (picked != null) {
                scene.select(picked.path());
                return true;
            }
            drag = Drag.ORBIT;
            return true;
        }
        drag = Drag.PAN;
        return true;
    }

    public void pointerDrag(double x, double y, double dx, double dy, int width, int height, int modifiers) {
        switch (drag) {
            case ORBIT -> scene.camera().orbit(dx, dy);
            case PAN -> scene.camera().pan(dx, dy);
            case HANDLE -> continueEdit(scene.camera().ray(x, y, width, height), modifiers);
            default -> {
            }
        }
    }

    public void pointerUp() {
        if (drag == Drag.HANDLE) {
            endGesture();
            scene.rebuild();
        }
        drag = Drag.NONE;
        handle = null;
    }

    public void scroll(double amount) {
        scene.camera().zoom(amount);
    }

    /**
     * Ends any drag, keeping what it changed.
     */
    public void endGesture() {
        if (gestureDocument != null) {
            gestureDocument.endGesture(dragChanged);
            gestureDocument = null;
        }
        drag = Drag.NONE;
        handle = null;
        dragRebuild = false;
    }

    private PreviewItem pick(PreviewGizmo.Ray ray) {
        PreviewItem best = null;
        PreviewItem fallbackHit = null;
        double bestDistance = Double.MAX_VALUE;
        Vector2f span = new Vector2f();
        for (PreviewItem item : scene.items()) {
            Matrix4f inverse = new Matrix4f(item.frame()).invert();
            Vector3f from = inverse.transformPosition(ray.origin(), new Vector3f());
            Vector3f along = inverse.transformDirection(ray.direction(), new Vector3f());
            AABB box = item.box().inflate(0.3);
            boolean hit = Intersectionf.intersectRayAab(from.x, from.y, from.z, along.x, along.y, along.z,
                    (float) box.minX, (float) box.minY, (float) box.minZ, (float) box.maxX, (float) box.maxY, (float) box.maxZ, span) && span.y >= 0;
            if (item.edit().fallback()) {
                fallbackHit = hit ? item : fallbackHit;
                continue;
            }
            // Small things win over the boxes around them, so a slot inside a shape can still be picked
            double distance = hit ? Math.max(0, span.x) * along.length() + item.box().getSize() * 0.01 : Double.MAX_VALUE;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = item;
            }
        }
        return best != null ? best : fallbackHit;
    }

    private PreviewGizmo.Handle handleAt(PreviewItem item, PreviewGizmo.Ray ray) {
        PreviewGizmo.Handle best = null;
        double bestDistance = PreviewGizmo.GRAB;
        Vector3f eye = PreviewGizmo.eye(scene.camera());
        for (PreviewGizmo.Handle each : PreviewGizmo.handles(item, scene.document().effective(item.path()), tool)) {
            double distance = PreviewGizmo.distance(each, ray, eye);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = each;
            }
        }
        return best;
    }

    private void beginEdit(PreviewItem item, PreviewGizmo.Handle hit, PreviewGizmo.Ray ray) {
        StudioDocument document = scene.document();
        document.beginGesture();
        gestureDocument = document;
        dragChanged = false;
        DataNode seed = item.edit().seed(item, tool, scene.type(), document.effective(item.path()));
        DataNode entry = document.ownCopy(item.path(), seed);
        if (entry == null) {
            endGesture();
            return;
        }
        drag = Drag.HANDLE;
        handle = hit;
        dragStartEntry = entry.copy();
        dragStart = measure(ray);
    }

    private float measure(PreviewGizmo.Ray ray) {
        if (handle.shape() == PreviewGizmo.Shape.RING) {
            float angle = PreviewGizmo.angle(ray, handle);
            return Float.isNaN(angle) ? dragStart : angle;
        }
        return PreviewGizmo.along(ray, handle.from(), handle.axis());
    }

    private void continueEdit(PreviewGizmo.Ray ray, int modifiers) {
        PreviewItem item = scene.selectedItem();
        if (item == null || handle == null) {
            return;
        }
        boolean fine = Keys.shift(modifiers);
        boolean free = (modifiers & Keys.ALT) != 0;
        float amount = measure(ray) - dragStart;
        if (handle.shape() == PreviewGizmo.Shape.RING) {
            amount = PreviewGizmo.snapTurn(PreviewValues.wrapDegrees(amount), fine, free);
        } else {
            amount = PreviewGizmo.snapMove(amount, fine, free);
        }
        DataNode edited = item.edit().apply(item, dragStartEntry, tool, handle.index(), amount);
        dragChanged = !edited.equals(dragStartEntry);
        scene.document().set(item.path(), edited);
        dragRebuild = true;
    }
}
