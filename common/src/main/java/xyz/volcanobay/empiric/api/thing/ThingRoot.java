package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;

import java.util.Collection;

/**
 * Where a top-level thing lives and is saved.
 */
public interface ThingRoot {

    double REACH_SLACK = 2;

    /**
     * @return Whether the block is within a player's reach, with some slack
     */
    static boolean within(Player player, BlockPos at) {
        double range = player.blockInteractionRange() + REACH_SLACK;
        return player.getEyePosition().distanceToSqr(at.getCenter()) <= range * range;
    }

    Level level();

    BlockPos anchor();

    /**
     * @return The players that get the modules of the things here
     */
    Collection<ServerPlayer> viewers();

    /**
     * @return A new matrix from the top thing's own pixels to the pixels of the block that holds it
     */
    Matrix4f toBlockMatrix(Thing top);

    /**
     * Saves and resyncs the structure of the things here.
     */
    void changed();

    /**
     * @return Whether the player can reach the things here
     */
    default boolean reachableBy(Player player) {
        return within(player, anchor());
    }
}
