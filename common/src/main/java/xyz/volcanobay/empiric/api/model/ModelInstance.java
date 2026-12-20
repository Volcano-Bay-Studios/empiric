package xyz.volcanobay.empiric.api.model;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3fc;
import org.joml.Matrix4fc;
import org.joml.Vector3dc;

/**
 * A model, or a part of one, being queued or drawn. Listeners get the same object for every call, so it is only
 * valid until {@link ModelInstanceListener#queued} returns. Copy what you keep, the matrices included, since they
 * are the caller's own and change afterwards.
 */
public interface ModelInstance {

    ResourceLocation model();

    /**
     * The part that was queued, or null for the whole model. When the instance was queued with a {@link ModelPose} this is
     * the path of one group, and {@link #groupOnly()} is true.
     */
    @Nullable
    String part();

    /**
     * Whether the instance covers only the faces of the group named by {@link #part()}, without the groups nested in it.
     * Queuing with a {@link ModelPose} calls the listener once for each group that has faces, each with that group's
     * pose already carried through its parents.
     */
    boolean groupOnly();

    /**
     * Takes model space (blocks, see {@link GeometryFace#positions()}) to the space of the draw. See {@link #world()}.
     */
    Matrix4fc pose();

    Matrix3fc normal();

    /**
     * The pose the caller gave for moving groups, or null if there was none. {@link #pose()} already includes it.
     */
    @Nullable
    ModelPose modelPose();

    int tint();

    int light();

    int overlay();

    RenderOrder order();

    /**
     * True if the model is drawn at once instead of queued for the level's draw stages.
     */
    boolean drawnNow();

    /**
     * True for models in the level. For these {@link #pose()} is relative to the camera. It is the world position minus
     * {@link #camera()} on each axis, with world axes and no view rotation, so a world point is
     * {@code pose * point + camera}. False for scenes that aren't the world, such as the Studio preview, where the pose is
     * in the scene's own space. Shadow code should ignore those.
     */
    boolean world();

    /**
     * The camera's world position when the instance was queued.
     */
    Vector3dc camera();

    /**
     * Who is drawing, as set by {@link ModelRenderContext#push}, or null if nobody said. Empiric sets the oct block entity
     * for oct block renderers.
     */
    @Nullable
    Object owner();
}
