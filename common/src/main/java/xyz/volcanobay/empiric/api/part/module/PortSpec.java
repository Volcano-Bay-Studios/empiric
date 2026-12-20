package xyz.volcanobay.empiric.api.part.module;

import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * A named place on a thing where a wire or pipe end sits. The port's frame is at x, y, z in pixels, turned by yaw,
 * tilted by pitch and rolled, and a wire or pipe end leaves along its +z. A mount also holds its child as a socket in
 * the same frame, so the child turns and tilts with the port.
 */
@SelfSpec
public class PortSpec extends SlotSpec {

    /**
     * The open kind id of what connects here, such as ssmc:power, which Empiric doesn't read.
     */
    @Data
    public String type = "";
    /**
     * Whether it also holds one thing as a socket slot with its id.
     */
    @Data
    public boolean mount;
    /**
     * The side in pixels of the cube it is aimed at by.
     */
    @Data
    public float size = 2;

    /**
     * A port for code that holds nothing.
     */
    public static PortSpec of(String id, String type, float x, float y, float z, float yaw, float pitch) {
        PortSpec port = new PortSpec();
        port.id = id;
        port.type = type;
        port.x = x;
        port.y = y;
        port.z = z;
        port.yaw = yaw;
        port.pitch = pitch;
        return port;
    }

    /**
     * A port for code that also holds one child as a socket.
     *
     * @param accepts Part ids or {@code #}item tags, where none accepts any part
     */
    public static PortSpec mount(String id, String type, float x, float y, float z, float yaw, String... accepts) {
        PortSpec port = of(id, type, x, y, z, yaw, 0);
        port.mount = true;
        port.kind = SlotKind.SOCKET;
        port.capacity = 1;
        port.accepts = new ArrayList<>(List.of(accepts));
        return port;
    }
}
