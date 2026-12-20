package xyz.volcanobay.empiric.api.studio.preview;

import org.joml.Vector3f;
import org.joml.Vector3fc;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.List;

/**
 * The angles the rotate tool turns, outermost first as the item's frame applies them. Each angle is in degrees and is
 * kept within -180 to 180.
 */
public final class Turns {

    /**
     * One angle the rotate tool turns.
     *
     * @param key  the entry key holding the angle
     * @param axis the axis it turns about, a unit x, y or z vector
     * @param sign 1, or -1 when a positive angle turns the other way about the axis
     */
    public record Turn(String key, Vector3fc axis, float sign) {
    }

    private static final Vector3fc X = new Vector3f(1, 0, 0);
    private static final Vector3fc Y = new Vector3f(0, 1, 0);
    private static final Vector3fc Z = new Vector3f(0, 0, 1);

    /**
     * No turns, for items that can't be rotated.
     */
    public static final Turns NONE = new Turns(List.of());

    /**
     * {@code yaw}, {@code pitch} and {@code roll} keys, turning about y, x (with pitch up as positive) and z.
     */
    public static final Turns YAW_PITCH_ROLL = new Turns(List.of(new Turn("yaw", Y, 1), new Turn("pitch", X, -1), new Turn("roll", Z, 1)));

    private final List<Turn> turns;

    private Turns(List<Turn> turns) {
        this.turns = turns;
    }

    public List<Turn> list() {
        return turns;
    }

    public boolean isEmpty() {
        return turns.isEmpty();
    }

    /**
     * The current angle of a turn in the entry, 0 when it has none.
     */
    public float angle(DataNode entry, int turn) {
        Turn each = turns.get(turn);
        return PreviewValues.number(entry, each.key, -1);
    }

    /**
     * Turns the entry by an amount and returns it. The entry is changed.
     */
    public DataNode apply(DataNode entry, int turn, float amount) {
        Turn each = turns.get(turn);
        entry.put(each.key, PreviewValues.clean(PreviewValues.wrapDegrees(PreviewValues.number(entry, each.key, -1) + each.sign * amount)));
        return entry;
    }
}
