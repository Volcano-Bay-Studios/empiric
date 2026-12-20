package xyz.volcanobay.empiric.api.content;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartType;

import java.util.List;
import java.util.function.Supplier;

/**
 * The item of a prototype that is a part. Its name and tooltip come from the prototype's {@code host.item} section.
 */
public class DataPartItem extends PartItem {

    private DataSettings settings;

    public DataPartItem(DataSettings settings, Supplier<PartType> type) {
        super(type, DataBlockItem.properties(settings));
        this.settings = settings;
    }

    public DataSettings settings() {
        return settings;
    }

    /**
     * Takes the settings of a prototype that changed while the game runs. The part type is replaced separately.
     */
    public void update(DataSettings changed) {
        this.settings = changed;
    }

    @Override
    public Component getName(ItemStack stack) {
        Component name = DataSpawnItem.name(settings);
        return name == null ? super.getName(stack) : name;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        DataSpawnItem.describe(settings, tooltip);
    }
}
