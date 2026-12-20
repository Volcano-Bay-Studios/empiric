package xyz.volcanobay.empiric.client.studio.preview.builtin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewCamera;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewTools;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdits;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.studio.preview.PreviewValues;
import xyz.volcanobay.empiric.api.thing.ThingAttachments;
import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.DataTreeEditor;
import xyz.volcanobay.empiric.core.ui.widget.Label;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Shows a handheld part in a player's right hand, with its grip, rotation and foregrip to edit. Turned on with the
 * {@code held} flag.
 */
public final class HoldPreview implements PreviewContributor {

    /**
     * The scene flag that shows the part held.
     */
    public static final String HELD = "held";
    private static final int HOLD_COLOR = 0xFFFF8CC6;

    private PlayerModel<LivingEntity> wideArm;
    private PlayerModel<LivingEntity> slimArm;

    private static final class State {
        private Widget bar;
        private boolean canHold;
        private boolean filled;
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
        PartType type = scene.type();
        state.canHold = scene.mode() == PreviewScene.Mode.PART && (PartModules.HANDHELD.get(type) != null || PartModules.HOLD.get(type) != null || ThingAttachments.get(type, ThingAttachments.HELD) != null);
        if (state.canHold != state.filled) {
            state.filled = state.canHold;
            if (!state.canHold) {
                scene.flag(HELD, false);
            }
            fillBar(scene, state);
        }
        if (!state.canHold || !scene.flag(HELD)) {
            return;
        }
        out.accept(new PreviewItem(attachmentPath(type, ThingAttachments.HELD), "grip", ThingAttachments.heldFrame(type), PartModulePreviews.centred(1.5, 1.5, 1.5), HOLD_COLOR, PreviewEdits.HELD, null));
        PointSpec foregrip = ThingAttachments.get(type, ThingAttachments.FOREGRIP);
        if (foregrip != null) {
            out.accept(new PreviewItem(attachmentPath(type, ThingAttachments.FOREGRIP), "foregrip", ThingAttachments.frame(foregrip), PartModulePreviews.centred(1.5, 1.5, 1.5), HOLD_COLOR, PreviewEdits.SOCKET, null));
        }
    }

    private static List<String> listPath() {
        return List.of("modules", PartModules.ATTACHMENTS.id(), "attachments");
    }

    private static int indexOf(PartType type, String id) {
        List<PointSpec> attachments = ThingAttachments.attachments(type);
        for (int i = 0; i < attachments.size(); i++) {
            if (attachments.get(i).id.equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private static List<String> attachmentPath(PartType type, String id) {
        int index = indexOf(type, id);
        return List.of("modules", PartModules.ATTACHMENTS.id(), "attachments", Integer.toString(index < 0 ? ThingAttachments.attachments(type).size() : index));
    }

    private void fillBar(PreviewScene scene, State state) {
        Widget bar = state.bar;
        if (bar == null) {
            return;
        }
        bar.clear();
        if (!state.canHold) {
            return;
        }
        bar.add(new Label("Hold").textColor("text_dim"));
        Button toggle = new Button("Held").onPress(() -> toggleHeld(scene));
        toggle.watch(() -> scene.flag(HELD), on -> toggle.flat(!on));
        toggle.flat(!scene.flag(HELD));
        toggle.hint("Shows the part in a player's right hand, and its grip, rotation and foregrip to edit");
        bar.add(toggle);
        bar.add(new Button("First person").onPress(() -> firstPerson(scene)).hint("Looks along the hand from behind and above it"));
        bar.add(new Button("Foregrip").onPress(() -> toggleForegrip(scene)).hint("Adds or removes the point a second hand holds"));
    }

    private void toggleHeld(PreviewScene scene) {
        boolean held = !scene.flag(HELD);
        scene.flag(HELD, held);
        scene.rebuild();
        if (held && scene.type() != null) {
            scene.camera().target().set(handFrame(scene.type()).transformPosition(new Vector3f(0, 0, 4), new Vector3f()).div(16));
        }
    }

    private static Matrix4f handFrame(PartType type) {
        return ThingAttachments.toHand(new Matrix4f(), type).invert();
    }

    private void firstPerson(PreviewScene scene) {
        if (scene.type() == null) {
            return;
        }
        scene.flag(HELD, true);
        scene.rebuild();
        Matrix4f hand = handFrame(scene.type());
        Vector3f forward = hand.transformDirection(new Vector3f(0, 0, 1)).normalize();
        Vector3f up = hand.transformDirection(new Vector3f(0, 1, 0)).normalize();
        Vector3f back = new Vector3f(forward).negate().add(up.mul(0.4f)).normalize();
        PreviewCamera camera = scene.camera();
        camera.yaw((float) Math.toDegrees(Math.atan2(back.x, back.z)));
        camera.pitch(Math.clamp((float) Math.toDegrees(Math.asin(back.y)), -89, 89));
        camera.target().set(hand.transformPosition(new Vector3f(0, 0, 6), new Vector3f()).div(16));
        camera.distance(0.9f);
    }

    private void toggleForegrip(PreviewScene scene) {
        StudioDocument document = scene.document();
        PartType type = scene.type();
        if (document == null || !document.writable() || type == null) {
            return;
        }
        List<String> path = listPath();
        DataNode current = document.effective(path);
        DataNode next = current == null || !current.isArray() ? DataNode.array() : current.copy();
        int index = indexOf(type, ThingAttachments.FOREGRIP);
        if (index >= 0) {
            document.set(path, DataNode.withoutElement(next, index));
            return;
        }
        Vector3f grip = ThingAttachments.heldFrame(type).getTranslation(new Vector3f());
        DataNode foregrip = DataNode.object();
        foregrip.put("id", DataNode.of(ThingAttachments.FOREGRIP));
        foregrip.put("x", PreviewValues.clean(grip.x));
        foregrip.put("y", PreviewValues.clean(grip.y));
        foregrip.put("z", PreviewValues.clean(grip.z + type.depth() / 3f));
        next.add(foregrip);
        document.set(path, next);
    }

    // The part stays where it is and the arm is placed around it, which is the part in the hand seen from the part.
    @Override
    public void draw(PreviewScene scene, PoseStack pose, MultiBufferSource buffers) {
        if (!state(scene).canHold || !scene.flag(HELD) || scene.type() == null) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        PlayerSkin skin = player == null ? DefaultPlayerSkin.get(new UUID(0, 0)) : player.getSkin();
        boolean slim = skin.model() == PlayerSkin.Model.SLIM;
        PlayerModel<LivingEntity> model = armModel(slim);
        Matrix4f hand = handFrame(scene.type());
        hand.translate(0, 0, -10).rotateX((float) Math.toRadians(90)).translate(slim ? 0.5f : 1, 0, 0);
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityTranslucent(skin.texture()));
        pose.pushPose();
        pose.mulPose(hand.scale(16));
        model.rightArm.render(pose, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        model.rightSleeve.render(pose, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    private PlayerModel<LivingEntity> armModel(boolean slim) {
        PlayerModel<LivingEntity> model = slim ? slimArm : wideArm;
        if (model == null) {
            model = new PlayerModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim);
            model.rightArm.setPos(0, 0, 0);
            model.rightSleeve.setPos(0, 0, 0);
            if (slim) {
                slimArm = model;
            } else {
                wideArm = model;
            }
        }
        return model;
    }
}
