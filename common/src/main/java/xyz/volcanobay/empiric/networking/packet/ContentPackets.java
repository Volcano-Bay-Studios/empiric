package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * The packets of the content download, sent while a player is joining (the configuration phase), before the world
 * loads. They are registered by each loader's glue, not through Veil, since Veil only covers the play phase.
 */
public final class ContentPackets {

    public static final int MAX_JSON = 4 * 1024 * 1024;
    public static final int CHUNK_SIZE = 256 * 1024;

    private ContentPackets() {
    }

    /**
     * The server's manifest, as JSON.
     */
    public record Manifest(String json) implements CustomPacketPayload {

        public static final Type<Manifest> TYPE = new Type<>(Empiric.id("content_manifest"));
        public static final StreamCodec<ByteBuf, Manifest> CODEC = ByteBufCodecs.stringUtf8(MAX_JSON).map(Manifest::new, Manifest::json);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One piece of a file. Pieces of a file arrive in order.
     */
    public record Chunk(String hash, byte[] data) implements CustomPacketPayload {

        public static final Type<Chunk> TYPE = new Type<>(Empiric.id("content_chunk"));
        public static final StreamCodec<ByteBuf, Chunk> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), Chunk::hash,
                ByteBufCodecs.byteArray(CHUNK_SIZE), Chunk::data,
                Chunk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * What the client wants. It is {@code get} with a {@code hash} for one file, or {@code done} with the {@code choice}
     * ({@code trust} or {@code skip}) once it has what it needs.
     */
    public record Action(String json) implements CustomPacketPayload {

        public static final Type<Action> TYPE = new Type<>(Empiric.id("content_action"));
        public static final StreamCodec<ByteBuf, Action> CODEC = ByteBufCodecs.stringUtf8(64 * 1024).map(Action::new, Action::json);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
