package xyz.volcanobay.empiric.api.thing;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PortSpec;
import xyz.volcanobay.empiric.api.part.module.Ports;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.part.module.Slots;

import java.util.ArrayList;
import java.util.List;

/**
 * The slots a part type has, which are the ones in its slots type module and its ports that are mounts.
 */
public final class ThingSlots {

    private ThingSlots() {
    }

    /**
     * @return The slots of the slots type module in order, then the mount ports whose id isn't already a slot
     */
    public static List<SlotSpec> all(PartType type) {
        Slots slots = PartModules.SLOTS.get(type);
        Ports ports = PartModules.PORTS.get(type);
        List<SlotSpec> specs = new ArrayList<>();
        if (slots != null) {
            specs.addAll(slots.slots);
        }
        if (ports != null) {
            for (PortSpec port : ports.ports) {
                if (port.mount && (slots == null || slots.get(port.id) == null)) {
                    specs.add(port);
                }
            }
        }
        return specs;
    }

    /**
     * @return The slot with the id, from the slots type module first and then the mount ports, or null if there is none
     */
    public static @Nullable SlotSpec get(PartType type, String id) {
        Slots slots = PartModules.SLOTS.get(type);
        if (slots != null) {
            SlotSpec spec = slots.get(id);
            if (spec != null) {
                return spec;
            }
        }
        Ports ports = PartModules.PORTS.get(type);
        if (ports == null) {
            return null;
        }
        PortSpec port = ports.get(id);
        return port != null && port.mount ? port : null;
    }

    /**
     * @return Whether the child is in a stack slot and isn't the last one put in, so it isn't drawn, aimed at or taken
     * out
     */
    public static boolean buried(Thing child) {
        SlotSpec spec = child.slotSpec();
        if (spec == null || !spec.stack || child.parent() == null) {
            return false;
        }
        List<Thing> stacked = child.parent().children(child.slot());
        return stacked.get(stacked.size() - 1) != child;
    }

    /**
     * @return Whether the type has any slot
     */
    public static boolean any(PartType type) {
        Slots slots = PartModules.SLOTS.get(type);
        if (slots != null && !slots.slots.isEmpty()) {
            return true;
        }
        Ports ports = PartModules.PORTS.get(type);
        if (ports == null) {
            return false;
        }
        for (PortSpec port : ports.ports) {
            if (port.mount) {
                return true;
            }
        }
        return false;
    }
}
