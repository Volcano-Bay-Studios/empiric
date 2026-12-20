package xyz.volcanobay.empiric.system;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.heat.SubLevelHeatMapManager;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.SubLevelAttachment;
import xyz.volcanobay.empiric.api.attachment.SubLevelSplit;
import xyz.volcanobay.empiric.api.behavior.SplitBehavior;
import xyz.volcanobay.empiric.api.move.BlockMove;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleSystem;

import java.util.*;

/**
 * Runs {@link SubLevelAttachment}s. Only touched when Sable is installed.
 * Sublevel lifecycle track sublevel load state. Writes on read.
 */
public final class SubLevelModuleSystem {

    private static int loading;
    /**
     * Blocks Sable is about to assemble into a split-off sub-level, claimed by the next sub-level added.
     */
    private static PendingSplit pending;
    /**
     * Splits waiting for the container tick, so the blocks have moved before {@link SplitBehavior}s hear about them.
     */
    private static final List<Queued> SPLITS = new ArrayList<>();
    /**
     * World blocks assembled into new sub-levels, waiting for the container tick to put their carried data in the plot.
     */
    private static final List<Assembled> ASSEMBLIES = new ArrayList<>();

    private SubLevelModuleSystem() {
    }

    static void clear() {
        pending = null;
        loading = 0;
        SPLITS.clear();
        ASSEMBLIES.clear();
    }

    public static void bootstrap() {
        SableEventPlatform.INSTANCE.onSubLevelContainerReady((level, container) -> container.addObserver(new Observer()));
        SubLevelHeatMapManager.addSplitListener(SubLevelModuleSystem::splitting);
    }

    public static void registerAttachment(ModuleSystem modules) {
        modules.registerAttachment(SubLevelAttachment.TYPE);
    }

    public static void beginLoad() {
        loading++;
    }

    public static void endLoad(@Nullable ServerSubLevel subLevel) {
        loading--;
        if (subLevel == null || subLevel.isRemoved()) {
            return;
        }
        SubLevelAttachment attachment = SubLevelAttachment.of(subLevel);
        CompoundTag data = subLevel.getUserDataTag();
        if (data != null) {
            WorldModuleSystem.read(attachment, data);
        }
        WorldModuleSystem.activate(attachment);
    }

    public static void save(ServerSubLevel subLevel) {
        CompoundTag data = subLevel.getUserDataTag();
        CompoundTag target = data == null ? new CompoundTag() : data;
        WorldModuleSystem.save(SubLevelAttachment.of(subLevel), target);
        if (data == null && !target.isEmpty()) {
            subLevel.setUserDataTag(target);
        }
    }

    private static void added(SubLevel subLevel) {
        if (loading > 0 && subLevel instanceof ServerSubLevel) {
            return;
        }
        WorldModuleSystem.activate(SubLevelAttachment.of(subLevel));
        if (pending != null && subLevel instanceof ServerSubLevel && subLevel.getLevel() == pending.from().getLevel()) {
            SPLITS.add(new Queued(new SubLevelSplit(SubLevelAttachment.of(pending.from()), SubLevelAttachment.of(subLevel), pending.blocks()), pending.carried()));
            pending = null;
        }
    }

    private static void splitting(Level level, BoundingBox3ic bounds, Collection<BlockPos> blocks) {
        pending = null;
        if (level.isClientSide || blocks.isEmpty()) {
            return;
        }
        BlockPos anchor = blocks.iterator().next();
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        LevelPlot plot = container == null ? null : container.getPlot(SectionPos.blockToSectionCoord(anchor.getX()), SectionPos.blockToSectionCoord(anchor.getZ()));
        if (plot != null) {
            pending = new PendingSplit(plot.getSubLevel(), List.copyOf(blocks), BlockMoveSystem.capture(level, blocks));
        }
    }

    /**
     * Takes what the {@link xyz.volcanobay.empiric.api.move.BlockCarrier}s keep for blocks Sable is about to assemble
     * into a new sub-level. Returns null for a split, which {@link #splitting} already took, and for no blocks.
     */
    @Nullable
    public static BlockMoveSystem.Captured assembling(ServerLevel level, Iterable<BlockPos> blocks) {
        if (pending != null) {
            return null;
        }
        List<BlockPos> moving = new ArrayList<>();
        blocks.forEach(moving::add);
        return moving.isEmpty() ? null : BlockMoveSystem.capture(level, moving);
    }

    /**
     * Queues what {@link #assembling} took to be put at the blocks' places in the new sub-level's plot on the next
     * container tick, as splits are. Sable puts {@code anchor} at the plot's centre block and keeps the rest around it
     * unturned.
     */
    public static void assembled(@Nullable ServerSubLevel subLevel, BlockPos anchor, Iterable<BlockPos> blocks, @Nullable BlockMoveSystem.Captured carried) {
        if (carried == null || subLevel == null) {
            return;
        }
        BlockPos target = subLevel.getPlot().getCenterBlock();
        Set<BlockPos> moved = new HashSet<>();
        blocks.forEach(pos -> moved.add(pos.immutable()));
        Level level = subLevel.getLevel();
        ASSEMBLIES.add(new Assembled(subLevel, new BlockMove(level, level, moved, pos -> target.offset(pos.subtract(anchor))), carried));
    }

    private static void fireAssemblies(SubLevelContainer container) {
        Iterator<Assembled> iterator = ASSEMBLIES.iterator();
        while (iterator.hasNext()) {
            Assembled assembled = iterator.next();
            if (assembled.into().getLevel() != container.getLevel()) {
                continue;
            }
            iterator.remove();
            if (!assembled.into().isRemoved()) {
                assembled.carried().restore(assembled.move());
            }
        }
    }

    private static void fireSplits(SubLevelContainer container) {
        Iterator<Queued> iterator = SPLITS.iterator();
        while (iterator.hasNext()) {
            Queued queued = iterator.next();
            SubLevelSplit split = queued.split();
            if (split.from().subLevel().getLevel() != container.getLevel()) {
                continue;
            }
            iterator.remove();
            if (!split.into().subLevel().isRemoved()) {
                queued.carried().restore(split.move());
            }
            if (!split.from().isActive() || !split.into().isActive()) {
                continue;
            }
            split.from().modules().forEach(module -> {
                if (module instanceof SplitBehavior behavior && module.isAttached()) {
                    behavior.onSplit(split);
                }
            });
        }
    }

    private static void removed(SubLevel subLevel, SubLevelRemovalReason reason) {
        SubLevelAttachment attachment = SubLevelAttachment.of(subLevel);
        if (!attachment.isActive()) {
            return;
        }
        if (reason == SubLevelRemovalReason.REMOVED && subLevel instanceof ServerSubLevel) {
            EmpiricCore.modules().detachAll(attachment);
        } else {
            EmpiricCore.modules().unload(attachment);
        }
        attachment.synced().clear();
        attachment.active(false);
    }

    private static void tick(SubLevelContainer container) {
        if (!ASSEMBLIES.isEmpty()) {
            fireAssemblies(container);
        }
        if (!SPLITS.isEmpty()) {
            fireSplits(container);
        }
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (!(subLevel instanceof ServerSubLevel server) || subLevel.isRemoved()) {
                continue;
            }
            SubLevelAttachment attachment = SubLevelAttachment.of(subLevel);
            if (!attachment.isActive()) {
                continue;
            }
            Collection<UUID> tracking = server.getTrackingPlayers();
            Set<UUID> synced = attachment.synced();
            synced.retainAll(tracking);
            for (UUID id : tracking) {
                if (synced.add(id) && server.getLevel().getPlayerByUUID(id) instanceof ServerPlayer player) {
                    ModuleSyncSystem.syncTo(player, attachment);
                }
            }
        }
    }

    private record PendingSplit(SubLevel from, List<BlockPos> blocks, BlockMoveSystem.Captured carried) {
    }

    private record Queued(SubLevelSplit split, BlockMoveSystem.Captured carried) {
    }

    private record Assembled(ServerSubLevel into, BlockMove move, BlockMoveSystem.Captured carried) {
    }

    private static final class Observer implements SubLevelObserver {

        @Override
        public void onSubLevelAdded(SubLevel subLevel) {
            added(subLevel);
        }

        @Override
        public void onSubLevelRemoved(SubLevel subLevel, SubLevelRemovalReason reason) {
            removed(subLevel, reason);
        }

        @Override
        public void tick(SubLevelContainer container) {
            SubLevelModuleSystem.tick(container);
        }
    }
}
