package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * Asks the server to move a thing, which the client already did in its own world. See
 * {@link xyz.volcanobay.empiric.api.thing.ThingMoves}.
 */
public record ThingMoveC2SPacket(CompoundTag move) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ThingMoveC2SPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("thing_move"));
    public static final StreamCodec<ByteBuf, ThingMoveC2SPacket> CODEC = ByteBufCodecs.COMPOUND_TAG.map(ThingMoveC2SPacket::new, ThingMoveC2SPacket::move);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
