package xyz.volcanobay.empiric.api.thing;

import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What {@link BodyPoints} move with, by id. Empiric gives every entity {@link #BODY} and {@link #HEAD}. Mods register
 * more per entity type or tag, such as the hands or limbs of their own body rig, and points name them in {@link
 * xyz.volcanobay.empiric.api.part.module.SlotSpec#anchor}. A point whose anchor the entity doesn't have moves with its
 * body.
 */
public final class BodyAnchors {

    /**
     * The middle of the entity's feet, turned with its body.
     */
    public static final String BODY = "body";
    /**
     * The entity's eyes, turned and tilted with its head.
     */
    public static final String HEAD = "head";

    /**
     * Places an anchor on an entity.
     */
    @FunctionalInterface
    public interface Resolver {
        /**
         * Runs on both sides, since the server aims and checks reach with it too.
         *
         * @return A new matrix from the anchor's frame (x to the entity's left, y up, z forward, in pixels) to pixels
         * from the entity's position at the partial tick, with the entity's scale in it, or null to fall back to
         * {@link #BODY}
         */
        @Nullable Matrix4f frame(Entity entity, float partialTick);
    }

    private static final Map<EntityType<?>, Map<String, Resolver>> BY_TYPE = new LinkedHashMap<>();
    private static final Map<TagKey<EntityType<?>>, Map<String, Resolver>> BY_TAG = new LinkedHashMap<>();

    private BodyAnchors() {
    }

    /**
     * Gives every entity of the type the anchor. It wins over a tag's anchor and the built in ones with the same id.
     */
    public static synchronized void register(EntityType<?> type, String id, Resolver resolver) {
        BY_TYPE.computeIfAbsent(type, key -> new LinkedHashMap<>()).put(id, resolver);
    }

    /**
     * Gives every entity whose type is in the tag the anchor. It wins over the built in ones with the same id.
     */
    public static synchronized void register(TagKey<EntityType<?>> tag, String id, Resolver resolver) {
        BY_TAG.computeIfAbsent(tag, key -> new LinkedHashMap<>()).put(id, resolver);
    }

    /**
     * @return A new matrix from the anchor's frame to pixels from the entity's position at the partial tick
     */
    public static Matrix4f frame(Entity entity, String anchor, float partialTick) {
        Resolver resolver = find(entity, anchor);
        Matrix4f matrix = resolver == null ? null : resolver.frame(entity, partialTick);
        if (matrix != null) {
            return matrix;
        }
        return HEAD.equals(anchor) ? head(entity, partialTick) : body(entity, partialTick);
    }

    private static synchronized @Nullable Resolver find(Entity entity, String anchor) {
        Map<String, Resolver> typed = BY_TYPE.get(entity.getType());
        if (typed != null && typed.containsKey(anchor)) {
            return typed.get(anchor);
        }
        Resolver found = null;
        for (Map.Entry<TagKey<EntityType<?>>, Map<String, Resolver>> entry : BY_TAG.entrySet()) {
            Resolver resolver = entry.getValue().get(anchor);
            if (resolver != null && entity.getType().is(entry.getKey())) {
                found = resolver;
            }
        }
        return found;
    }

    private static Matrix4f body(Entity entity, float partialTick) {
        Matrix4f matrix = new Matrix4f();
        float yaw = entity instanceof LivingEntity living ? Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot) : Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        matrix.rotateY((float) Math.toRadians(-yaw));
        return scaled(entity, matrix);
    }

    private static Matrix4f head(Entity entity, float partialTick) {
        Matrix4f matrix = new Matrix4f();
        float yaw = entity instanceof LivingEntity living ? Mth.rotLerp(partialTick, living.yHeadRotO, living.yHeadRot) : entity.getViewYRot(partialTick);
        matrix.translate(0, entity.getEyeHeight() * 16, 0);
        matrix.rotateY((float) Math.toRadians(-yaw)).rotateX((float) Math.toRadians(entity.getViewXRot(partialTick)));
        return scaled(entity, matrix);
    }

    private static Matrix4f scaled(Entity entity, Matrix4f matrix) {
        if (entity instanceof LivingEntity living) {
            matrix.scale(living.getScale());
        }
        return matrix;
    }
}
