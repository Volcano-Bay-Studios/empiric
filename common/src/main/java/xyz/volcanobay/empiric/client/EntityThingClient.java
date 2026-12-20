package xyz.volcanobay.empiric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.part.OrientedBox;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.client.PartRenderer;
import xyz.volcanobay.empiric.api.part.client.PartRenderers;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.BodyPoints;
import xyz.volcanobay.empiric.api.thing.ControlTarget;
import xyz.volcanobay.empiric.api.thing.EntityThingRoot;
import xyz.volcanobay.empiric.api.thing.EntityThings;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingClientOptions;
import xyz.volcanobay.empiric.api.thing.ThingAim;
import xyz.volcanobay.empiric.api.thing.ThingTarget;
import xyz.volcanobay.empiric.api.thing.ThingUse;
import xyz.volcanobay.empiric.networking.packet.ThingUseC2SPacket;

import java.util.List;
import java.util.Map;

/**
 * Draws the things on the body points of entities, outlines the one the player aims at, and sends the use of one to
 * the server.
 */
public final class EntityThingClient {

    private static @Nullable ThingTarget aimed;

    private EntityThingClient() {
    }

    /**
     * Called after an entity is drawn, with the pose at the camera and {@code x, y, z} the entity's drawn position
     * relative to it.
     */
    public static void render(Entity entity, double x, double y, double z, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        EntityThingRoot root = EntityThings.find(entity);
        ThingTarget target = aimed;
        ControlTarget control = ControlClient.aimed();
        boolean outlined = target != null && target.entity() == entity && ThingClientOptions.outline();
        boolean controlOutlined = control != null && control.entity() == entity && ThingClientOptions.outline();
        if ((root == null || root.isEmpty()) && !outlined && !controlOutlined) {
            return;
        }
        if (entity == Minecraft.getInstance().getCameraEntity() && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            return;
        }
        pose.pushPose();
        pose.translate(x, y, z);
        if (root != null) {
            for (Map.Entry<String, Thing> entry : root.all().entrySet()) {
                Thing top = entry.getValue();
                SlotSpec point = BodyPoints.get(entity, entry.getKey());
                if (point != null && point.hidden) {
                    continue;
                }
                Matrix4f matrix = root.toEntity(top, partialTick);
                pose.pushPose();
                pose.mulPose(new Matrix4f(matrix).setTranslation(matrix.m30() / 16f, matrix.m31() / 16f, matrix.m32() / 16f));
                PartRenderers.of(top.type()).render(Piece.viewOf(top), pose, light, OverlayTexture.NO_OVERLAY, true);
                PartRenderer.renderChildren(top, pose, light, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
        }
        pose.popPose();
        if (outlined) {
            outline(target.box(), target.block(), entity, x, y, z, partialTick, pose, buffers);
        }
        if (controlOutlined) {
            outline(control.box(), control.block(), entity, x, y, z, partialTick, pose, buffers);
        }
    }

    private static void outline(OrientedBox box, BlockPos blockPos, Entity entity, double x, double y, double z, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        Vec3 lerped = entity.getPosition(partialTick);
        Vec3 block = Vec3.atLowerCornerOf(blockPos);
        Vec3 offset = new Vec3(x, y, z).add(block.subtract(lerped));
        VertexConsumer consumer = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose last = pose.last();
        for (Vec3[] edge : OrientedBox.outlineEdges(List.of(box))) {
            Vec3 a = edge[0].scale(1 / 16.0).add(offset);
            Vec3 b = edge[1].scale(1 / 16.0).add(offset);
            if (a.distanceToSqr(b) < 1.0E-10) {
                continue;
            }
            Vec3 normal = b.subtract(a).normalize();
            consumer.addVertex(last, (float) a.x, (float) a.y, (float) a.z).setColor(0, 0, 0, 0.4f).setNormal(last, (float) normal.x, (float) normal.y, (float) normal.z);
            consumer.addVertex(last, (float) b.x, (float) b.y, (float) b.z).setColor(0, 0, 0, 0.4f).setNormal(last, (float) normal.x, (float) normal.y, (float) normal.z);
        }
    }

    /**
     * Finds what on an entity's body the player aims at, once a tick.
     */
    public static void tick() {
        aimed = pick(Minecraft.getInstance());
    }

    private static @Nullable ThingTarget pick(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return null;
        }
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getViewVector(1.0f).scale(player.blockInteractionRange()));
        ThingTarget target = ThingAim.pick(minecraft.level, from, to);
        if (target == null) {
            return null;
        }
        boolean onBlockThing = target.entity() == null && BlockThings.root(minecraft.level, target.block()) != null;
        if (target.entity() == null && !onBlockThing) {
            return null;
        }
        if (ThingAim.hides(minecraft.level, minecraft.hitResult, from, target.block(), target.entity(), target.distance(), false)) {
            return null;
        }
        return target;
    }

    /**
     * Sends the use to the server if the player aims at something on an entity's body that will take it.
     *
     * @return Whether the use was taken, so vanilla does nothing with it
     */
    public static boolean use() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!ThingClientOptions.use()) {
            return false;
        }
        ThingTarget target = pick(minecraft);
        if (player == null || target == null) {
            return false;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            if (ThingUse.predicts(target, player.getItemInHand(hand))) {
                PacketTarget.server().send(new ThingUseC2SPacket(hand.ordinal()));
                player.swing(hand);
                return true;
            }
        }
        return false;
    }
}
