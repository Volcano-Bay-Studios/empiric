package xyz.volcanobay.empiric.api.part.module;

import xyz.volcanobay.empiric.api.data.ExtensionData;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

/**
 * The extension data of a slot, under the keys registered with {@link SlotSpec#EXTENSIONS}.
 */
public final class SlotExtras extends ExtensionData {

    public SlotExtras(DataNode node) {
        super(node, SlotSpec.EXTENSIONS);
    }
}
