package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

import java.util.UUID;

/**
 * Asks the server to run an action of a thing.
 */
public record ActionC2SPacket(UUID thing, String action) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ActionC2SPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("action"));
    public static final StreamCodec<ByteBuf, ActionC2SPacket> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ActionC2SPacket::thing,
            ByteBufCodecs.stringUtf8(256), ActionC2SPacket::action,
            ActionC2SPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
