package xyz.volcanobay.empiric.api.sound;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3dc;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;

/** A typed handle to a sound definition. Keep one in a constant and start plays from it on either side. */
public final class ProceduralSound {

    private final ResourceLocation id;

    private ProceduralSound(ResourceLocation id) {
        this.id = id;
    }

    public static ProceduralSound of(ResourceLocation id) {
        return new ProceduralSound(id);
    }

    public ResourceLocation id() {
        return id;
    }

    /** The loaded definition, or null if it is missing or failed to compile. */
    public SoundDefinition definition() {
        return EmpiricSounds.DEFINITIONS.definition(id.toString());
    }

    /** A play at a fixed world position. */
    public SoundPlay at(Vector3dc position) {
        return new SoundPlay(id).position(position);
    }

    /** A play that follows an entity. */
    public SoundPlay on(Entity entity) {
        return new SoundPlay(id).entity(entity);
    }

    /** A play with no position, heard equally everywhere. */
    public SoundPlay global() {
        return new SoundPlay(id);
    }
}
