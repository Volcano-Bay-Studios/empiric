package xyz.volcanobay.empiric.api.attachment;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.module.Side;

import java.util.Collection;
import java.util.List;

public interface WorldAttachment extends Attachment {

    Level level();

    /**
     * The players that get this attachment's modules. Null if there are none to list.
     */
    Collection<ServerPlayer> viewers();

    /**
     * Sends to {@link #viewers()}, as they are when it sends.
     */
    default PacketTarget syncTarget() {
        return payload -> {
            Collection<ServerPlayer> viewers = viewers();
            if (viewers != null) {
                for (ServerPlayer player : List.copyOf(viewers)) {
                    PacketTarget.player(player).trySend(payload);
                }
            }
        };
    }

    @Override
    default Side side() {
        Level level = level();
        if (level == null) {
            return Side.NONE;
        }
        return level.isClientSide ? Side.CLIENT : Side.SERVER;
    }

    default Vec3 position() {
        return null;
    }

    static Collection<ServerPlayer> trackingChunk(Level level, ChunkPos chunk) {
        return ((ServerLevel) level).getChunkSource().chunkMap.getPlayers(chunk, false);
    }

    static Collection<ServerPlayer> trackingChunk(Level level, BlockPos pos) {
        return trackingChunk(level, new ChunkPos(pos));
    }
}
