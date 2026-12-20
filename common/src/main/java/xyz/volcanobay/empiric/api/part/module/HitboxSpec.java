package xyz.volcanobay.empiric.api.part.module;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.part.Hitbox;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * One box of a part's {@link Hitboxes} as data. The box goes from one corner to the other in the part's pixels, then
 * turns about the pivot by the yaw, pitch and roll in degrees, with the same signs as a slot's frame, and then moves by
 * the offset.
 */
@SelfSpec
public class HitboxSpec {

    @Data
    public Vector3f from = new Vector3f();
    @Data
    public Vector3f to = new Vector3f();
    /**
     * The point it turns about, as three numbers. Empty turns it about its own centre.
     */
    @Data
    public List<Float> pivot = new ArrayList<>();
    /**
     * How far the turned box moves, in pixels.
     */
    @Data
    public Vector3f offset = new Vector3f();
    @Data
    public float yaw;
    @Data
    public float pitch;
    @Data
    public float roll;

    /**
     * @return The box this describes
     */
    public Hitbox build() {
        AABB box = new AABB(from.x, from.y, from.z, to.x, to.y, to.z);
        Vector3f center = new Vector3f((float) box.getCenter().x, (float) box.getCenter().y, (float) box.getCenter().z);
        if (pivot.size() >= 3) {
            center.set(pivot.get(0), pivot.get(1), pivot.get(2));
        }
        Matrix4f transform = Frames.rotate(new Matrix4f().translate(offset).translate(center), yaw, pitch, roll)
                .translate(-center.x, -center.y, -center.z);
        return new Hitbox(box, transform);
    }

    /**
     * @return The data form of the box, which builds one with the same transform. Scale in the transform is lost, so
     * the box only matches for transforms made of a rotation and a move.
     */
    public static HitboxSpec of(Hitbox hitbox) {
        HitboxSpec spec = new HitboxSpec();
        AABB box = hitbox.box();
        spec.from.set((float) box.minX, (float) box.minY, (float) box.minZ);
        spec.to.set((float) box.maxX, (float) box.maxY, (float) box.maxZ);
        spec.pivot = new ArrayList<>(List.of(0f, 0f, 0f));
        Matrix4fc transform = hitbox.transform();
        transform.getTranslation(spec.offset);
        Matrix3f turn = transform.get3x3(new Matrix3f());
        float sinPitch = Math.max(-1, Math.min(1, -turn.m21()));
        double pitchAngle = Math.asin(sinPitch);
        double yawAngle;
        double rollAngle;
        if (Math.abs(sinPitch) < 0.99999f) {
            yawAngle = Math.atan2(turn.m20(), turn.m22());
            rollAngle = Math.atan2(turn.m01(), turn.m11());
        } else {
            yawAngle = Math.atan2(-turn.m02(), turn.m00());
            rollAngle = 0;
        }
        spec.yaw = (float) Math.toDegrees(yawAngle);
        spec.pitch = (float) -Math.toDegrees(pitchAngle);
        spec.roll = (float) Math.toDegrees(rollAngle);
        return spec;
    }
}
