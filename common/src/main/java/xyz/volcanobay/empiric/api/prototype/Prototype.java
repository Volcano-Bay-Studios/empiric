package xyz.volcanobay.empiric.api.prototype;

import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.value.DataObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A data-driven set of modules, by module type id, each with the field values its new module starts with. See
 * {@link Prototypes}.
 */
public class Prototype {

    @Data
    public Map<String, DataObject> modules = new LinkedHashMap<>();

    /**
     * Makes the prototype a block, item or entity of its own. See {@link xyz.volcanobay.empiric.content.DataHosts}.
     */
    @Data
    public DataObject host = DataObject.EMPTY;
}
