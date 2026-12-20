package xyz.volcanobay.empiric.client.overlay;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.client.flow.FlowTracers;
import xyz.volcanobay.empiric.client.flow.FlowTrail;

import java.lang.Math;
import java.util.List;

/**
 * Draws the flow tracer trails as ribbons facing the camera, which taper and fade out towards the tail. Trails from the
 * debug view are coloured by the logarithm of their speed, so each tenfold step in speed moves the same way along the hues. The
 * scale runs from blue at {@link #SLOW} m/s through green, yellow and red to magenta at {@link #FAST} m/s. Tracer
 * block trails are white.
 */
public final class TracerOverlay implements OverlayLayer {

    public static final TracerOverlay INSTANCE = new TracerOverlay();
    public static final double SLOW = 0.05;
    public static final double FAST = 50;
    private static final float SLOW_HUE = 0.66f;
    private static final float FAST_HUE = -0.17f;

    private static final ResourceLocation SHADER = Empiric.id("overlay");
    private static final float WIDTH = 0.04f;
    private static final double MAX_LENGTH = 2.5;
    private static final double NEAR = 1.5;
    private static final int WHITE = 0xFFFFFFFF;

    private VertexBuffer buffer;
    private ByteBufferBuilder bytes;

    private TracerOverlay() {
    }

    @Override
    public boolean isVisible() {
        return !FlowTracers.trails().isEmpty();
    }

    @Override
    public boolean throughBlocks() {
        return false;
    }

    @Override
    public float opacity() {
        return 0.8f;
    }

    @Override
    public void tick() {
    }

    @Override
    public void render(Matrix4fc view, Matrix4fc projection, Vec3 camera) {
        List<FlowTrail> trails = FlowTracers.trails();
        if (bytes == null) {
            bytes = new ByteBufferBuilder(DefaultVertexFormat.POSITION_COLOR.getVertexSize() * 4 * 1024);
        }
        MeshData mesh = build(bytes, trails, camera);
        if (mesh == null) {
            return;
        }
        ShaderProgram shader = VeilRenderSystem.renderer().getShaderManager().getShader(SHADER);
        if (shader == null) {
            mesh.close();
            return;
        }
        if (buffer == null) {
            buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        }
        buffer.bind();
        buffer.upload(mesh);
        bytes.clear();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.depthMask(false);
        shader.bind();
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, new Matrix4f(view), projection);
        buffer.draw();
        VertexBuffer.unbind();
        ShaderProgram.unbind();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /**
     * The mesh lives in {@code bytes}, which has to stay open until the mesh is uploaded.
     */
    private static MeshData build(ByteBufferBuilder bytes, List<FlowTrail> trails, Vec3 camera) {
        int segments = 0;
        for (FlowTrail trail : trails) {
            segments += trail.size();
        }
        if (segments == 0) {
            return null;
        }
        BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Vector3d[] points = new Vector3d[FlowTrail.LENGTH + 1];
        int[] ages = new int[FlowTrail.LENGTH + 1];
        double[] lengths = new double[FlowTrail.LENGTH + 1];
        for (int i = 0; i < points.length; i++) {
            points[i] = new Vector3d();
        }
        Vector3f tangent = new Vector3f();
        Vector3f toCamera = new Vector3f();
        Vector3f[] sides = {new Vector3f(), new Vector3f()};
        for (FlowTrail trail : trails) {
            int count = 0;
            if (trail.isAlive()) {
                points[count].set(trail.renderHead());
                lengths[count] = 0;
                ages[count++] = 0;
            }
            double length = 0;
            for (int age = 0; age < trail.size() && length < MAX_LENGTH; age++) {
                Vector3dc point = trail.point(age);
                if (count > 0) {
                    double step = points[count - 1].distance(point);
                    if (step < 1.0E-3) {
                        continue;
                    }
                    length += step;
                }
                points[count].set(point);
                lengths[count] = length;
                ages[count++] = age;
            }
            if (count < 2) {
                continue;
            }
            side(points, count, 0, camera, tangent, toCamera, sides[0]);
            for (int i = 0; i < count - 1; i++) {
                Vector3f near = sides[i & 1];
                Vector3f far = sides[(i + 1) & 1];
                side(points, count, i + 1, camera, tangent, toCamera, far);
                if (near(points[i], camera) && near(points[i + 1], camera)) {
                    continue;
                }
                float nearWidth = width(ages[i]);
                float farWidth = width(ages[i + 1]);
                int nearColor = fade(color(trail, ages[i]), ages[i], lengths[i]);
                int farColor = fade(color(trail, ages[i + 1]), ages[i + 1], lengths[i + 1]);
                vertex(builder, points[i], near, nearWidth, camera, nearColor);
                vertex(builder, points[i], near, -nearWidth, camera, nearColor);
                vertex(builder, points[i + 1], far, -farWidth, camera, farColor);
                vertex(builder, points[i + 1], far, farWidth, camera, farColor);
            }
        }
        return builder.build();
    }

    /**
     * The sideways direction at point {@code i}, across the trail and facing the camera. Joints share it between both
     * segments, so the ribbon has no gaps. It follows the average of the segments on either side.
     */
    private static void side(Vector3d[] points, int count, int i, Vec3 camera, Vector3f tangent, Vector3f toCamera, Vector3f out) {
        Vector3d before = points[Math.max(i - 1, 0)];
        Vector3d after = points[Math.min(i + 1, count - 1)];
        tangent.set((float) (after.x - before.x), (float) (after.y - before.y), (float) (after.z - before.z));
        toCamera.set((float) (camera.x - points[i].x), (float) (camera.y - points[i].y), (float) (camera.z - points[i].z));
        tangent.cross(toCamera, out);
        if (out.lengthSquared() < 1.0E-12f) {
            out.zero();
            return;
        }
        out.normalize();
    }

    /**
     * Trails this close to the camera are left out, since they would cover the screen.
     */
    private static boolean near(Vector3d point, Vec3 camera) {
        return point.distanceSquared(camera.x, camera.y, camera.z) < NEAR * NEAR;
    }

    /**
     * Lowers the alpha towards the tail, by age or by distance along the drawn trail, whichever is further.
     */
    private static int fade(int argb, int age, double length) {
        double along = Math.max(age / (double) FlowTrail.LENGTH, length / MAX_LENGTH);
        int alpha = (int) Math.round(255 * Math.max(0, 1 - along));
        return (argb & 0x00FFFFFF) | alpha << 24;
    }

    private static float width(int age) {
        return WIDTH * (1 - age / (float) FlowTrail.LENGTH);
    }

    private static void vertex(BufferBuilder builder, Vector3dc point, Vector3f side, float half, Vec3 camera, int argb) {
        builder.addVertex((float) (point.x() - camera.x + side.x * half), (float) (point.y() - camera.y + side.y * half), (float) (point.z() - camera.z + side.z * half))
                .setColor((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, argb >>> 24);
    }

    private static int color(FlowTrail trail, int age) {
        if (!trail.speedColor()) {
            return WHITE;
        }
        double speed = Math.max(trail.speed(age), SLOW);
        float value = (float) Math.min(1, Math.log(speed / SLOW) / Math.log(FAST / SLOW));
        float hue = Mth.lerp(value, SLOW_HUE, FAST_HUE);
        if (hue < 0) {
            hue += 1;
        }
        return 0xFF000000 | Mth.hsvToRgb(hue, 0.8f, 1f);
    }

    @Override
    public void clear() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
        }
        if (bytes != null) {
            bytes.close();
            bytes = null;
        }
    }
}
