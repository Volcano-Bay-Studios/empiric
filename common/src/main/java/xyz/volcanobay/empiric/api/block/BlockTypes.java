package xyz.volcanobay.empiric.api.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.EmpiricApi;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.api.block.module.FunctionalModules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@link BlockHooks} hooks of blocks, from their {@link TypeAttachment}. A data block has its prototype's type
 * modules. Any other block has those of a prototype that lists it under {@code "blocks"}, which can only be ones that
 * add no state properties, since its states are vanilla's. Worked out per block and dropped whenever prototypes reload.
 */
public final class BlockTypes {

    private static final Map<Block, List<BlockHooks>> HOOKS = new ConcurrentHashMap<>();
    private static volatile int generation;

    private BlockTypes() {
    }

    public static void bootstrap() {
        Prototypes.TYPE.onReload(BlockTypes::clear);
        EmpiricApi.subscribe(Empiric.MODID, FunctionalModules.CONTAINER_MODULE);
        EmpiricApi.subscribe(Empiric.MODID, FunctionalModules.SIGN_MODULE);
    }

    public static void clear() {
        TypeAttachment.clear();
        HOOKS.clear();
        generation++;
    }

    /**
     * Counts prototype reloads, so callers can cache what they work out from type modules.
     */
    public static int generation() {
        return generation;
    }

    /**
     * The block's {@link BlockHooks} configs that can take part, which are those whose state properties the block has.
     */
    public static List<BlockHooks> hooks(Block block) {
        if (block.getStateDefinition() == null) {
            return List.of();
        }
        return HOOKS.computeIfAbsent(block, key -> {
            Collection<Property<?>> properties = key.getStateDefinition().getProperties();
            List<BlockHooks> found = new ArrayList<>();
            for (BlockHooks hook : TypeAttachment.of(key).hooks(BlockHooks.class)) {
                if (properties.containsAll(hook.stateProperties())) {
                    found.add(hook);
                }
            }
            return List.copyOf(found);
        });
    }

    /**
     * Whether the block is of a vanilla class or acts as one through a type module. Mixins at vanilla's class checks ask this.
     */
    public static boolean actsAs(BlockState state, Class<?> type) {
        return actsAs(state.getBlock(), type);
    }

    public static boolean actsAs(Block block, Class<?> type) {
        if (type.isInstance(block)) {
            return true;
        }
        if (!(block instanceof DataBlock)) {
            return false;
        }
        for (BlockHooks hook : hooks(block)) {
            for (Class<?> acts : hook.actsAs()) {
                if (type.isAssignableFrom(acts)) {
                    return true;
                }
            }
        }
        return false;
    }
}
