package xyz.volcanobay.empiric.mixin;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.Empiric;

// Dev and test runs only. A chunk whose unload keeps waiting for it to be ready to save hangs the server's stop at
// "Saving worlds", so after many retries this logs what the chunk still waits for
@Mixin(ChunkMap.class)
public class ChunkMapUnloadGuardMixin {

    @Unique
    private static final int empiric$REPORT_AT = 20000;

    @Shadow
    @Final
    ServerLevel level;

    @Unique
    private final Long2IntOpenHashMap empiric$retries = new Long2IntOpenHashMap();

    @Inject(method = "scheduleUnload", at = @At("HEAD"))
    private void empiric$countRetries(long chunkPos, ChunkHolder holder, CallbackInfo ci) {
        if (holder.isReadyForSaving()) {
            empiric$retries.remove(chunkPos);
            return;
        }
        int retries = empiric$retries.addTo(chunkPos, 1) + 1;
        if (retries != empiric$REPORT_AT) {
            return;
        }
        ChunkAccess latest = holder.getLatestChunk();
        Empiric.LOGGER.error("Chunk {} in {} retried its unload {} times. Generation refs {}, save sync done {}, full {}, ticking {}, entity ticking {}, ticket level {}, latest {}",
                new ChunkPos(chunkPos), level.dimension().location(), retries, holder.getGenerationRefCount(), holder.getSaveSyncFuture().isDone(),
                holder.getFullChunkFuture().isDone(), holder.getTickingChunkFuture().isDone(), holder.getEntityTickingChunkFuture().isDone(),
                holder.getTicketLevel(), latest == null ? "none" : latest.getClass().getSimpleName() + " " + latest.getPersistedStatus());
    }
}
