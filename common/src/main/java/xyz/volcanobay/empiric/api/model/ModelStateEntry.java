package xyz.volcanobay.empiric.api.model;

import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One named state of a model, as the transforms of the groups it moves from where they rest, and optionally another
 * model, another item model and groups that are hidden or shown.
 */
@SelfSpec
public class ModelStateEntry {

    @Data
    public String name = "";
    /**
     * The transform of each group by path. A path inside a piece of a stitched model starts with the piece's id.
     */
    @Data
    public Map<String, PoseEntry> pose = new LinkedHashMap<>();
    /**
     * The id of an Empiric model drawn instead of the part's own model while the state is shown. A part with no model
     * of its own draws this one instead of its item.
     */
    @Data
    public String model = "";
    /**
     * The id of a vanilla item model, such as {@code mymod:item/lamp_off}, that the part's item is drawn with in
     * hands, slots and on the ground while the state is shown.
     */
    @Data(id = "item_model")
    public String itemModel = "";
    /**
     * Paths of groups, or ids of {@code host.models} pieces, that are hidden in this state.
     */
    @Data
    public List<String> hide = new ArrayList<>();
    /**
     * Paths of groups, or ids of {@code host.models} pieces, that are shown in this state. A path that any state
     * shows is hidden in the states that don't.
     */
    @Data
    public List<String> show = new ArrayList<>();
}
