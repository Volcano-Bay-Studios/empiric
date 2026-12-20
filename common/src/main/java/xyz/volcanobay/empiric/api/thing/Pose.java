package xyz.volcanobay.empiric.api.thing;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Where a thing sits in the frame of the slot it is in, in pixels. The values are copied on creation, so a pose can't
 * be changed afterwards.
 */
public record Pose(Vector3fc position, Quaternionfc rotation) {

    public static final Pose IDENTITY = new Pose(new Vector3f(), new Quaternionf());

    public Pose {
        position = new Vector3f(position);
        rotation = new Quaternionf(rotation);
    }

    /**
     * @param yawDegrees The turn about the vertical axis
     */
    public static Pose of(float x, float y, float z, float yawDegrees) {
        return new Pose(new Vector3f(x, y, z), new Quaternionf().rotationY((float) Math.toRadians(yawDegrees)));
    }

    /**
     * @return A new matrix from the thing's own pixels to the slot's
     */
    public Matrix4f matrix() {
        return new Matrix4f().translation(position).rotate(rotation);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag at = new ListTag();
        at.add(FloatTag.valueOf(position.x()));
        at.add(FloatTag.valueOf(position.y()));
        at.add(FloatTag.valueOf(position.z()));
        tag.put("position", at);
        ListTag turn = new ListTag();
        turn.add(FloatTag.valueOf(rotation.x()));
        turn.add(FloatTag.valueOf(rotation.y()));
        turn.add(FloatTag.valueOf(rotation.z()));
        turn.add(FloatTag.valueOf(rotation.w()));
        tag.put("rotation", turn);
        return tag;
    }

    public static Pose load(CompoundTag tag) {
        ListTag at = tag.getList("position", Tag.TAG_FLOAT);
        ListTag turn = tag.getList("rotation", Tag.TAG_FLOAT);
        if (at.size() < 3 || turn.size() < 4) {
            return IDENTITY;
        }
        return new Pose(new Vector3f(at.getFloat(0), at.getFloat(1), at.getFloat(2)),
                new Quaternionf(turn.getFloat(0), turn.getFloat(1), turn.getFloat(2), turn.getFloat(3)));
    }
}
