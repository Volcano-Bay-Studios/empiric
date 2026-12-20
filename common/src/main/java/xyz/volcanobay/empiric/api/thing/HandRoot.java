package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.system.HeldThings;

import java.util.Collection;

/**
 * A player's hand, as the root of the thing held in it. The thing is live while its stack is in the hand, and the
 * stack keeps the saved copy, which is brought up to date whenever the stack is copied, leaves the hand or the player
 * is saved. Nothing is saved with the root itself.
 */
public final class HandRoot implements ThingRoot {

    /**
     * The slot names {@code ThingEvents.EnteredRoot} and {@code LeftRoot} give for the hands.
     */
    public static final String MAIN_HAND = "hand:main";
    public static final String OFF_HAND = "hand:off";

    private final Player player;
    private final InteractionHand hand;

    public HandRoot(Player player, InteractionHand hand) {
        this.player = player;
        this.hand = hand;
    }

    public Player player() {
        return player;
    }

    public InteractionHand hand() {
        return hand;
    }

    public String slot() {
        return hand == InteractionHand.MAIN_HAND ? MAIN_HAND : OFF_HAND;
    }

    @Override
    public Level level() {
        return player.level();
    }

    @Override
    public BlockPos anchor() {
        return player.blockPosition();
    }

    @Override
    public boolean reachableBy(Player other) {
        return player == other;
    }

    @Override
    public Collection<ServerPlayer> viewers() {
        return EntityAttachment.of(player).viewers();
    }

    /**
     * Roughly where the hand is, beside the eyes on the hand's side, a little ahead, turned with the body, with the thing's held attachment on it.
     */
    @Override
    public Matrix4f toBlockMatrix(Thing top) {
        boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        Vec3 eyes = player.getEyePosition().subtract(Vec3.atLowerCornerOf(anchor()));
        float yaw = (float) Math.toRadians(-player.getYRot());
        Matrix4f matrix = new Matrix4f().translate((float) eyes.x * 16, (float) eyes.y * 16 - 6, (float) eyes.z * 16).rotateY(yaw);
        matrix.translate(right ? -5 : 5, 0, 6);
        return ThingAttachments.toHand(matrix, top.type());
    }

    /**
     * Writes the thing's saved copy into the stack straight away, since its children changed.
     */
    @Override
    public void changed() {
        if (!level().isClientSide) {
            HeldThings.checkpoint(player, hand);
        }
    }
}
