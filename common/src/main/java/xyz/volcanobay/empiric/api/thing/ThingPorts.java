package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PortSpec;
import xyz.volcanobay.empiric.api.part.module.Ports;

import java.util.List;

/**
 * Where the ports of things are, which are the places wires and pipes attach.
 */
public final class ThingPorts {

    private ThingPorts() {
    }

    /**
     * @return The ports of the type, or an empty list if it has none
     */
    public static List<PortSpec> all(PartType type) {
        Ports ports = PartModules.PORTS.get(type);
        return ports == null ? List.of() : ports.ports;
    }

    /**
     * @return The port of the type with the id, or null if there is none
     */
    public static @Nullable PortSpec get(PartType type, String id) {
        Ports ports = PartModules.PORTS.get(type);
        return ports == null ? null : ports.get(id);
    }

    /**
     * @return A new matrix from the port's frame to the pixels of the thing it is on. A wire or pipe end leaves along
     * the frame's +z.
     */
    public static Matrix4f frame(PortSpec port) {
        return Frames.rotate(new Matrix4f().translate(port.x, port.y, port.z), port.yaw, port.pitch, port.roll);
    }

    /**
     * @return A new matrix from the port's frame to world coordinates in blocks, in doubles so it stays exact far from
     * the origin, or null if the thing's type has no such port or the thing isn't in the world
     */
    public static @Nullable Matrix4d toWorld(Thing thing, String port) {
        PortSpec spec = get(thing.type(), port);
        if (spec == null) {
            return null;
        }
        ThingRoot root = thing.root();
        if (root == null) {
            return null;
        }
        BlockPos anchor = root.anchor();
        Matrix4f local = thing.toRootPixels().mul(frame(spec));
        return new Matrix4d().translation(anchor.getX(), anchor.getY(), anchor.getZ()).scale(1 / 16.0).mul(new Matrix4d(local));
    }
}
