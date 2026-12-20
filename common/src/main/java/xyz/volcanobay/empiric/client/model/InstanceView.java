package xyz.volcanobay.empiric.client.model;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3fc;
import org.joml.Matrix4fc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import xyz.volcanobay.empiric.api.model.ModelInstance;
import xyz.volcanobay.empiric.api.model.ModelPose;
import xyz.volcanobay.empiric.api.model.RenderOrder;

final class InstanceView implements ModelInstance {

    private final Vector3d camera = new Vector3d();
    private ResourceLocation model;
    private String part;
    private boolean groupOnly;
    private Matrix4fc pose;
    private Matrix3fc normal;
    private ModelPose modelPose;
    private int tint;
    private int light;
    private int overlay;
    private RenderOrder order;
    private boolean drawnNow;
    private boolean world;
    private Object owner;

    void set(ResourceLocation model, @Nullable String part, boolean groupOnly, Matrix4fc pose, Matrix3fc normal, @Nullable ModelPose modelPose, int tint, int light, int overlay, RenderOrder order, boolean drawnNow, boolean world, double cameraX, double cameraY, double cameraZ, @Nullable Object owner) {
        this.model = model;
        this.part = part;
        this.groupOnly = groupOnly;
        this.pose = pose;
        this.normal = normal;
        this.modelPose = modelPose;
        this.tint = tint;
        this.light = light;
        this.overlay = overlay;
        this.order = order;
        this.drawnNow = drawnNow;
        this.world = world;
        this.camera.set(cameraX, cameraY, cameraZ);
        this.owner = owner;
    }

    @Override
    public ResourceLocation model() {
        return model;
    }

    @Override
    public String part() {
        return part;
    }

    @Override
    public boolean groupOnly() {
        return groupOnly;
    }

    @Override
    public Matrix4fc pose() {
        return pose;
    }

    @Override
    public Matrix3fc normal() {
        return normal;
    }

    @Override
    public ModelPose modelPose() {
        return modelPose;
    }

    @Override
    public int tint() {
        return tint;
    }

    @Override
    public int light() {
        return light;
    }

    @Override
    public int overlay() {
        return overlay;
    }

    @Override
    public RenderOrder order() {
        return order;
    }

    @Override
    public boolean drawnNow() {
        return drawnNow;
    }

    @Override
    public boolean world() {
        return world;
    }

    @Override
    public Vector3dc camera() {
        return camera;
    }

    @Override
    public Object owner() {
        return owner;
    }
}
