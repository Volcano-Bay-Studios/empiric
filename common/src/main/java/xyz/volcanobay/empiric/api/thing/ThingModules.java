package xyz.volcanobay.empiric.api.thing;

import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleType;

/**
 * Moves and copies modules between things.
 */
public final class ThingModules {

    private ThingModules() {
    }

    /**
     * Gives a thing's module to another live thing. The target gets a module of the same type if it has none, and its
     * data is overwritten with the data of the given module. Only modules of things can be given.
     *
     * @param move Whether the module is taken off the thing it came from
     * @return Whether the target now has the data
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean give(Module<?> module, Thing to, boolean move) {
        if (module == null || to == null || !to.isLive() || module.type().attachmentType() != EmpiricAttachments.THING) {
            return false;
        }
        if (!(module.attachment() instanceof Thing from) || from == to) {
            return false;
        }
        ModuleType type = module.type();
        Module<?> target = to.hasModules() ? (Module<?>) type.get(to) : null;
        if (target == null) {
            target = type.attach(to);
        }
        if (target == null) {
            return false;
        }
        type.spec(module).copyInto(type.data(module), type.data(target));
        if (move) {
            type.detach(from);
        }
        return true;
    }
}
