package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.world.item.ItemStack;
import xyz.volcanobay.empiric.api.attachment.BlockModule;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * The items of a block with the {@link ContainerModule}. Slots with nothing in them hold empty stacks.
 */
public class ContainerContents extends BlockModule {

    @Data(sync = false)
    public List<ItemStack> items = new ArrayList<>();

    int openers;

    void ensureSize(int size) {
        while (items.size() < size) {
            items.add(ItemStack.EMPTY);
        }
    }
}
