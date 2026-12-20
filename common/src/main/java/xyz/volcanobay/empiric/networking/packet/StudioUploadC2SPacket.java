package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * One piece of a file uploaded from Empiric Studio into a pack. Pieces arrive in order, {@code index} counting from 0
 * up to {@code total - 1}.
 */
public record StudioUploadC2SPacket(String pack, String path, int index, int total, byte[] data) implements CustomPacketPayload {

    /**
     * Below the 32 KiB limit on packets from clients, with room for the rest of the packet.
     */
    public static final int CHUNK_SIZE = 30 * 1024;
    public static final CustomPacketPayload.Type<StudioUploadC2SPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("studio_upload"));
    public static final StreamCodec<ByteBuf, StudioUploadC2SPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(256), StudioUploadC2SPacket::pack,
            ByteBufCodecs.stringUtf8(512), StudioUploadC2SPacket::path,
            ByteBufCodecs.VAR_INT, StudioUploadC2SPacket::index,
            ByteBufCodecs.VAR_INT, StudioUploadC2SPacket::total,
            ByteBufCodecs.byteArray(CHUNK_SIZE), StudioUploadC2SPacket::data,
            StudioUploadC2SPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
