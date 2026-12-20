package xyz.volcanobay.empiric.api.studio.preview;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.thing.ThingAttachments;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

/**
 * The edits of Empiric's own Preview items.
 */
public final class PreviewEdits {

    /**
     * A collision shape, an {@code [x1, y1, z1, x2, y2, z2]} array.
     */
    public static final PreviewEdit SHAPE = PreviewEdit.builder()
            .move(Move.wholeBox())
            .resize(Resize.box6())
            .centreOnBox()
            .build();

    /**
     * A hitbox with {@code from}, {@code to}, {@code offset}, a pivot and yaw, pitch and roll.
     */
    public static final PreviewEdit HITBOX = PreviewEdit.builder()
            .move(Move.vector("offset"))
            .turns(Turns.YAW_PITCH_ROLL)
            .resize(Resize.fromTo())
            .pivot(Pivot.vectorOrMiddle("pivot"))
            .centreOnBox()
            .build();

    /**
     * A socket slot, a point with a direction.
     */
    public static final PreviewEdit SOCKET = PreviewEdit.builder()
            .move(Move.keys("x", "y", "z"))
            .turns(Turns.YAW_PITCH_ROLL)
            .aims()
            .build();

    /**
     * A bay slot, a box from its corner.
     */
    public static final PreviewEdit BAY = PreviewEdit.builder()
            .move(Move.keys("x", "y", "z"))
            .resize(Resize.corner())
            .build();

    public static final PreviewEdit PORT = PreviewEdit.builder()
            .move(Move.keys("x", "y", "z"))
            .turns(Turns.YAW_PITCH_ROLL)
            .resize(Resize.scalar("size", 0.5f))
            .aims()
            .build();

    public static final PreviewEdit CONTROL = PreviewEdit.builder()
            .move(Move.keys("x", "y", "z"))
            .turns(Turns.YAW_PITCH_ROLL)
            .resize(Resize.centred())
            .build();

    public static final PreviewEdit BODY_POINT = PreviewEdit.builder()
            .move(Move.keys("x", "y", "z"))
            .turns(Turns.YAW_PITCH_ROLL)
            .aims()
            .build();

    /**
     * A model piece with {@code offset}, {@code scale}, {@code pivot} and yaw, pitch and roll.
     */
    public static final PreviewEdit PIECE = PreviewEdit.builder()
            .move(Move.vector("offset"))
            .turns(Turns.YAW_PITCH_ROLL)
            .resize(Resize.scale())
            .pivot(Pivot.vector("pivot"))
            .build();

    /**
     * A model group's pose in a model state, with {@code offset}, yaw, pitch and roll.
     */
    public static final PreviewEdit GROUP = PreviewEdit.builder()
            .move(Move.vector("offset"))
            .turns(Turns.YAW_PITCH_ROLL)
            .seed(Seed.object())
            .build();

    /**
     * The held attachment, which is where a hand closes on the part. The first edit writes the attachment with the
     * grip the part has now.
     */
    public static final PreviewEdit HELD = PreviewEdit.builder()
            .move(Move.keys("x", "y", "z"))
            .turns(Turns.YAW_PITCH_ROLL)
            .seed((item, tool, type, entry) -> {
                Matrix4f frame = ThingAttachments.heldFrame(type);
                Vector3f grip = frame.getTranslation(new Vector3f());
                Vector3f angles = Frames.angles(frame);
                DataNode seed = DataNode.object();
                seed.put("id", DataNode.of(ThingAttachments.HELD));
                seed.put("x", PreviewValues.clean(grip.x));
                seed.put("y", PreviewValues.clean(grip.y));
                seed.put("z", PreviewValues.clean(grip.z));
                putAngle(seed, "yaw", angles.x);
                putAngle(seed, "pitch", angles.y);
                putAngle(seed, "roll", angles.z);
                return seed;
            })
            .aims()
            .build();

    /**
     * A named point of the points type module. The first rotate of a point that aims out from the middle writes its
     * direction.
     */
    public static final PreviewEdit POINT = PreviewEdit.builder()
            .move(Move.keys("x", "y", "z"))
            .turns(Turns.YAW_PITCH_ROLL)
            .seed(Seed.pointAim())
            .aims()
            .build();

    /**
     * A point shaped as a plane or a box, which also resizes about its middle.
     */
    public static final PreviewEdit SHAPED_POINT = PreviewEdit.builder()
            .move(Move.keys("x", "y", "z"))
            .turns(Turns.YAW_PITCH_ROLL)
            .resize(Resize.centred())
            .seed(Seed.pointAim())
            .aims()
            .build();

    /**
     * The part's own box, a size array of 1 to 16 pixels. Picked only when nothing else is hit.
     */
    public static final PreviewEdit PART = PreviewEdit.builder()
            .resize(Resize.wholeSize(1, 16))
            .seed(Seed.array(type -> new Vector3f(type.width(), type.height(), type.depth())))
            .fallback()
            .build();

    private PreviewEdits() {
    }

    private static void putAngle(DataNode seed, String key, float angle) {
        if (Math.abs(angle) > 0.005f) {
            seed.put(key, PreviewValues.clean(angle));
        }
    }
}
