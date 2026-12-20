package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.module.SpatialModuleType;
import xyz.volcanobay.empiric.api.shape.AimedPoint;
import xyz.volcanobay.empiric.api.shape.Area;
import xyz.volcanobay.empiric.api.studio.preview.Gizmo;
import xyz.volcanobay.empiric.api.studio.preview.GizmoKind;
import xyz.volcanobay.empiric.api.studio.preview.GizmoKinds;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdit;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.registry.Register;

import java.util.ArrayList;
import java.util.List;

/**
 * A module and a type module with gizmo fields, and a gizmo kind a mod would register.
 */
public final class GizmoFixtures {

    public static final String CUSTOM_KIND = "empiric_test:custom";

    public static SpatialModuleType<Lights, BlockAttachment, BlockPos> LIGHTS;
    public static SpatialModuleType<Lights, BlockAttachment, BlockPos> SPARE;

    @Register("test_gizmo_rig")
    public static final HolderModuleType<Rig, TypeAttachment, Object> RIG = HolderModuleType.TYPE.builder(Rig.class, Rig::new).build();

    private GizmoFixtures() {
    }

    static void register(ModuleSystem modules) {
        LIGHTS = modules.register(SpatialModuleType.BLOCK.builder(Empiric.id("test_gizmo_lights"), Lights.class, Lights::new).build());
        SPARE = modules.register(SpatialModuleType.BLOCK.builder(Empiric.id("test_gizmo_spare"), Lights.class, Lights::new).build());
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, LIGHTS);
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, SPARE);
        GizmoKinds.register(CUSTOM_KIND, new GizmoKind() {
            @Override
            public int defaultColor() {
                return 0xFF123456;
            }

            @Override
            public PreviewItem item(List<String> path, String name, DataNode value, int color) {
                return new PreviewItem(path, "custom " + name, new Matrix4f(), new AABB(0, 0, 0, 1, 1, 1), color, PreviewEdit.builder().build(), null);
            }
        });
    }

    public record Bounds(Vector3f from, Vector3f to) {
    }

    public static class Lights extends Module<BlockAttachment> {

        @Data
        public Area bounds = new Area(new Vector3f(0, 0, 0), new Vector3f(4, 2, 0), 0, 0, 0);
        @Data
        public AimedPoint spot = new AimedPoint(new Vector3f(1, 1, 1), 0, 0, 0);
        @Data
        public List<Area> panels = new ArrayList<>();
        @Data
        @Gizmo("empiric:point")
        public Vector3f anchor = new Vector3f(1, 2, 3);
    }

    public static class Rig extends Module<TypeAttachment> {

        @Data
        @Gizmo(value = "empiric:box", label = "frame")
        public Bounds box = new Bounds(new Vector3f(0, 0, 0), new Vector3f(1, 1, 1));
        @Data
        public List<AimedPoint> aims = new ArrayList<>();
        @Data
        @Gizmo(value = "empiric:point", color = 0x00FF00, label = "marker")
        public Vector3f marker = new Vector3f();
        @Data
        @Gizmo(CUSTOM_KIND)
        public Vector3f custom = new Vector3f();
        @Data
        @Gizmo("empiric_test:missing")
        public Vector3f lost = new Vector3f();
    }
}
