package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * A live view of the items in a block with the {@link ContainerModule}, so menus, hoppers and comparators all see the
 * same stacks. Changes are saved with the chunk.
 */
public final class ContainerView implements WorldlyContainer {

    private final ContainerContents module;
    private final ContainerModule config;
    private final int size;
    private final int[] slots;

    ContainerView(ContainerContents module, ContainerModule config) {
        this.module = module;
        this.config = config;
        this.size = config.size();
        this.slots = new int[size];
        for (int i = 0; i < size; i++) {
            slots[i] = i;
        }
        module.ensureSize(size);
    }

    @Override
    public int getContainerSize() {
        return size;
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < size; i++) {
            if (!module.items.get(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot >= 0 && slot < size ? module.items.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (slot < 0 || slot >= size) {
            return ItemStack.EMPTY;
        }
        ItemStack removed = ContainerHelper.removeItem(module.items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (slot < 0 || slot >= size) {
            return ItemStack.EMPTY;
        }
        return ContainerHelper.takeItem(module.items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= size) {
            return;
        }
        module.items.set(slot, stack);
        stack.limitSize(getMaxStackSize(stack));
        setChanged();
    }

    @Override
    public void setChanged() {
        Level level = module.level();
        BlockPos pos = module.pos();
        level.getChunkAt(pos).setUnsaved(true);
        if (config.comparator && !level.isClientSide()) {
            level.updateNeighbourForOutputSignal(pos, module.state().getBlock());
        }
    }

    @Override
    public boolean stillValid(Player player) {
        BlockPos pos = module.pos();
        BlockState state = module.level().getBlockState(pos);
        return FunctionalModules.CONTAINER.get(state) != null && player.canInteractWithBlock(pos, 4.0);
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < size; i++) {
            module.items.set(i, ItemStack.EMPTY);
        }
        setChanged();
    }

    @Override
    public void startOpen(Player player) {
        module.openers++;
        if (module.openers == 1 && config.openSound != null) {
            BlockSounds.play(null, module.level(), module.pos(), config.openSound);
        }
    }

    @Override
    public void stopOpen(Player player) {
        module.openers = Math.max(0, module.openers - 1);
        if (module.openers == 0 && config.closeSound != null) {
            BlockSounds.play(null, module.level(), module.pos(), config.closeSound);
        }
    }

    @Override
    public int[] getSlotsForFace(Direction direction) {
        return slots;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
        return true;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return true;
    }
}
