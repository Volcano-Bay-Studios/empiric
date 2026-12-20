package xyz.volcanobay.empiric.api.part.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.part.OrientedBox;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Selection;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.ControlTarget;
import xyz.volcanobay.empiric.api.thing.ThingAim;
import xyz.volcanobay.empiric.api.thing.ThingClientOptions;
import xyz.volcanobay.empiric.api.thing.ThingTarget;
import xyz.volcanobay.empiric.client.ControlClient;

import java.util.List;

public final class PartOutline {

    private PartOutline() {
    }

    /**
     * @return Whether the aimed-at piece's outline was drawn, so the default outline should be skipped
     */
    public static boolean render(PoseStack pose, VertexConsumer consumer, Entity entity, double camX, double camY, double camZ, BlockPos pos) {
        Player player = player(entity, pos);
        if (player == null) {
            return false;
        }
        Vec3 from = player.getEyePosition();
        ControlTarget control = ControlClient.aimed();
        boolean controlAimed = control != null && control.entity() == null && ThingClientOptions.outline();
        ThingTarget target = controlAimed ? null : ThingAim.pick(player.level(), from, from.add(player.getViewVector(1.0f).scale(player.blockInteractionRange() + 1)));
        List<OrientedBox> outline;
        BlockPos block = pos;
        if (controlAimed) {
            outline = List.of(control.box());
            block = control.block();
        } else if (target != null) {
            outline = List.of(target.box());
            block = target.block();
        } else {
            Selection selection = selection(player, pos);
            if (selection == null) {
                return false;
            }
            outline = selection.outline();
        }
        draw(pose, consumer, outline, block, camX, camY, camZ);
        return true;
    }

    /**
     * @return Whether the outline of what is aimed at on the block thing at {@code pos} was drawn, so the default outline should be skipped
     */
    public static boolean renderBlockThing(PoseStack pose, VertexConsumer consumer, Entity entity, double camX, double camY, double camZ, BlockPos pos) {
        if (!ThingClientOptions.outline() || !(entity instanceof Player player) || BlockThings.root(player.level(), pos) == null) {
            return false;
        }
        Vec3 from = player.getEyePosition();
        ControlTarget control = ControlClient.aimed();
        OrientedBox box = null;
        if (control != null && control.entity() == null && control.block().equals(pos)) {
            box = control.box();
        } else {
            ThingTarget target = ThingAim.pick(player.level(), from, from.add(player.getViewVector(1.0f).scale(player.blockInteractionRange() + 1)));
            if (target != null && target.entity() == null && target.block().equals(pos)) {
                box = target.box();
            }
        }
        if (box == null) {
            return false;
        }
        draw(pose, consumer, List.of(box), pos, camX, camY, camZ);
        return true;
    }

    private static void draw(PoseStack pose, VertexConsumer consumer, List<OrientedBox> outline, BlockPos block, double camX, double camY, double camZ) {
        PoseStack.Pose last = pose.last();
        Vec3 offset = new Vec3(block.getX() - camX, block.getY() - camY, block.getZ() - camZ);
        for (Vec3[] edge : OrientedBox.outlineEdges(outline)) {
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

    private static @Nullable Player player(Entity entity, BlockPos pos) {
        if (!(entity instanceof Player player) || !(Minecraft.getInstance().hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(pos)) {
            return null;
        }
        if (!Parts.isPart(player.level(), hit)) {
            return null;
        }
        return player;
    }

    private static @Nullable Selection selection(Player player, BlockPos pos) {
        return Selection.of(OctLevel.get(player.level()), pos, player, (BlockHitResult) Minecraft.getInstance().hitResult);
    }
}
