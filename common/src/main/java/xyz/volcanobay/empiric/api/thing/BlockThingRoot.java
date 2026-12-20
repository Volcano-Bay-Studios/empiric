package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.behavior.NetworkBehavior;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.event.BlockEvents;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.module.SaveHook;
import xyz.volcanobay.empiric.api.module.SpatialModuleType;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.module.Subscribe;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.system.ThingSystem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The thing a full block is, for a block registered with {@link BlockThings#register}. It is a block module, so it is
 * saved with the chunk, carried when the block moves (Sable assembly included) and dropped when the block changes. The
 * block's thing moves as anywhere else, through {@link ThingPlace.AsBlock}, as do things in its slots. Get it with
 * {@link BlockThings#root} or the block's thing with {@link BlockThings#find}.
 */
public final class BlockThingRoot extends Module<BlockAttachment> implements ThingRoot, SaveHook, NetworkBehavior {

    @Register("block_thing")
    public static final SpatialModuleType<BlockThingRoot, BlockAttachment, BlockPos> TYPE = SpatialModuleType.BLOCK.builder(BlockThingRoot.class, BlockThingRoot::new)
            .autoAttach(attachment -> !attachment.level().isClientSide() && BlockThings.typeOf(attachment.state()) != null && DataBlock.corePos(attachment.state(), attachment.pos()).equals(attachment.pos()))
            .build();

    // The whole tree with the modules of its things, written just before the chunk saves
    @Data(sync = false)
    private CompoundTag saved = new CompoundTag();
    // The tree without module data, which clients build their copy from
    @Data(save = false)
    private CompoundTag shape = new CompoundTag();

    // Client roots whose block thing is built, for drawing the things in their slots
    private static final Set<BlockThingRoot> CLIENT = ConcurrentHashMap.newKeySet();

    private @Nullable Thing thing;
    // The shape the client's copy was last built from
    private @Nullable CompoundTag built;
    private int lastPower = -1;

    /**
     * @return The block's thing, or null if the block isn't registered or a client hasn't heard of it yet
     */
    public @Nullable Thing thing() {
        return thing;
    }

    public BlockPos pos() {
        return attachment().pos();
    }

    /**
     * @return The client's roots that have their thing, which can't be changed
     */
    public static Collection<BlockThingRoot> clientRoots() {
        return Collections.unmodifiableSet(CLIENT);
    }

    /**
     * Takes the block's thing out of the block, keeping its id, modules and children, so it can go somewhere else
     * before the block is removed. The block then drops nothing of it. Server only.
     *
     * @return The thing, now free, or null if the block has none
     */
    public @Nullable Thing release() {
        Thing taken = thing;
        if (taken == null || side() != Side.SERVER) {
            return null;
        }
        thing = null;
        ThingSystem.release(taken);
        taken.setRoot(null);
        refreshShape();
        return taken;
    }

    /**
     * Makes a free thing the block's thing in place of the one it has, which ends without dropping anything. Server only.
     *
     * @return Whether it was put in, which needs the thing to be free and of the block's type
     */
    public boolean install(Thing incoming) {
        if (side() != Side.SERVER || incoming.parent() != null || incoming.root() != null || incoming.type() != BlockThings.typeOf(attachment().state())) {
            return false;
        }
        if (thing != null) {
            ThingSystem.destroy(thing);
        }
        thing = incoming;
        ThingSystem.goLive(incoming, this);
        refreshShape();
        lastPower = attachment().level().getBestNeighborSignal(pos());
        BlockThings.fire(incoming, GraphBehaviors.PLACED, null);
        return true;
    }

    @Subscribe
    void neighborChanged(BlockEvents.NeighborChanged event) {
        if (thing == null) {
            return;
        }
        BlockThings.fire(thing, GraphBehaviors.NEIGHBOR_CHANGED, null);
        int power = attachment().level().getBestNeighborSignal(pos());
        boolean changed = lastPower != -1 && power != lastPower;
        lastPower = power;
        if (changed) {
            BlockThings.fire(thing, GraphBehaviors.REDSTONE, null);
        }
    }

    @Subscribe
    void placedBy(BlockEvents.PlacedBy event) {
        if (thing == null) {
            return;
        }
        lastPower = attachment().level().getBestNeighborSignal(pos());
        BlockThings.fire(thing, GraphBehaviors.PLACED, event.placer() instanceof Player player ? player : null);
    }

    @Override
    protected void onAttach() {
        if (side() != Side.SERVER) {
            return;
        }
        PartType type = BlockThings.typeOf(attachment().state());
        if (type == null) {
            return;
        }
        Block block = attachment().state().getBlock();
        thing = new Thing(UUID.randomUUID(), type, new ItemStack(block.asItem()));
        Things.fill(thing);
        ThingSystem.goLive(thing, this);
        refreshShape();
    }

    @Override
    protected void onLoad() {
        if (side() != Side.SERVER || thing != null || !saved.hasUUID("id")) {
            return;
        }
        thing = read(saved, attachment().level().registryAccess());
        saved = new CompoundTag();
        if (thing != null) {
            ThingSystem.goLive(thing, this);
            refreshShape();
        }
    }

    @Override
    protected void onUnload() {
        CLIENT.remove(this);
        if (thing != null) {
            if (side() == Side.SERVER) {
                ThingSystem.goDormant(thing);
            } else {
                ThingSystem.destroy(thing);
            }
            thing = null;
        }
    }

    /**
     * The block went away, so the things in its slots drop as items and the block's thing ends, unless the block is
     * moving and its copy carries them on.
     */
    @Override
    protected void onDetach() {
        CLIENT.remove(this);
        Thing gone = thing;
        thing = null;
        if (gone == null) {
            return;
        }
        if (side() != Side.SERVER) {
            ThingSystem.destroy(gone);
            return;
        }
        if (ThingSystem.isCarried(gone)) {
            return;
        }
        Level level = attachment().level();
        for (Thing child : new ArrayList<>(gone.children())) {
            Things.remove(child, Things.RemoveReason.FORCED);
            ItemStack stack = Things.pack(child);
            if (!stack.isEmpty()) {
                Block.popResource(level, pos(), stack);
            }
        }
        ThingSystem.destroy(gone);
    }

    @Override
    public void beforeSave() {
        if (thing != null) {
            saved = write(thing, attachment().level().registryAccess());
        }
    }

    @Override
    public void afterSave() {
        saved = new CompoundTag();
    }

    /**
     * Builds the client's copy of the tree from a new shape the server sent. It runs as the shape arrives, so module syncs
     * sent after it find the things it built.
     */
    public void build() {
        if (shape == built) {
            return;
        }
        built = shape;
        if (!shape.hasUUID("id")) {
            CLIENT.remove(this);
            if (thing != null) {
                ThingSystem.destroy(thing);
                thing = null;
            }
            return;
        }
        CLIENT.add(this);
        HolderLookup.Provider registries = attachment().level().registryAccess();
        if (thing != null && thing.id().equals(shape.getUUID("id"))) {
            Things.load(shape.getCompound("thing"), thing, Side.CLIENT, registries);
            return;
        }
        if (thing != null) {
            ThingSystem.destroy(thing);
        }
        thing = read(shape, registries);
        if (thing != null) {
            ThingSystem.goLive(thing, this);
        }
    }

    @Override
    public Level level() {
        return attachment().level();
    }

    @Override
    public BlockPos anchor() {
        return attachment().pos();
    }

    @Override
    public Collection<ServerPlayer> viewers() {
        return attachment().viewers();
    }

    // Clients only read the tree shape. Moves go through Things on the server
    @Override
    public boolean acceptClientUpdate(ServerPlayer player, String field) {
        return false;
    }

    @Override
    public Matrix4f toBlockMatrix(Thing top) {
        return BlockThings.frame(attachment().state());
    }

    @Override
    public void changed() {
        if (side() == Side.SERVER) {
            refreshShape();
        }
    }

    private void refreshShape() {
        shape = thing == null ? new CompoundTag() : Things.forSync(() -> write(thing, attachment().level().registryAccess()));
        markDirty("shape");
    }

    private static CompoundTag write(Thing thing, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        Things.writeTop(thing, tag, registries);
        return tag;
    }

    private @Nullable Thing read(CompoundTag tag, HolderLookup.Provider registries) {
        Thing read = Things.readTop(tag, side(), registries, id -> null);
        if (read != null) {
            read.setRoot(this);
        }
        return read;
    }
}
