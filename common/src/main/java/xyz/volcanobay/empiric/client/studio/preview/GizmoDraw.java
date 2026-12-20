package xyz.volcanobay.empiric.client.studio.preview;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class GizmoDraw {

    private static final int SEGMENTS = 14;

    private final VertexConsumer out;
    private final Matrix4f pose;
    private final Vector3f eye;

    GizmoDraw(VertexConsumer out, Matrix4f pose, Vector3f eye) {
        this.out = out;
        this.pose = pose;
        this.eye = eye;
    }

    static int shade(int color, float amount) {
        int red = shadeChannel((color >> 16) & 0xFF, amount);
        int green = shadeChannel((color >> 8) & 0xFF, amount);
        int blue = shadeChannel(color & 0xFF, amount);
        return (color & 0xFF000000) | (red << 16) | (green << 8) | blue;
    }

    private static int shadeChannel(int channel, float amount) {
        if (amount < 0) {
            return (int) (channel * (1 + amount));
        }
        return (int) (channel + (255 - channel) * amount);
    }

    void line(Vector3f from, Vector3f to, float width, int color) {
        Vector3f direction = new Vector3f(to).sub(from);
        Vector3f toEye = new Vector3f(eye).sub(new Vector3f(from).add(to).mul(0.5f));
        Vector3f side = direction.cross(toEye);
        if (side.lengthSquared() < 1.0E-10f) {
            return;
        }
        side.normalize(width / 2);
        quad(new Vector3f(from).add(side), new Vector3f(from).sub(side), new Vector3f(to).sub(side), new Vector3f(to).add(side), color);
    }

    void cone(Vector3f base, Vector3f tip, float radius, int color) {
        Vector3f axis = new Vector3f(tip).sub(base);
        if (axis.lengthSquared() < 1.0E-10f) {
            return;
        }
        axis.normalize();
        Vector3f u = perpendicular(axis);
        Vector3f v = new Vector3f(axis).cross(u);
        int dark = shade(color, -0.35f);
        Vector3f previous = ringPoint(base, u, v, radius, 0, SEGMENTS);
        for (int i = 1; i <= SEGMENTS; i++) {
            Vector3f next = ringPoint(base, u, v, radius, i, SEGMENTS);
            quad(previous, next, tip, tip, i % 2 == 0 ? color : shade(color, -0.15f));
            quad(previous, next, base, base, dark);
            previous = next;
        }
    }

    void cube(Vector3f centre, float half, int color) {
        float x = centre.x;
        float y = centre.y;
        float z = centre.z;
        quad(new Vector3f(x - half, y - half, z - half), new Vector3f(x + half, y - half, z - half), new Vector3f(x + half, y + half, z - half), new Vector3f(x - half, y + half, z - half), shade(color, -0.3f));
        quad(new Vector3f(x - half, y - half, z + half), new Vector3f(x + half, y - half, z + half), new Vector3f(x + half, y + half, z + half), new Vector3f(x - half, y + half, z + half), color);
        quad(new Vector3f(x - half, y - half, z - half), new Vector3f(x - half, y - half, z + half), new Vector3f(x - half, y + half, z + half), new Vector3f(x - half, y + half, z - half), shade(color, -0.2f));
        quad(new Vector3f(x + half, y - half, z - half), new Vector3f(x + half, y - half, z + half), new Vector3f(x + half, y + half, z + half), new Vector3f(x + half, y + half, z - half), shade(color, -0.1f));
        quad(new Vector3f(x - half, y - half, z - half), new Vector3f(x + half, y - half, z - half), new Vector3f(x + half, y - half, z + half), new Vector3f(x - half, y - half, z + half), shade(color, -0.4f));
        quad(new Vector3f(x - half, y + half, z - half), new Vector3f(x + half, y + half, z - half), new Vector3f(x + half, y + half, z + half), new Vector3f(x - half, y + half, z + half), shade(color, 0.15f));
    }

    void disc(Vector3f centre, float radius, int color) {
        Vector3f axis = new Vector3f(eye).sub(centre);
        if (axis.lengthSquared() < 1.0E-10f) {
            return;
        }
        axis.normalize();
        Vector3f u = perpendicular(axis);
        Vector3f v = new Vector3f(axis).cross(u);
        int segments = SEGMENTS * 2;
        Vector3f previous = ringPoint(centre, u, v, radius, 0, segments);
        for (int i = 1; i <= segments; i++) {
            Vector3f next = ringPoint(centre, u, v, radius, i, segments);
            quad(previous, next, centre, centre, color);
            previous = next;
        }
    }

    private void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color) {
        vertex(a, color);
        vertex(b, color);
        vertex(c, color);
        vertex(d, color);
    }

    private void vertex(Vector3f point, int color) {
        out.addVertex(pose, point.x, point.y, point.z).setColor(color);
    }

    private static Vector3f ringPoint(Vector3f centre, Vector3f u, Vector3f v, float radius, int index, int segments) {
        double angle = Math.PI * 2 * index / segments;
        return new Vector3f(u).mul((float) Math.cos(angle) * radius).add(new Vector3f(v).mul((float) Math.sin(angle) * radius)).add(centre);
    }

    private static Vector3f perpendicular(Vector3f axis) {
        Vector3f other = Math.abs(axis.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        return new Vector3f(axis).cross(other).normalize();
    }
}
