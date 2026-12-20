package xyz.volcanobay.empiric.client.studio;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.client.studio.Studio;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewTools;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdit;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.ui.SceneCanvas;
import xyz.volcanobay.empiric.client.model.ModelRenderer;
import xyz.volcanobay.empiric.client.studio.preview.PreviewGestures;
import xyz.volcanobay.empiric.client.studio.preview.PreviewModelRenderer;
import xyz.volcanobay.empiric.client.studio.preview.PreviewOverlay;
import xyz.volcanobay.empiric.client.studio.preview.PreviewSceneBuilder;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.UiPoint;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.widget.Button;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * A 3D view of the document being edited, as it is now, saved or not. Its part, block or entity is drawn with the items
 * of the registered preview contributors outlined. Clicking an outline selects it, and the selected one gets the handles
 * of the current tool, picked in the toolbar like Blockbench's. Move and Resize go in whole pixels, Shift for half and
 * Alt for any amount. Rotate goes in 15 degree steps, Shift for 5. Left drag elsewhere orbits, right drag pans and the
 * wheel zooms. A whole drag undoes in one step.
 */
final class StudioPreview extends Widget {

    private final StudioContext context;
    private final PreviewSceneBuilder scene;
    private final PreviewGestures gestures;
    private final PreviewModelRenderer modelRenderer = new PreviewModelRenderer();
    private final Map<PreviewEdit.Tool, Button> toolButtons = new EnumMap<>(PreviewEdit.Tool.class);
    private long builtVersion = -1;

    StudioPreview(StudioContext context) {
        this.context = context;
        scene = new PreviewSceneBuilder(context);
        gestures = new PreviewGestures(scene);
        fill();
        layout(FlexLayout.column(0).align(Align.START));
        Widget toolbar = new Widget().layout(FlexLayout.row(2).align(Align.CENTER));
        toolbar.padding(Insets.of(3));
        for (PreviewEdit.Tool each : PreviewEdit.Tool.values()) {
            Button button = new Button(each.title).onPress(() -> gestures.tool(each));
            toolButtons.put(each, button);
            toolbar.add(button);
        }
        add(toolbar);
        PreviewTools tools = new PreviewTools() {
            @Override
            public Button button(String title, String hint, Runnable action) {
                return toolbar.add(new Button(title).onPress(action).hint(hint));
            }

            @Override
            public Widget bar() {
                Widget bar = new Widget().layout(FlexLayout.row(2).align(Align.CENTER));
                bar.padding(new Insets(3, 0, 3, 3));
                return add(bar);
            }
        };
        for (PreviewContributor contributor : Studio.previews()) {
            contributor.tools(scene, tools);
        }
    }

    @Override
    protected boolean interactive() {
        return true;
    }

    @Override
    protected void tick() {
        StudioDocument current = context.current();
        if (current != scene.document()) {
            gestures.endGesture();
            scene.show(current);
            builtVersion = -1;
        }
        toolButtons.forEach((each, button) -> button.flat(each != gestures.tool()));
        StudioDocument document = scene.document();
        if (document != null && scene.type() != null && !gestures.editing() && scene.live()) {
            scene.collect();
        }
        if (gestures.editing()) {
            if (gestures.takeRebuild()) {
                build(true);
            }
        } else if (document != null && (document.version != builtVersion || scene.rebuildRequested())) {
            build(false);
        }
        scene.syncFocus();
    }

    private void build(boolean dragging) {
        builtVersion = scene.document().version;
        scene.build(dragging);
    }

    @Override
    protected boolean pointerDown(double x, double y, int button) {
        return gestures.pointerDown(x, y, button, width(), height());
    }

    @Override
    protected void pointerDrag(double x, double y, double dx, double dy, int button) {
        gestures.pointerDrag(x, y, dx, dy, width(), height(), root() == null ? 0 : root().modifiers());
    }

    @Override
    protected void pointerUp(double x, double y, int button) {
        gestures.pointerUp();
    }

    @Override
    protected boolean scroll(double x, double y, double amount) {
        gestures.scroll(amount);
        return true;
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        canvas.fill(0, 0, width(), height(), color("panel"));
        if (scene.type() == null || !(canvas instanceof SceneCanvas sceneCanvas)) {
            String text = scene.problem() == null ? "Nothing to show" : scene.problem();
            canvas.text(text, (width() - font().width(text)) / 2, height() / 2 - font().lineHeight() / 2, color("text_dim"), false);
            return;
        }
        Matrix4f projection = scene.camera().projection(width(), height());
        updateHover();
        sceneCanvas.scene(0, 0, width(), height(), projection, (pose, buffers) -> {
            pose.mulPose(scene.camera().viewMatrix());
            modelRenderer.draw(scene, pose, buffers);
            pose.pushPose();
            pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
            drawContributors(pose, buffers);
            PreviewOverlay.drawScene(pose, buffers, scene);
            if (buffers instanceof MultiBufferSource.BufferSource source) {
                source.endBatch();
            }
            ModelRenderer.flushNow(projection);
            PreviewOverlay.drawHandles(pose, buffers, scene, gestures);
            pose.popPose();
        });
        PreviewItem active = scene.selectedItem();
        int bottom = height() - font().lineHeight() - 3;
        if (active != null) {
            PreviewEdit.Tool tool = gestures.tool();
            String note = active.edit().supports(tool) ? active.name() : active.name() + " can't " + tool.title.toLowerCase(Locale.ROOT);
            canvas.text(note, 4, bottom - font().lineHeight() - 2, color("text"), true);
        }
        canvas.text("Drag to orbit, right drag to pan, wheel to zoom", 4, bottom, color("text_dim"), false);
    }

    private void updateHover() {
        if (!isHovered() || root() == null) {
            gestures.clearHover();
            return;
        }
        UiPoint pointer = toLocal(root().pointerX(), root().pointerY());
        gestures.hover(pointer.x(), pointer.y(), width(), height());
    }

    private void drawContributors(PoseStack pose, MultiBufferSource buffers) {
        for (PreviewContributor contributor : Studio.previews()) {
            contributor.draw(scene, pose, buffers);
        }
    }
}
