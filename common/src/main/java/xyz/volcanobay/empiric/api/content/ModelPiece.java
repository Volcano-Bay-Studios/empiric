package xyz.volcanobay.empiric.api.content;

import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.model.EmpiricModel;
import xyz.volcanobay.empiric.api.model.EmpiricModels;
import xyz.volcanobay.empiric.api.model.GroupTransform;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

/**
 * One model of a prototype's {@code host.models}, which are stitched together into what the part or block looks like.
 * Everything is in the pixels of the part or block it is drawn in, and degrees. The model is scaled and turned about
 * the pivot, and then moved by the offset. The turn is a yaw, pitch and roll like the frames of slots and holds.
 */
@SelfSpec
public class ModelPiece {

    /**
     * What a pose or a state names this piece by. Pieces of a host need different ids.
     */
    @Data
    public String id = "";
    /**
     * The id of the model to draw.
     */
    @Data
    public String model = "";
    /**
     * A group path of the model, so that only it and the groups nested in it are drawn. Empty draws the whole model.
     */
    @Data
    public String group = "";
    @Data
    public Vector3f offset = new Vector3f();
    /**
     * Degrees about the pivot, applied as in {@link Frames#rotate}.
     */
    @Data
    public float yaw;
    @Data
    public float pitch;
    @Data
    public float roll;
    @Data
    public Vector3f pivot = new Vector3f();
    @Data
    public Vector3f scale = new Vector3f(1, 1, 1);

    private transient EmpiricModel resolved;

    /**
     * @return The registered model the piece draws
     */
    public EmpiricModel empiricModel() {
        if (resolved == null) {
            resolved = EmpiricModels.register(ResourceLocation.parse(model));
        }
        return resolved;
    }

    /**
     * @return Where the piece rests, without any pose
     */
    public GroupTransform transform() {
        Vector3f euler = Frames.euler(yaw, pitch, roll);
        return new GroupTransform(offset, euler, scale);
    }
}
