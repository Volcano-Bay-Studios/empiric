package xyz.volcanobay.empiric.api.part.module;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.data.Extensions;
import xyz.volcanobay.empiric.api.thing.BodyAnchors;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * One slot of a part. Positions are in pixels in the owner's own unrotated frame.
 */
@SelfSpec
public class SlotSpec {

    /**
     * The extension keys slots can carry under {@code extra}.
     */
    public static final Extensions EXTENSIONS = new Extensions("slot", Set.of());

    @Data
    public String id = "";
    @Data
    public SlotKind kind = SlotKind.SOCKET;
    /**
     * A socket's origin, or a bay's or surface's minimum corner.
     */
    @Data
    public float x;
    @Data
    public float y;
    @Data
    public float z;
    /**
     * The size of a bay or surface. Sockets ignore it.
     */
    @Data
    public float width;
    @Data
    public float height;
    @Data
    public float depth;
    /**
     * The turn of the slot's frame in degrees. A socket turns its child by it. A bay or surface keeps its box
     * unrotated and ignores it, except on an entity, where it turns the frame.
     */
    @Data
    public float yaw;
    /**
     * The tilt of the slot's frame in degrees, where positive tilts its +z up. It is applied after the yaw and follows
     * the same rules as it.
     */
    @Data
    public float pitch;
    /**
     * The roll of the slot's frame around its +z in degrees, applied after the pitch and following the same rules as
     * the yaw.
     */
    @Data
    public float roll;
    /**
     * Part type ids, attachment ids of the child's part, or {@code #namespace:path} item tags matched against the
     * child's stack. Empty accepts anything.
     */
    @Data
    public List<String> accepts = new ArrayList<>();
    @Data
    public HoldMode hold = HoldMode.FRICTION;
    /**
     * The most children it holds, where 0 means no limit.
     */
    @Data
    public int capacity = 1;
    /**
     * Holds up to {@code capacity} children as a stack. Only the last one put in is drawn, aimed at or taken out. The
     * others are kept, saved and synced.
     */
    @Data
    public boolean stack;
    /**
     * The id of a part item a new thing starts with in this slot, or empty for none. It is put in at the pose with no
     * offset, and a part that isn't an item or doesn't fit is skipped with a warning.
     */
    @Data
    public String fill = "";
    /**
     * Above 0 makes the slot a rack column of units this tall.
     */
    @Data(id = "unit_height")
    public float unitHeight;
    /**
     * Things in a hidden slot aren't drawn, and players can't aim at the slot or see its outline. Code can still move
     * things in and out.
     */
    @Data
    public boolean hidden;
    /**
     * The id of the body anchor an entity's slot moves with, from {@link BodyAnchors}. Ignored on parts.
     */
    @Data
    public String anchor = BodyAnchors.BODY;
    /**
     * An attachment id. While this slot is empty it reaches for that attachment on a thing held in a hand or another
     * slot of the same entity, for example an off hand reaching for {@code foregrip}.
     */
    @Data
    public String reach = "";
    /**
     * Data for mods, under keys registered with {@link #EXTENSIONS}. Studio shows registered keys as fields.
     */
    @Data
    public SlotExtras extra = new SlotExtras(DataNode.object());

    /**
     * Reads the extension registered for the class with {@link #EXTENSIONS}.
     *
     * @return The value, or null if the slot doesn't have the key, it couldn't be read, or no extension has the class
     */
    public <T> @Nullable T extra(Class<T> type) {
        return extra.get(type);
    }

    /**
     * A socket for parts made in code, holding one child by friction.
     *
     * @param accepts Part ids or {@code #}item tags. None accepts any part
     */
    public static SlotSpec socket(String id, float x, float y, float z, String... accepts) {
        SlotSpec spec = new SlotSpec();
        spec.id = id;
        spec.kind = SlotKind.SOCKET;
        spec.x = x;
        spec.y = y;
        spec.z = z;
        spec.accepts = new ArrayList<>(List.of(accepts));
        return spec;
    }

    /**
     * Copies every slot field into another spec, with its own list of accepted ids.
     *
     * @return The target
     */
    public <T extends SlotSpec> T copyTo(T target) {
        EmpiricCore.specs().spec(SlotSpec.class).copyInto(this, target);
        return target;
    }

    /**
     * Sets how it holds its children.
     *
     * @return This spec
     */
    public SlotSpec hold(HoldMode hold) {
        this.hold = hold;
        return this;
    }
}
