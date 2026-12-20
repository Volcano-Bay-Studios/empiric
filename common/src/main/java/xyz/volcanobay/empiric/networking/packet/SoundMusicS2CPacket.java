package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/** Controls client music. A piece starts it, a state name sets that state, and with neither the music stops. */
public record SoundMusicS2CPacket(String piece, String state, float value) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SoundMusicS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("sound_music"));
    public static final StreamCodec<ByteBuf, SoundMusicS2CPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SoundMusicS2CPacket::piece,
            ByteBufCodecs.STRING_UTF8, SoundMusicS2CPacket::state,
            ByteBufCodecs.FLOAT, SoundMusicS2CPacket::value,
            SoundMusicS2CPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
