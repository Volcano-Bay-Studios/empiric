package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/** Asks the client to print its voices, or only its render budget, to chat. */
public record SoundDebugS2CPacket(boolean listVoices) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SoundDebugS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("sound_debug"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SoundDebugS2CPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SoundDebugS2CPacket::listVoices,
            SoundDebugS2CPacket::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
