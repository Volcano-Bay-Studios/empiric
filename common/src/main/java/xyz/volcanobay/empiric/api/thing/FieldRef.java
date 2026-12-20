package xyz.volcanobay.empiric.api.thing;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Names a synced field of a thing module in data, such as {@code "ssmc:switch.on"}. The module type id comes first and
 * the field id follows the last dot.
 */
public record FieldRef(String module, String field) {

    /**
     * @return The reference, or null if the text has no module id, dot and field id
     */
    public static @Nullable FieldRef parse(@Nullable String text) {
        if (text == null) {
            return null;
        }
        int dot = text.lastIndexOf('.');
        if (dot <= 0 || dot == text.length() - 1) {
            return null;
        }
        return new FieldRef(text.substring(0, dot).trim(), text.substring(dot + 1).trim());
    }

    /**
     * @return {@link ModuleFields#BOOL}, {@link ModuleFields#NUMBER} or {@link ModuleFields#TEXT}, or null if the module
     * type or field doesn't exist or can't be used
     */
    public @Nullable String type() {
        return ModuleFields.kind(module, field);
    }

    /**
     * @return Why the reference can't be used, or null if it can
     */
    public @Nullable String problem() {
        return ModuleFields.problem(module, field);
    }

    /**
     * @return The value as a Boolean, Double or String, or null if the thing lacks the module
     */
    public @Nullable Object read(Thing thing) {
        return ModuleFields.read(thing, module, field);
    }

    /**
     * Reads the field of the thing a stack stands for, see {@link Things#view}. The value is read-only state, so it
     * isn't kept in step with the stack if the thing it came from changes later.
     *
     * @param level may be null, and then a live thing isn't looked for
     * @return The value as a Boolean, Double or String, or null if the stack isn't of a part item or the thing lacks the module
     */
    public @Nullable Object read(ItemStack stack, @Nullable Level level) {
        Thing thing = Things.view(stack, level);
        return thing == null ? null : read(thing);
    }

    /**
     * Sets the field. See {@link ModuleFields#write}.
     *
     * @return Whether the thing has the module and the value changed
     */
    public boolean write(Thing thing, @Nullable Object value) {
        return ModuleFields.write(thing, module, field, value);
    }

    @Override
    public String toString() {
        return module + "." + field;
    }
}
