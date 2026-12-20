package xyz.volcanobay.empiric.api.studio.preview;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

/**
 * Builds a {@link PreviewEdit} from primitives. A tool is supported when its primitive is set, and rotate when the turns
 * aren't empty. Handles centre on the item's pivot when it has one, then on the pivot primitive's centre, then on the
 * middle of the box if {@link #centreOnBox()} is set, and else on the frame's origin.
 */
public final class PreviewEditBuilder {

    private Move move;
    private Turns turns = Turns.NONE;
    private Resize resize;
    private Pivot pivot;
    private Seed seed = Seed.NONE;
    private boolean centreOnBox;
    private boolean aims;
    private boolean fallback;

    PreviewEditBuilder() {
    }

    public PreviewEditBuilder move(Move move) {
        this.move = move;
        return this;
    }

    public PreviewEditBuilder turns(Turns turns) {
        this.turns = turns;
        return this;
    }

    public PreviewEditBuilder resize(Resize resize) {
        this.resize = resize;
        return this;
    }

    public PreviewEditBuilder pivot(Pivot pivot) {
        this.pivot = pivot;
        return this;
    }

    public PreviewEditBuilder seed(Seed seed) {
        this.seed = seed;
        return this;
    }

    /**
     * Centres the handles on the middle of the item's box, for boxes with no origin of their own.
     */
    public PreviewEditBuilder centreOnBox() {
        this.centreOnBox = true;
        return this;
    }

    /**
     * See {@link PreviewEdit#aims()}.
     */
    public PreviewEditBuilder aims() {
        this.aims = true;
        return this;
    }

    /**
     * See {@link PreviewEdit#fallback()}.
     */
    public PreviewEditBuilder fallback() {
        this.fallback = true;
        return this;
    }

    public PreviewEdit build() {
        return new BuiltEdit(move, turns, resize, pivot, seed, centreOnBox, aims, fallback);
    }

    private record BuiltEdit(Move move, Turns turns, Resize resize, Pivot pivot, Seed seed, boolean centreOnBox, boolean aims, boolean fallback) implements PreviewEdit {

        @Override
        public boolean supports(Tool tool) {
            return switch (tool) {
                case MOVE -> move != null;
                case ROTATE -> !turns.isEmpty();
                case RESIZE -> resize != null;
                case PIVOT -> pivot != null;
            };
        }

        @Override
        public Vector3f centre(PreviewItem item, @Nullable DataNode entry) {
            if (item.pivot() != null) {
                return item.frame().transformPosition(item.pivot(), new Vector3f());
            }
            Vector3f local = pivot == null ? null : pivot.centre(item, entry);
            if (local == null && centreOnBox) {
                local = PreviewValues.middle(item.box());
            }
            if (local == null) {
                local = new Vector3f();
            }
            return item.frame().transformPosition(local, new Vector3f());
        }

        @Override
        public @Nullable DataNode seed(PreviewItem item, Tool tool, PartType type, @Nullable DataNode entry) {
            return seed.seed(item, tool, type, entry);
        }

        @Override
        public DataNode apply(PreviewItem item, DataNode start, Tool tool, int handle, float amount) {
            DataNode entry = start.copy();
            if (!supports(tool)) {
                return entry;
            }
            return switch (tool) {
                case MOVE -> move.apply(entry, handle, amount);
                case ROTATE -> turns.apply(entry, handle, amount);
                case RESIZE -> resize.apply(item, entry, handle, amount);
                case PIVOT -> pivot.apply(item, entry, handle, amount);
            };
        }
    }
}
