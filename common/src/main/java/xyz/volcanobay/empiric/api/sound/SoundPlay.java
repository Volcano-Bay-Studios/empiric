package xyz.volcanobay.empiric.api.sound;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.networking.packet.SoundStartS2CPacket;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The settings for one play of a sound. Call {@link #send} on the server, or pass it to {@code ClientSounds.play} on
 * the client.
 */
public final class SoundPlay {

    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);

    private final ResourceLocation sound;
    private final Map<String, Float> inputs = new LinkedHashMap<>();
    private SoundSource category = SoundSource.BLOCKS;
    private Vector3dc position;
    private Entity entity;
    private float range = 32;
    private float gain = 1;
    private float priority = 1;
    private float muffle;
    private Long seed;

    SoundPlay(ResourceLocation sound) {
        this.sound = sound;
    }

    SoundPlay position(Vector3dc position) {
        this.position = position;
        return this;
    }

    SoundPlay entity(Entity entity) {
        this.entity = entity;
        return this;
    }

    /** Sets the volume slider this sound follows. The default is blocks. */
    public SoundPlay category(SoundSource category) {
        this.category = category;
        return this;
    }

    /** @param blocks the distance at which the sound fades to silence */
    public SoundPlay range(float blocks) {
        this.range = blocks;
        return this;
    }

    /** @param gain the volume, where 1 is unchanged */
    public SoundPlay gain(float gain) {
        this.gain = gain;
        return this;
    }

    /** @param priority how much this sound is favoured when too many are playing, where 1 is normal */
    public SoundPlay priority(float priority) {
        this.priority = priority;
        return this;
    }

    /** @param muffle how much high frequency is removed, from 0 (none) to 1 (fully muffled) */
    public SoundPlay muffle(float muffle) {
        this.muffle = muffle;
        return this;
    }

    /** Fixes the randomness of this play. Without it, a random seed is picked. */
    public SoundPlay seed(long seed) {
        this.seed = seed;
        return this;
    }

    /** Sets the starting value of a definition input. */
    public SoundPlay input(String name, float value) {
        inputs.put(name, value);
        return this;
    }

    /**
     * Starts the sound for the players who can see its position or entity, or for the whole level if it has neither.
     *
     * @return a handle for changing inputs or stopping the sound while it plays
     */
    public ServerSound send(ServerLevel level) {
        PacketTarget target = targetIn(level);
        int id = NEXT_ID.getAndIncrement();
        target.send(toPacket(id, seed != null ? seed : level.getRandom().nextLong()));
        return new ServerSound(id, target);
    }

    private PacketTarget targetIn(ServerLevel level) {
        if (entity != null) {
            return PacketTarget.trackingAndSelf(entity);
        }
        if (position != null) {
            return PacketTarget.tracking(level, BlockPos.containing(position.x(), position.y(), position.z()));
        }
        return PacketTarget.level(level);
    }

    /** The start packet for this play. Mostly for internal use. */
    public SoundStartS2CPacket toPacket(int id, long seedValue) {
        Vector3d start = position == null ? new Vector3d() : new Vector3d(position);
        int entityId = entity == null ? -1 : entity.getId();
        boolean positional = position != null || entity != null;
        return new SoundStartS2CPacket(id, sound.toString(), seedValue, category, start, entityId, positional ? range : 0, gain, priority, muffle, Map.copyOf(inputs));
    }

    /** The seed set with {@link #seed}, or a value from {@code fallback} if none was set. */
    public long seedOr(long fallback) {
        return seed != null ? seed : fallback;
    }
}
