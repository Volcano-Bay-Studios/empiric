package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.move.BlockCarrier;
import xyz.volcanobay.empiric.api.move.BlockMove;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.data.ItemModules;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;


public final class BlockModuleSystem {

    public static final SpatialModuleStore<BlockAttachment> STORE = new SpatialModuleStore<>("empiric:blocks", () -> EmpiricAttachments.BLOCK,
            (level, entry) -> new BlockAttachment(level, BlockPos.of(entry.getLong("pos"))),
            (attachment, entry) -> entry.putLong("pos", attachment.pos().asLong()));

    @Register("block_modules")
    public static final BlockCarrier<Map<BlockPos, byte[]>> CARRIER = BlockCarrier.of(BlockModuleSystem::capture, BlockModuleSystem::carry);

    private BlockModuleSystem() {
    }

    private static Map<BlockPos, byte[]> capture(Level level, Set<BlockPos> blocks) {
        if (STORE.isEmpty(level)) {
            return null;
        }
        Map<BlockPos, byte[]> saved = new HashMap<>();
        for (BlockPos pos : blocks) {
            BlockAttachment attachment = find(level, pos);
            if (attachment != null && attachment.modules().hasModules()) {
                saved.put(pos, WorldModuleSystem.encode(attachment));
            }
        }
        return saved.isEmpty() ? null : saved;
    }

    private static void carry(BlockMove move, Map<BlockPos, byte[]> saved) {
        WorldModuleSystem.withLevel(move.to(), () -> {
            saved.forEach((pos, bytes) -> {
                BlockAttachment attachment = get(move.to(), move.newPos(pos));
                WorldModuleSystem.replace(attachment, bytes);
                prune(attachment);
            });
            return null;
        });
    }

    public static void bootstrap() {
    }

    public static BlockAttachment find(Level level, BlockPos pos) {
        return STORE.find(level, pos.getX(), pos.getY(), pos.getZ());
    }

    public static BlockAttachment get(Level level, BlockPos pos) {
        return STORE.getOrTrack(level, pos.getX(), pos.getY(), pos.getZ(), () -> new BlockAttachment(level, pos.immutable()));
    }

    public static void prune(BlockAttachment attachment) {
        STORE.prune(attachment);
    }

    /**
     * Stores the saved modules of the block at {@code pos} on {@code stack}, so placing the stack restores them.
     *
     * @return whether the block had any modules to store
     */
    public static boolean copyTo(Level level, BlockPos pos, ItemStack stack) {
        BlockAttachment attachment = find(level, pos);
        if (attachment == null) {
            return false;
        }
        boolean[] saved = {false};
        attachment.modules().forEach(module -> saved[0] |= module.type().persists());
        if (!saved[0]) {
            return false;
        }
        stack.set(EmpiricDataComponents.BLOCK_MODULES.get(), new ItemModules(WorldModuleSystem.encode(attachment)));
        return true;
    }

    /**
     * Replaces the modules of the block at {@code pos} with the ones stored on {@code stack}, and tells clients.
     */
    public static void restore(Level level, BlockPos pos, ItemStack stack) {
        ItemModules saved = stack.get(EmpiricDataComponents.BLOCK_MODULES.get());
        if (saved == null || level.isClientSide()) {
            return;
        }
        WorldModuleSystem.withLevel(level, () -> {
            BlockAttachment attachment = get(level, pos);
            WorldModuleSystem.replace(attachment, saved.data());
            prune(attachment);
            return null;
        });
    }

    /**
     * Handles a creative player's Ctrl+pick of a block with modules.
     */
    public static void pick(ServerPlayer player, BlockPos pos, int selected) {
        ServerLevel level = player.serverLevel();
        if (!player.getAbilities().instabuild || !Inventory.isHotbarSlot(selected) || !level.hasChunkAt(pos) || !player.canInteractWithBlock(pos, 1)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        ItemStack stack = state.getBlock().getCloneItemStack(level, pos, state);
        if (stack.isEmpty()) {
            return;
        }
        WorldModuleSystem.withLevel(level, () -> copyTo(level, pos, stack));
        Inventory inventory = player.getInventory();
        inventory.selected = selected;
        inventory.setPickedItem(stack);
        player.connection.send(new ClientboundSetCarriedItemPacket(inventory.selected));
    }

    public static void blockChanged(Level level, BlockPos pos, BlockState oldState, BlockState newState) {
        STORE.stateChanged(find(level, pos), () -> get(level, pos), oldState, newState);
    }
}
