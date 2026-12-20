package xyz.volcanobay.empiric.system;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.atmosphere.flow.SealingBlockData;
import xyz.volcanobay.empiric.api.data.GameDataType;
import xyz.volcanobay.empiric.core.entry.DataEntrySystem;

import java.util.Map;

/**
 * Reads the {@code empiric:atmosphere/sealing} block data for {@link FlowSystem#SEALING}.
 */
public final class SealingSystem {

    public static final GameDataType<SealingBlockData> DATA = GameDataType.builder(Empiric.id("atmosphere/sealing"), SealingBlockData.class, SealingBlockData::new)
            .blocks()
            .build();

    private static volatile int generation;

    private SealingSystem() {
    }

    public static void registerData(DataEntrySystem data) {
        data.register(DATA);
        DATA.onReload(SealingSystem::changed);
    }

    /**
     * Counts up whenever the way octs are classified may have changed, so caches built from it can rebuild.
     */
    public static int generation() {
        return generation;
    }

    static void changed() {
        generation++;
    }

    /**
     * The permeability of a block state from 0 (airtight) to 1, whether or not sealing is subscribed.
     */
    public static double permeability(BlockState state) {
        SealingBlockData data = DATA.get(state);
        for (SealingBlockData.StateRule rule : data.states) {
            if (matches(state, rule.when)) {
                return rule.permeability;
            }
        }
        return data.permeability;
    }

    private static boolean matches(BlockState state, Map<String, String> when) {
        for (Map.Entry<String, String> entry : when.entrySet()) {
            Property<?> property = state.getBlock().getStateDefinition().getProperty(entry.getKey());
            if (property == null || !entry.getValue().equals(valueName(state, property))) {
                return false;
            }
        }
        return true;
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
