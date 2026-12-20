package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * Asks the server for a copy of a block with its modules, since only the server has all of their saved data.
 */
public record BlockCopyC2SPacket(BlockPos pos, int selected) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<BlockCopyC2SPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("block_copy"));
    public static final StreamCodec<ByteBuf, BlockCopyC2SPacket> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BlockCopyC2SPacket::pos,
            ByteBufCodecs.VAR_INT, BlockCopyC2SPacket::selected,
            BlockCopyC2SPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
