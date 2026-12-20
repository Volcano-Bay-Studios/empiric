package xyz.volcanobay.empiric.client.studio.preview;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewCamera;

public final class OrbitCamera implements PreviewCamera {

    private static final float FOV = (float) Math.toRadians(50);

    private float yaw = 35;
    private float pitch = 25;
    private float distance = 2.2f;
    private final Vector3f target = new Vector3f(0.5f, 0.5f, 0.5f);

    @Override
    public Vector3f target() {
        return target;
    }

    @Override
    public float yaw() {
        return yaw;
    }

    @Override
    public void yaw(float degrees) {
        yaw = degrees;
    }

    @Override
    public float pitch() {
        return pitch;
    }

    @Override
    public void pitch(float degrees) {
        pitch = Math.clamp(degrees, -89, 89);
    }

    @Override
    public float distance() {
        return distance;
    }

    @Override
    public void distance(float blocks) {
        distance = blocks;
    }

    public Matrix4f projection(int width, int height) {
        return new Matrix4f().perspective(FOV, Math.max(1, width) / (float) Math.max(1, height), 0.02f, 100);
    }

    public Matrix4f viewMatrix() {
        return new Matrix4f().translate(0, 0, -distance).rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(-yaw))
                .translate(-target.x, -target.y, -target.z);
    }

    PreviewGizmo.Ray ray(double x, double y, int width, int height) {
        float ndcX = (float) (2 * x / width - 1);
        float ndcY = (float) (1 - 2 * y / height);
        Matrix4f inverse = projection(width, height).mul(viewMatrix()).invert();
        Vector4f near = inverse.transform(new Vector4f(ndcX, ndcY, -1, 1));
        Vector4f far = inverse.transform(new Vector4f(ndcX, ndcY, 1, 1));
        near.div(near.w);
        far.div(far.w);
        Vector3f origin = new Vector3f(near.x, near.y, near.z).mul(16);
        Vector3f direction = new Vector3f(far.x, far.y, far.z).mul(16).sub(origin).normalize();
        return new PreviewGizmo.Ray(origin, direction);
    }

    void orbit(double dx, double dy) {
        yaw -= (float) dx * 0.6f;
        pitch = Math.clamp(pitch + (float) dy * 0.6f, -89, 89);
    }

    void pan(double dx, double dy) {
        float scale = distance * 0.002f;
        Matrix4f rotation = new Matrix4f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(-yaw)).invert();
        target.add(rotation.transformDirection(new Vector3f((float) -dx * scale, (float) dy * scale, 0)));
    }

    void zoom(double amount) {
        distance = Math.clamp(distance * (float) Math.pow(0.9, amount), 0.3f, 20);
    }
}
