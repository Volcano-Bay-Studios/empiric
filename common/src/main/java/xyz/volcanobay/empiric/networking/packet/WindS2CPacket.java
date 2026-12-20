package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * The smoothed gas velocity in m/s and the gas density in kg/m³ where a player stands, sent each tick the player is in
 * flowing gas. The client works out the drag from the player's own velocity, which only it knows.
 */
public record WindS2CPacket(float x, float y, float z, float density) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<WindS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("wind"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WindS2CPacket> CODEC = StreamCodec.of(WindS2CPacket::write, WindS2CPacket::read);

    private static void write(RegistryFriendlyByteBuf buffer, WindS2CPacket packet) {
        buffer.writeFloat(packet.x);
        buffer.writeFloat(packet.y);
        buffer.writeFloat(packet.z);
        buffer.writeFloat(packet.density);
    }

    private static WindS2CPacket read(RegistryFriendlyByteBuf buffer) {
        return new WindS2CPacket(buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
