package xyz.volcanobay.empiric.api.content;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * The item of a {@link DataBlock}. Its name and tooltip come from the prototype's {@code host.item} section and its
 * stack size is fixed at startup.
 */
public class DataBlockItem extends BlockItem {

    public DataBlockItem(DataBlock block, DataSettings settings) {
        super(block, properties(settings));
    }

    static Properties properties(DataSettings settings) {
        return new Properties().stacksTo(settings.stack());
    }

    @Override
    public Component getName(ItemStack stack) {
        Component name = DataSpawnItem.name(((DataBlock) getBlock()).settings());
        return name == null ? super.getName(stack) : name;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        DataSpawnItem.describe(((DataBlock) getBlock()).settings(), tooltip);
    }
}
