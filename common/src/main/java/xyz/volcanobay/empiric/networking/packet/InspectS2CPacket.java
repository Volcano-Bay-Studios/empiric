package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * Opens or refreshes the module inspector with a JSON snapshot of what it looks at.
 */
public record InspectS2CPacket(String json) implements CustomPacketPayload {

    public static final int MAX_LENGTH = 4 * 1024 * 1024;
    public static final CustomPacketPayload.Type<InspectS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("inspect"));
    public static final StreamCodec<ByteBuf, InspectS2CPacket> CODEC = ByteBufCodecs.stringUtf8(MAX_LENGTH).map(InspectS2CPacket::new, InspectS2CPacket::json);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
