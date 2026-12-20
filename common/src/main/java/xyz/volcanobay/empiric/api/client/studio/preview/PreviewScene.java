package xyz.volcanobay.empiric.api.client.studio.preview;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.List;
import java.util.function.Supplier;

/**
 * What one Preview shows, as {@link PreviewContributor}s see it.
 */
public interface PreviewScene {

    /**
     * What the Preview shows the document as.
     */
    enum Mode {
        PART, BLOCK, ENTITY
    }

    /**
     * The document being shown.
     */
    StudioDocument document();

    /**
     * The document with what its parents give it merged in. See {@link StudioDocument#effective()}.
     */
    DataNode effective();

    /**
     * The part type built from the document, or null when it can't be built. In block and entity mode it holds the
     * type modules in a full block sized part.
     */
    PartType type();

    /**
     * The entity shown in entity mode, else null.
     */
    Entity entity();

    /**
     * The block shown in block mode, else null.
     */
    BlockState block();

    Mode mode();

    /**
     * The Studio window the Preview is in.
     */
    StudioContext context();

    /**
     * The path of the selected item, or null.
     */
    List<String> selected();

    /**
     * Selects the item with this path and focuses it in the form. Null selects nothing and leaves the form as it is.
     */
    void select(List<String> path);

    /**
     * A shared on or off setting of this Preview, such as {@code held}. Unset flags are off.
     */
    boolean flag(String name);

    /**
     * Sets a shared setting, and asks for a rebuild when it changes.
     */
    void flag(String name, boolean on);

    /**
     * Asks for the scene to be built again from the document before the next frame, collecting every contributor's
     * items. While a handle is dragged the rebuild waits until the drag ends.
     */
    void rebuild();

    /**
     * The items of every contributor, in registration order. Don't change the list.
     */
    List<PreviewItem> items();

    /**
     * The item whose path is selected, or null.
     */
    @Nullable PreviewItem selectedItem();

    /**
     * The pose the model is shown in, from the first contributor whose {@link PreviewContributor#pose} gives one, or null
     * to show it at rest.
     */
    @Nullable PreviewPose pose();

    PreviewCamera camera();

    /**
     * The state the contributor keeps for this Preview, made with {@code create} the first time it is asked for.
     */
    <T> T state(PreviewContributor owner, Supplier<T> create);
}
