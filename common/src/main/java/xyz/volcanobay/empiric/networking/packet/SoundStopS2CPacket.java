package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/** Stops one sound, or every sound when the id is {@link #ALL}. */
public record SoundStopS2CPacket(int id) implements CustomPacketPayload {

    public static final int ALL = 0;
    public static final CustomPacketPayload.Type<SoundStopS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("sound_stop"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SoundStopS2CPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SoundStopS2CPacket::id,
            SoundStopS2CPacket::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
