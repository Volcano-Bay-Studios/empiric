package xyz.volcanobay.empiric.api.content;

import net.minecraft.ChatFormatting;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;
import java.util.function.Supplier;

/**
 * The item of a prototype that is an entity but not a block. Using it on a block spawns the entity there.
 */
public class DataSpawnItem extends Item {

    private final DataSettings settings;
    private final Supplier<? extends EntityType<?>> type;

    public DataSpawnItem(DataSettings settings, Supplier<? extends EntityType<?>> type) {
        super(DataBlockItem.properties(settings));
        this.settings = settings;
        this.type = type;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        BlockPos pos = context.getClickedPos().relative(context.getClickedFace());
        if (type.get().spawn(level, context.getItemInHand(), context.getPlayer(), pos, MobSpawnType.SPAWN_EGG, true, false) == null) {
            return InteractionResult.PASS;
        }
        context.getItemInHand().consume(1, context.getPlayer());
        return InteractionResult.CONSUME;
    }

    @Override
    public Component getName(ItemStack stack) {
        Component name = name(settings);
        return name == null ? super.getName(stack) : name;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        describe(settings, tooltip);
    }

    /**
     * The name a host's item section gives, or null to keep the registered name.
     */
    static Component name(DataSettings settings) {
        String name = settings == null ? null : settings.string(DataSettings.ITEM, "name", null);
        return name == null ? null : Component.translatableWithFallback(name, name);
    }

    static void describe(DataSettings settings, List<Component> tooltip) {
        JsonObject item = settings == null ? null : settings.section(DataSettings.ITEM);
        JsonElement description = item == null ? null : item.get("description");
        if (description == null || description.isJsonNull()) {
            return;
        }
        for (JsonElement line : description.isJsonArray() ? description.getAsJsonArray().asList() : List.of(description)) {
            tooltip.add(Component.translatableWithFallback(line.getAsString(), line.getAsString()).withStyle(ChatFormatting.GRAY));
        }
    }
}
