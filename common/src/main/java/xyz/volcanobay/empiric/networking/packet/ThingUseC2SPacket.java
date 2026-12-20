package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * Tells the server a player used a hand on something on an entity's body, which the server aims at again.
 */
public record ThingUseC2SPacket(int hand) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ThingUseC2SPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("thing_use"));
    public static final StreamCodec<ByteBuf, ThingUseC2SPacket> CODEC = ByteBufCodecs.VAR_INT.map(ThingUseC2SPacket::new, ThingUseC2SPacket::hand);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
