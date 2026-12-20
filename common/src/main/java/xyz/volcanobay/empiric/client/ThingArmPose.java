package xyz.volcanobay.empiric.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.thing.ThingAttachments;
import xyz.volcanobay.empiric.api.thing.ThingReach;

public final class ThingArmPose {

    private static final float MODEL_ORIGIN_HEIGHT = 24;

    private ThingArmPose() {
    }

    public static void reachForeGrip(HumanoidModel<?> model, LivingEntity entity) {
        if (!(entity instanceof Player player)) {
            return;
        }
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        for (InteractionHand hand : InteractionHand.values()) {
            if (!player.getItemInHand(hand).isEmpty()) {
                continue;
            }
            Matrix4d target = ThingReach.target(player, ThingAttachments.FOREGRIP, partialTick);
            if (target == null) {
                return;
            }
            HumanoidArm side = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
            pointAt(side == HumanoidArm.RIGHT ? model.rightArm : model.leftArm, player, target, partialTick);
        }
    }

    private static void pointAt(ModelPart arm, Player player, Matrix4d target, float partialTick) {
        double x = Mth.lerp(partialTick, player.xo, player.getX());
        double y = Mth.lerp(partialTick, player.yo, player.getY());
        double z = Mth.lerp(partialTick, player.zo, player.getZ());
        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        Vector3d local = target.getTranslation(new Vector3d()).sub(x, y, z).rotateY(Math.toRadians(bodyYaw)).mul(16 / player.getScale());
        Vector3d direction = new Vector3d(local.x - arm.x, MODEL_ORIGIN_HEIGHT - local.y - arm.y, -local.z - arm.z);
        if (direction.lengthSquared() < 1.0E-6) {
            return;
        }
        direction.normalize();
        double pitch = Math.acos(Math.clamp(direction.y, -1, 1));
        double yaw = Math.atan2(direction.x, direction.z);
        if (Math.abs(yaw) > Math.PI / 2) {
            pitch = -pitch;
            yaw -= Math.copySign(Math.PI, yaw);
        }
        arm.xRot = (float) pitch;
        arm.yRot = (float) yaw;
        arm.zRot = 0;
    }
}
