package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * A message to Empiric Studio as JSON: a reply to a request, or an event such as opening Studio or a file changing.
 */
public record StudioS2CPacket(String json) implements CustomPacketPayload {

    public static final int MAX_LENGTH = 4 * 1024 * 1024;
    public static final CustomPacketPayload.Type<StudioS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("studio"));
    public static final StreamCodec<ByteBuf, StudioS2CPacket> CODEC = ByteBufCodecs.stringUtf8(MAX_LENGTH).map(StudioS2CPacket::new, StudioS2CPacket::json);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
