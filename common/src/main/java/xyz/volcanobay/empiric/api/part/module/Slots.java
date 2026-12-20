package xyz.volcanobay.empiric.api.part.module;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * The slots a part has, which other things can be put into.
 */
public class Slots extends Module<TypeAttachment> {

    @Data
    public List<SlotSpec> slots = new ArrayList<>();

    public static Slots of(SlotSpec... specs) {
        Slots slots = new Slots();
        slots.slots = new ArrayList<>(List.of(specs));
        return slots;
    }

    public @Nullable SlotSpec get(String id) {
        for (SlotSpec spec : slots) {
            if (spec.id.equals(id)) {
                return spec;
            }
        }
        return null;
    }
}
