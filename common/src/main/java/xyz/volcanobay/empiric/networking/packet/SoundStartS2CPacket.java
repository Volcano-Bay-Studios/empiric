package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.Empiric;

import java.util.LinkedHashMap;
import java.util.Map;

public record SoundStartS2CPacket(int id, String definition, long seed, SoundSource category, Vector3d position, int entity, float range, float gain, float priority, float muffle, Map<String, Float> inputs) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SoundStartS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("sound_start"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SoundStartS2CPacket> CODEC = StreamCodec.ofMember(SoundStartS2CPacket::write, SoundStartS2CPacket::read);

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(id);
        buffer.writeUtf(definition);
        buffer.writeLong(seed);
        buffer.writeEnum(category);
        buffer.writeDouble(position.x);
        buffer.writeDouble(position.y);
        buffer.writeDouble(position.z);
        buffer.writeVarInt(entity);
        buffer.writeFloat(range);
        buffer.writeFloat(gain);
        buffer.writeFloat(priority);
        buffer.writeFloat(muffle);
        buffer.writeVarInt(inputs.size());
        for (Map.Entry<String, Float> input : inputs.entrySet()) {
            buffer.writeUtf(input.getKey());
            buffer.writeFloat(input.getValue());
        }
    }

    private static SoundStartS2CPacket read(RegistryFriendlyByteBuf buffer) {
        int id = buffer.readVarInt();
        String definition = buffer.readUtf();
        long seed = buffer.readLong();
        SoundSource category = buffer.readEnum(SoundSource.class);
        Vector3d position = new Vector3d(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        int entity = buffer.readVarInt();
        float range = buffer.readFloat();
        float gain = buffer.readFloat();
        float priority = buffer.readFloat();
        float muffle = buffer.readFloat();
        int count = buffer.readVarInt();
        Map<String, Float> inputs = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            String name = buffer.readUtf();
            inputs.put(name, buffer.readFloat());
        }
        return new SoundStartS2CPacket(id, definition, seed, category, position, entity, range, gain, priority, muffle, inputs);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
