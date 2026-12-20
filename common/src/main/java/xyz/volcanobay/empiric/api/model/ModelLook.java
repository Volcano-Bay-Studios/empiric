package xyz.volcanobay.empiric.api.model;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * How a model is drawn. It is the transforms of its groups, which groups are left out, and optionally another model
 * and another vanilla item model. {@link ModelStates} gives the look a block or thing is in.
 * <p>
 * A hidden group is not drawn, and neither is anything inside it. A group that is shown by a state still counts as
 * hidden when a group above it is hidden.
 *
 * @param pose      the transforms of the groups
 * @param model     drawn instead of the part's own model, or null
 * @param itemModel the vanilla item model the part's item is drawn with, or null
 * @param hidden    paths of groups, or ids of {@code host.models} pieces, that are not drawn
 */
public record ModelLook(ModelPose pose, @Nullable EmpiricModel model, @Nullable ResourceLocation itemModel, Set<String> hidden) {

    public static final ModelLook NONE = new ModelLook(ModelPose.NONE, null, null, Set.of());

    public ModelLook {
        hidden = hidden.isEmpty() ? Set.of() : Set.copyOf(hidden);
    }

    /**
     * @return A look that moves groups and swaps and hides nothing
     */
    public static ModelLook of(ModelPose pose) {
        return pose.isEmpty() ? NONE : new ModelLook(pose, null, null, Set.of());
    }

    /**
     * @return The look of the groups under {@code prefix}, as {@link ModelPose#under} finds them. The models are left out
     */
    public ModelLook under(String prefix) {
        if (pose.isEmpty() && hidden.isEmpty()) {
            return NONE;
        }
        String start = prefix + "/";
        Set<String> found = new HashSet<>();
        for (String path : hidden) {
            if (path.startsWith(start)) {
                found.add(path.substring(start.length()));
            }
        }
        return new ModelLook(pose.under(prefix), null, null, found);
    }
}
