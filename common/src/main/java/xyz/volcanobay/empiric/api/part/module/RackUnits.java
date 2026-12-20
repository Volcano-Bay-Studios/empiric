package xyz.volcanobay.empiric.api.part.module;

import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

/**
 * How many units tall a part is in a rack column.
 */
public class RackUnits extends Module<TypeAttachment> {

    @Data
    public int units = 1;

    public RackUnits() {
    }

    public RackUnits(int units) {
        this.units = units;
    }
}
