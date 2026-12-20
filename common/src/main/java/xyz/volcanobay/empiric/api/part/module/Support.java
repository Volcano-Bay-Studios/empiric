package xyz.volcanobay.empiric.api.part.module;

import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

/**
 * Other parts can stand on it.
 */
public class Support extends Module<TypeAttachment> {

    /**
     * Height of the surface they stand on, in pixels from the part's bottom.
     */
    @Data
    public int top;

    public Support() {
    }

    public Support(int top) {
        this.top = top;
    }

    public int top() {
        return top;
    }
}
