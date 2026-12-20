package xyz.volcanobay.empiric.api.thing;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;

/**
 * Finds the things an entity holds in its named slots.
 */
public final class EntityThings {

    private EntityThings() {
    }

    /**
     * @return The entity's root, or null if nothing has been put on it
     */
    public static @Nullable EntityThingRoot find(Entity entity) {
        return EntityAttachment.of(entity).thingRoot();
    }

    /**
     * @return The entity's root, which is created on the first call
     */
    public static EntityThingRoot of(Entity entity) {
        EntityAttachment attachment = EntityAttachment.of(entity);
        EntityThingRoot root = attachment.thingRoot();
        if (root == null) {
            root = new EntityThingRoot(attachment);
            attachment.thingRoot(root);
        }
        return root;
    }
}
