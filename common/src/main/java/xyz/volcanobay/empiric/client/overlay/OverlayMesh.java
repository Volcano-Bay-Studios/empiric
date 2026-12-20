package xyz.volcanobay.empiric.client.overlay;

import com.mojang.blaze3d.vertex.*;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.spatial.SpatialPos;

import java.util.List;

/**
 * A baked mesh of cubic cells. Only faces between a cell and empty space are emitted, each shaded
 * by its direction and darkened per vertex by ambient occlusion from neighbouring cells.
 */
public final class OverlayMesh implements AutoCloseable {

    private static final ResourceLocation SHADER = Empiric.id("overlay");
    private static final float[] AO = {0.45f, 0.65f, 0.82f, 1.0f};
    private static final float SHAFT_WIDTH = 0.04f;
    private static final float HEAD_WIDTH = 0.16f;

    private final VertexBuffer buffer;
    private final double originX;
    private final double originY;
    private final double originZ;

    private OverlayMesh(VertexBuffer buffer, double originX, double originY, double originZ) {
        this.buffer = buffer;
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
    }

    /**
     * Bakes the given cells. Returns null when nothing is visible.
     *
     * @param cellSize size of one cell in blocks
     * @param cells    the cells to draw, in cell coordinates
     * @param filled   whether a cell is occupied, used for face culling and occlusion
     * @param color    ARGB color of an occupied cell
     */
    public static OverlayMesh build(double cellSize, Iterable<SpatialPos> cells, Filled filled, Color color) {
        SpatialPos origin = null;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(DefaultVertexFormat.POSITION_COLOR.getVertexSize() * 4 * 256)) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (SpatialPos cell : cells) {
                if (origin == null) {
                    origin = cell;
                }
                int rgb = color.color(cell.x(), cell.y(), cell.z());
                for (Direction face : Direction.values()) {
                    if (!filled.filled(cell.x() + face.getStepX(), cell.y() + face.getStepY(), cell.z() + face.getStepZ())) {
                        face(builder, filled, cell, origin, face, rgb, (float) cellSize);
                    }
                }
            }
            MeshData mesh = builder.build();
            if (mesh == null || origin == null) {
                return null;
            }
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(mesh);
            VertexBuffer.unbind();
            return new OverlayMesh(buffer, origin.x() * cellSize, origin.y() * cellSize, origin.z() * cellSize);
        }
    }

    /**
     * Bakes boxes, emitting only the faces each one asks for. Returns null when there are none.
     */
    public static OverlayMesh boxes(List<Box> boxes) {
        if (boxes.isEmpty()) {
            return null;
        }
        Box first = boxes.getFirst();
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(DefaultVertexFormat.POSITION_COLOR.getVertexSize() * 4 * 3 * boxes.size())) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (Box box : boxes) {
                for (Direction face : Direction.values()) {
                    if ((box.faces() & 1 << face.ordinal()) != 0) {
                        boxFace(builder, box, first, face);
                    }
                }
            }
            MeshData mesh = builder.build();
            if (mesh == null) {
                return null;
            }
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(mesh);
            VertexBuffer.unbind();
            return new OverlayMesh(buffer, first.x(), first.y(), first.z());
        }
    }

    private static void boxFace(BufferBuilder builder, Box box, Box origin, Direction face) {
        Direction.Axis normal = face.getAxis();
        Direction.Axis uAxis = normal == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
        int plane = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
        float light = shade(face);
        int red = channel(box.color(), 16, light);
        int green = channel(box.color(), 8, light);
        int blue = channel(box.color(), 0, light);
        int alpha = box.color() >>> 24;
        for (int corner = 0; corner < 4; corner++) {
            int su = corner == 1 || corner == 2 ? 1 : 0;
            int sv = corner >= 2 ? 1 : 0;
            float x = (float) (box.x() - origin.x() + offset(Direction.Axis.X, normal, uAxis, plane, su, sv) * box.size());
            float y = (float) (box.y() - origin.y() + offset(Direction.Axis.Y, normal, uAxis, plane, su, sv) * box.size());
            float z = (float) (box.z() - origin.z() + offset(Direction.Axis.Z, normal, uAxis, plane, su, sv) * box.size());
            builder.addVertex(x, y, z).setColor(red, green, blue, alpha);
        }
    }

    /**
     * Bakes arrows, each a shaft and a head of two crossed quads so it reads from any side. Returns null when there are
     * none.
     */
    public static OverlayMesh arrows(List<Arrow> arrows) {
        if (arrows.isEmpty()) {
            return null;
        }
        Arrow first = arrows.getFirst();
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(DefaultVertexFormat.POSITION_COLOR.getVertexSize() * 32 * arrows.size())) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Vector3f start = new Vector3f();
            Vector3f direction = new Vector3f();
            Vector3f across = new Vector3f();
            Vector3f other = new Vector3f();
            for (Arrow arrow : arrows) {
                direction.set(arrow.dx(), arrow.dy(), arrow.dz());
                float length = direction.length();
                if (length < 1.0E-4f) {
                    continue;
                }
                direction.div(length);
                start.set((float) (arrow.x() - first.x()), (float) (arrow.y() - first.y()), (float) (arrow.z() - first.z()));
                if (Math.abs(direction.y) > 0.9f) {
                    direction.cross(1, 0, 0, across);
                } else {
                    direction.cross(0, 1, 0, across);
                }
                across.normalize();
                direction.cross(across, other);
                float shaft = length * 0.65f;
                for (Vector3f side : new Vector3f[]{across, other}) {
                    Vector3f wide = new Vector3f(side).mul(SHAFT_WIDTH);
                    Vector3f head = new Vector3f(side).mul(HEAD_WIDTH);
                    Vector3f base = new Vector3f(direction).mul(shaft).add(start);
                    Vector3f tip = new Vector3f(direction).mul(length).add(start);
                    quad(builder, arrow.color(), new Vector3f(start).sub(wide), new Vector3f(start).add(wide), new Vector3f(base).add(wide), new Vector3f(base).sub(wide));
                    quad(builder, arrow.color(), new Vector3f(base).sub(head), new Vector3f(base).add(head), tip, tip);
                }
            }
            MeshData mesh = builder.build();
            if (mesh == null) {
                return null;
            }
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(mesh);
            VertexBuffer.unbind();
            return new OverlayMesh(buffer, first.x(), first.y(), first.z());
        }
    }

    private static void quad(BufferBuilder builder, int argb, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f[] corners = {a, b, c, d, d, c, b, a};
        for (Vector3f corner : corners) {
            builder.addVertex(corner.x, corner.y, corner.z).setColor((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, argb >>> 24);
        }
    }

    private static void face(BufferBuilder builder, Filled filled, SpatialPos cell, SpatialPos origin, Direction face, int rgb, float size) {
        Direction.Axis normal = face.getAxis();
        Direction.Axis uAxis = normal == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
        Direction.Axis vAxis = normal == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
        float shade = shade(face);
        long nx = cell.x() + face.getStepX();
        long ny = cell.y() + face.getStepY();
        long nz = cell.z() + face.getStepZ();
        float[] x = new float[4];
        float[] y = new float[4];
        float[] z = new float[4];
        int[] ao = new int[4];
        for (int corner = 0; corner < 4; corner++) {
            int su = corner == 1 || corner == 2 ? 1 : 0;
            int sv = corner >= 2 ? 1 : 0;
            int du = su * 2 - 1;
            int dv = sv * 2 - 1;
            boolean side1 = filled.filled(nx + step(uAxis, Direction.Axis.X, du), ny + step(uAxis, Direction.Axis.Y, du), nz + step(uAxis, Direction.Axis.Z, du));
            boolean side2 = filled.filled(nx + step(vAxis, Direction.Axis.X, dv), ny + step(vAxis, Direction.Axis.Y, dv), nz + step(vAxis, Direction.Axis.Z, dv));
            boolean diagonal = filled.filled(nx + step(uAxis, Direction.Axis.X, du) + step(vAxis, Direction.Axis.X, dv),
                    ny + step(uAxis, Direction.Axis.Y, du) + step(vAxis, Direction.Axis.Y, dv),
                    nz + step(uAxis, Direction.Axis.Z, du) + step(vAxis, Direction.Axis.Z, dv));
            ao[corner] = side1 && side2 ? 0 : 3 - (side1 ? 1 : 0) - (side2 ? 1 : 0) - (diagonal ? 1 : 0);
            int plane = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
            x[corner] = (cell.x() - origin.x() + offset(Direction.Axis.X, normal, uAxis, plane, su, sv)) * size;
            y[corner] = (cell.y() - origin.y() + offset(Direction.Axis.Y, normal, uAxis, plane, su, sv)) * size;
            z[corner] = (cell.z() - origin.z() + offset(Direction.Axis.Z, normal, uAxis, plane, su, sv)) * size;
        }
        int start = ao[0] + ao[2] < ao[1] + ao[3] ? 1 : 0;
        for (int i = 0; i < 4; i++) {
            int corner = (start + i) & 3;
            float light = shade * AO[ao[corner]];
            builder.addVertex(x[corner], y[corner], z[corner]).setColor(channel(rgb, 16, light), channel(rgb, 8, light), channel(rgb, 0, light), rgb >>> 24);
        }
    }

    private static long step(Direction.Axis axis, Direction.Axis component, int sign) {
        return axis == component ? sign : 0;
    }

    private static int offset(Direction.Axis component, Direction.Axis normal, Direction.Axis uAxis, int plane, int su, int sv) {
        if (component == normal) {
            return plane;
        }
        return component == uAxis ? su : sv;
    }

    private static int channel(int rgb, int shift, float light) {
        return (int) (((rgb >> shift) & 255) * light);
    }

    private static float shade(Direction face) {
        return switch (face) {
            case UP -> 1.0f;
            case DOWN -> 0.5f;
            case NORTH, SOUTH -> 0.8f;
            case EAST, WEST -> 0.65f;
        };
    }

    public void draw(Matrix4fc view, Matrix4fc projection, Vec3 camera) {
        Matrix4f modelView = new Matrix4f(view).translate((float) (originX - camera.x), (float) (originY - camera.y), (float) (originZ - camera.z));
        ShaderProgram shader = VeilRenderSystem.renderer().getShaderManager().getShader(SHADER);
        if (shader == null) {
            return;
        }
        shader.bind();
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection);
        buffer.bind();
        buffer.draw();
        VertexBuffer.unbind();
        ShaderProgram.unbind();
    }

    @Override
    public void close() {
        buffer.close();
    }

    /**
     * An arrow from {@code (x, y, z)} along {@code (dx, dy, dz)}, in blocks.
     *
     * @param color ARGB
     */
    public record Arrow(double x, double y, double z, double dx, double dy, double dz, int color) {
    }

    /**
     * A cube from {@code (x, y, z)} in blocks.
     *
     * @param size  The edge length in blocks
     * @param faces The faces to draw, one bit per {@link Direction} ordinal
     * @param color ARGB
     */
    public record Box(double x, double y, double z, double size, int faces, int color) {
    }

    @FunctionalInterface
    public interface Filled {
        boolean filled(long x, long y, long z);
    }

    @FunctionalInterface
    public interface Color {
        int color(long x, long y, long z);
    }
}
