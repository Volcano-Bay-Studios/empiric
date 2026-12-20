package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * Gives a data block fixed text that shows in the tooltip when a player looks at it. The text is kept in a
 * {@link SignText} that attaches when the block is placed, so the block needs no block entity. Players can't edit it.
 */
public class SignModule extends Module<TypeAttachment> implements BlockHooks {

    /**
     * Up to four lines of text. Each one is plain text or a translation key.
     */
    @Data
    public List<String> lines = new ArrayList<>();
    /**
     * The name of a chat colour, such as {@code red}, or empty for the default colour.
     */
    @Data(optional = true)
    public String color;
}
