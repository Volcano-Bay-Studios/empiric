package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

public record SoundInputS2CPacket(int id, String input, float value) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SoundInputS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("sound_input"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SoundInputS2CPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SoundInputS2CPacket::id,
            ByteBufCodecs.STRING_UTF8, SoundInputS2CPacket::input,
            ByteBufCodecs.FLOAT, SoundInputS2CPacket::value,
            SoundInputS2CPacket::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
