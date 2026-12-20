package xyz.volcanobay.empiric.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.model.ModelStatesSpec;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.prototype.Prototype;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.entry.DataEntry;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class StateItemModels {

    private static final Deque<ResourceLocation> OVERRIDES = new ArrayDeque<>();
    private static final ResourceLocation NONE = ResourceLocation.withDefaultNamespace("none");
    private static final Map<PartType, Boolean> HAS_ITEM_MODELS = new ConcurrentHashMap<>();
    private static boolean listening;
    private static Function<ResourceLocation, BakedModel> lookup = id -> null;

    private StateItemModels() {
    }

    public static void lookup(Function<ResourceLocation, BakedModel> lookup) {
        StateItemModels.lookup = lookup;
    }

    public static void push(@Nullable ResourceLocation itemModel) {
        OVERRIDES.push(itemModel == null ? NONE : itemModel);
    }

    public static void pop() {
        OVERRIDES.pop();
    }

    public static @Nullable BakedModel modelFor(ItemStack stack, @Nullable Level level) {
        ResourceLocation id = OVERRIDES.peek();
        if (id == null) {
            if (!(stack.getItem() instanceof PartItem item) || !hasItemModels(item.type())) {
                return null;
            }
            Thing thing = Things.view(stack, level);
            id = thing == null ? null : ModelStates.itemModel(thing);
        } else if (id == NONE) {
            return null;
        }
        if (id == null) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        BakedModel model = lookup.apply(id);
        return model == null || model == minecraft.getModelManager().getMissingModel() ? null : model;
    }

    private static boolean hasItemModels(PartType type) {
        if (!listening) {
            listening = true;
            Prototypes.TYPE.onReload(HAS_ITEM_MODELS::clear);
        }
        return HAS_ITEM_MODELS.computeIfAbsent(type, key -> {
            DataEntry<Prototype> entry = Prototypes.TYPE.entry(key.id().toString());
            DataObject config = entry == null ? null : entry.value().modules.get(ModelStates.CONFIG_MODULE);
            if (config == null) {
                return false;
            }
            ModelStatesSpec spec = ModelStatesSpec.read(config.node());
            for (int i = 0; i < spec.size(); i++) {
                if (spec.itemModel(i) != null) {
                    return true;
                }
            }
            return false;
        });
    }
}
