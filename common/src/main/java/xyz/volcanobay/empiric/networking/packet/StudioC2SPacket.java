package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * A request from Empiric Studio as JSON, such as listing, reading or saving a file.
 */
public record StudioC2SPacket(String json) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<StudioC2SPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("studio_request"));
    public static final StreamCodec<ByteBuf, StudioC2SPacket> CODEC = ByteBufCodecs.stringUtf8(StudioS2CPacket.MAX_LENGTH).map(StudioC2SPacket::new, StudioC2SPacket::json);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
