package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.attachment.OctAttachment;
import xyz.volcanobay.empiric.api.move.BlockCarrier;
import xyz.volcanobay.empiric.api.move.BlockMove;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.oct.FullOctBlock;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class OctModuleSystem {

    public static final SpatialModuleStore<OctAttachment> STORE = new SpatialModuleStore<>("empiric:octs", () -> EmpiricAttachments.OCT,
            (level, entry) -> new OctAttachment(level, new OctPos(BlockPos.of(entry.getLong("pos")), entry.getByte("octant"))),
            (attachment, entry) -> {
                entry.putLong("pos", attachment.pos().pos().asLong());
                entry.putByte("octant", attachment.pos().octant());
            });

    @Register("oct_modules")
    public static final BlockCarrier<Map<OctPos, byte[]>> CARRIER = BlockCarrier.of(OctModuleSystem::capture, OctModuleSystem::carry);

    private OctModuleSystem() {
    }

    private static Map<OctPos, byte[]> capture(Level level, Set<BlockPos> blocks) {
        if (STORE.isEmpty(level)) {
            return null;
        }
        Map<OctPos, byte[]> saved = new HashMap<>();
        for (BlockPos pos : blocks) {
            if (!(level.getBlockState(pos).getBlock() instanceof FullOctBlock)) {
                continue;
            }
            for (int octant = 0; octant < 8; octant++) {
                OctAttachment attachment = find(level, new OctPos(pos, octant));
                if (attachment != null && attachment.modules().hasModules()) {
                    saved.put(attachment.pos(), WorldModuleSystem.encode(attachment));
                }
            }
        }
        return saved.isEmpty() ? null : saved;
    }

    private static void carry(BlockMove move, Map<OctPos, byte[]> saved) {
        WorldModuleSystem.withLevel(move.to(), () -> {
            saved.forEach((pos, bytes) -> {
                OctAttachment attachment = get(move.to(), move.newPos(pos));
                WorldModuleSystem.replace(attachment, bytes);
                prune(attachment);
            });
            return null;
        });
    }

    public static void bootstrap() {
    }

    public static OctAttachment find(Level level, OctPos pos) {
        return STORE.find(level, pos.getLongX(), pos.getLongY(), pos.getLongZ());
    }

    public static OctAttachment get(Level level, OctPos pos) {
        return STORE.getOrTrack(level, pos.getLongX(), pos.getLongY(), pos.getLongZ(), () -> new OctAttachment(level, pos));
    }

    public static void prune(OctAttachment attachment) {
        STORE.prune(attachment);
    }

    public static void octChanged(Level level, OctPos pos, BlockState oldState, BlockState newState) {
        STORE.stateChanged(find(level, pos), () -> get(level, pos), oldState, newState);
    }

    public static void blockChanged(Level level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (!(oldState.getBlock() instanceof FullOctBlock) || newState.getBlock() instanceof FullOctBlock || STORE.isEmpty(level)) {
            return;
        }
        ModuleSystem modules = EmpiricCore.modules();
        for (int octant = 0; octant < 8; octant++) {
            OctAttachment attachment = find(level, new OctPos(pos, octant));
            if (attachment != null) {
                modules.detachAll(attachment);
                attachment.modules().clearDormant();
                prune(attachment);
            }
        }
    }
}
