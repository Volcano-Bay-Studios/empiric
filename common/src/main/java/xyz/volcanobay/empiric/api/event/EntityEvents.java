package xyz.volcanobay.empiric.api.event;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import xyz.volcanobay.empiric.core.module.CancellableEvent;

/**
 * Hooks of a {@link xyz.volcanobay.empiric.api.content.DataEntity}, raised on the server on its modules. Using it goes
 * through {@link UseEntityEvent} like any entity, and ticking through module systems.
 */
public final class EntityEvents {

    private EntityEvents() {
    }

    /**
     * Something hurt the entity. Cancelling ignores the hit.
     */
    public static class Hurt extends CancellableEvent {

        private final Entity entity;
        private final DamageSource source;
        private final float amount;

        public Hurt(Entity entity, DamageSource source, float amount) {
            this.entity = entity;
            this.source = source;
            this.amount = amount;
        }

        public Entity entity() {
            return entity;
        }

        public DamageSource source() {
            return source;
        }

        public float amount() {
            return amount;
        }
    }

    /**
     * The entity is leaving the level for {@code reason}. Cancelling doesn't keep it.
     */
    public static class Removed extends CancellableEvent {

        private final Entity entity;
        private final Entity.RemovalReason reason;

        public Removed(Entity entity, Entity.RemovalReason reason) {
            this.entity = entity;
            this.reason = reason;
        }

        public Entity entity() {
            return entity;
        }

        public Entity.RemovalReason reason() {
            return reason;
        }
    }
}
