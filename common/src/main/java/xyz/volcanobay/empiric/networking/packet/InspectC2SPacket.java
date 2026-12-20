package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * An action from the module inspector, as JSON. It sets fields, attaches or detaches a module, applies a prototype,
 * looks at something else, or closes.
 */
public record InspectC2SPacket(String json) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<InspectC2SPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("inspect_action"));
    public static final StreamCodec<ByteBuf, InspectC2SPacket> CODEC = ByteBufCodecs.stringUtf8(InspectS2CPacket.MAX_LENGTH).map(InspectC2SPacket::new, InspectC2SPacket::json);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
