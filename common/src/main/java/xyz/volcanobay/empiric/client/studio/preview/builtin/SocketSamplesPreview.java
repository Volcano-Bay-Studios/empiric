package xyz.volcanobay.empiric.client.studio.preview.builtin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewTools;
import xyz.volcanobay.empiric.api.model.ModelLook;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.client.PartRenderers;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingAttachments;
import xyz.volcanobay.empiric.api.thing.ThingSlots;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.Label;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Shows other parts in the part's sockets, and the part in the sockets of other parts through its attachments. What is
 * shown is only for looking and isn't saved.
 */
public final class SocketSamplesPreview implements PreviewContributor {

    private static final String NONE = "none";

    private static final class State {
        private Widget bar;
        private final Map<String, String> samples = new HashMap<>();
        private String holder = NONE;
        private final Map<String, Thing> things = new HashMap<>();
    }

    private State state(PreviewScene scene) {
        return scene.state(this, State::new);
    }

    @Override
    public void tools(PreviewScene scene, PreviewTools tools) {
        state(scene).bar = tools.bar();
    }

    @Override
    public void collect(PreviewScene scene, Consumer<PreviewItem> out) {
        State state = state(scene);
        if (state.bar == null) {
            return;
        }
        state.bar.clear();
        PartType type = scene.type();
        if (type == null || scene.mode() == PreviewScene.Mode.ENTITY) {
            return;
        }
        for (SlotSpec spec : ThingSlots.all(type)) {
            if (spec.kind == SlotKind.SOCKET) {
                addSampleDropdown(state, spec);
            }
        }
        if (!ThingAttachments.attachments(type).isEmpty()) {
            addHolderDropdown(state, type);
        }
    }

    private void addSampleDropdown(State state, SlotSpec spec) {
        List<String> options = new ArrayList<>();
        options.add(NONE);
        for (PartType candidate : PartTypes.all()) {
            if (ThingAttachments.accepts(spec, candidate, candidate.newStack())) {
                options.add(candidate.id().toString());
            }
        }
        Dropdown<String> dropdown = new Dropdown<>(String.class, options);
        dropdown.setValue(state.samples.getOrDefault(spec.id, NONE));
        dropdown.onChange(value -> state.samples.put(spec.id, value));
        dropdown.hint("Shows a part in the socket, which isn't saved");
        state.bar.add(new Label("Sample in " + spec.id).textColor("text_dim"));
        state.bar.add(dropdown);
    }

    private void addHolderDropdown(State state, PartType type) {
        ItemStack stack = stackOf(type);
        List<String> options = new ArrayList<>();
        options.add(NONE);
        for (PartType candidate : PartTypes.all()) {
            if (socketFor(candidate, type, stack) != null) {
                options.add(candidate.id().toString());
            }
        }
        Dropdown<String> dropdown = new Dropdown<>(String.class, options);
        dropdown.setValue(state.holder);
        dropdown.onChange(value -> state.holder = value);
        dropdown.hint("Shows a part with a socket this part plugs into, which isn't saved");
        state.bar.add(new Label("Fit into").textColor("text_dim"));
        state.bar.add(dropdown);
    }

    private static ItemStack stackOf(PartType type) {
        PartType registered = PartTypes.get(type.id());
        return registered == null ? ItemStack.EMPTY : registered.newStack();
    }

    private static SlotSpec socketFor(PartType holder, PartType child, ItemStack stack) {
        for (SlotSpec spec : ThingSlots.all(holder)) {
            if (spec.kind == SlotKind.SOCKET && !spec.accepts.isEmpty() && ThingAttachments.accepts(spec, child, stack)) {
                return spec;
            }
        }
        return null;
    }

    @Override
    public void draw(PreviewScene scene, PoseStack pose, MultiBufferSource buffers) {
        State state = state(scene);
        PartType type = scene.type();
        if (type == null || scene.mode() == PreviewScene.Mode.ENTITY) {
            return;
        }
        for (SlotSpec spec : ThingSlots.all(type)) {
            PartType sample = typeOf(state.samples.get(spec.id));
            if (sample != null && spec.kind == SlotKind.SOCKET) {
                drawThing(thing(state, sample), Thing.slotFrame(spec, Pose.IDENTITY, sample), pose, buffers);
            }
        }
        PartType holder = typeOf(state.holder);
        if (holder == null) {
            return;
        }
        SlotSpec socket = socketFor(holder, type, stackOf(type));
        if (socket == null) {
            return;
        }
        PointSpec attachment = ThingAttachments.matching(socket, type);
        Matrix4f frame = attachment == null ? new Matrix4f() : ThingAttachments.frame(attachment);
        frame.mul(new Matrix4f(Thing.slotFrame(socket, Pose.IDENTITY)).invert());
        drawThing(thing(state, holder), frame, pose, buffers);
    }

    private static PartType typeOf(String id) {
        return id == null || id.equals(NONE) ? null : PartTypes.get(ResourceLocation.tryParse(id));
    }

    private static Thing thing(State state, PartType type) {
        return state.things.computeIfAbsent(type.id().toString(), id -> new Thing(UUID.randomUUID(), type, type.newStack()));
    }

    private static void drawThing(Thing thing, Matrix4f frame, PoseStack pose, MultiBufferSource buffers) {
        pose.pushPose();
        pose.mulPose(frame);
        pose.scale(16, 16, 16);
        PartRenderers.draw(thing, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelLook.NONE);
        pose.popPose();
    }
}
