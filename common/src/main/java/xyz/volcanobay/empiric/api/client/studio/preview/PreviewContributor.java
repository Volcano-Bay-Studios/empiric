package xyz.volcanobay.empiric.api.client.studio.preview;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Adds outlines, tools and drawing to Studio's Preview, registered with
 * {@link xyz.volcanobay.empiric.api.client.studio.Studio#preview}. One instance serves every Preview, so keep state
 * that belongs to one Preview in {@link PreviewScene#state}.
 */
public interface PreviewContributor {

    /**
     * Adds the items this contributor outlines for the scene. Called whenever the document changes, and every frame while
     * {@link #live} is true.
     */
    void collect(PreviewScene scene, Consumer<PreviewItem> out);

    /**
     * Adds buttons or bars to the Preview. Called once when a Preview is built, before anything is shown.
     */
    default void tools(PreviewScene scene, PreviewTools tools) {
    }

    /**
     * Draws extra things in the part's pixel space, after the model and before the outlines.
     */
    default void draw(PreviewScene scene, PoseStack pose, MultiBufferSource buffers) {
    }

    /**
     * The pose the model is shown in, or null to leave it to other contributors. The first contributor that returns one
     * wins, and with none the model is shown at rest.
     */
    default @Nullable PreviewPose pose(PreviewScene scene) {
        return null;
    }

    /**
     * Whether the items have to be collected again every frame, such as while an animation plays.
     */
    default boolean live(PreviewScene scene) {
        return false;
    }

    /**
     * A contributor that outlines each element of a list in a type module, such as the boxes of the hitboxes module. An
     * element's path is {@code modules/<module id>/<listKey>/<index>}.
     *
     * @param module   the type module holding the list
     * @param listKey  the key of the list in the module's entry
     * @param elements the list in the module, in the same order as the entry's list
     * @param item     makes the item of one element
     * @param modes    the modes it shows in
     */
    static <T extends Module<TypeAttachment>, S> PreviewContributor list(HolderModuleType<T, TypeAttachment, Object> module, String listKey, Function<T, List<S>> elements, ListItem<S> item, Set<PreviewScene.Mode> modes) {
        return (scene, out) -> {
            if (scene.type() == null || !modes.contains(scene.mode())) {
                return;
            }
            T config = module.get(scene.type());
            if (config == null) {
                return;
            }
            List<S> list = elements.apply(config);
            for (int i = 0; i < list.size(); i++) {
                PreviewItem made = item.item(scene, list.get(i), i, List.of("modules", module.id(), listKey, Integer.toString(i)));
                if (made != null) {
                    out.accept(made);
                }
            }
        };
    }

    /**
     * Makes the item of one list element, for {@link #list}.
     */
    @FunctionalInterface
    interface ListItem<S> {

        /**
         * @param index the element's index in the list
         * @param path  the path the item should have
         * @return the item, or null to skip the element
         */
        @Nullable PreviewItem item(PreviewScene scene, S element, int index, List<String> path);
    }
}
