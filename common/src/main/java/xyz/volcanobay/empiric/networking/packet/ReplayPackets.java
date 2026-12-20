package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * The registry replay, sent while a player joins and before the loader syncs registry ids. Registered by each loader's
 * glue, since Veil only covers the play phase.
 */
public final class ReplayPackets {

    public static final int MAX_JSON = 4 * 1024 * 1024;

    private ReplayPackets() {
    }

    /**
     * The entries the server made at runtime and the ones it removed, as JSON.
     */
    public record Entries(String json) implements CustomPacketPayload {

        public static final Type<Entries> TYPE = new Type<>(Empiric.id("replay_entries"));
        public static final StreamCodec<ByteBuf, Entries> CODEC = ByteBufCodecs.stringUtf8(MAX_JSON).map(Entries::new, Entries::json);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * The client made the entries, or couldn't, in which case {@code error} says why.
     */
    public record Done(String error) implements CustomPacketPayload {

        public static final Type<Done> TYPE = new Type<>(Empiric.id("replay_done"));
        public static final StreamCodec<ByteBuf, Done> CODEC = ByteBufCodecs.stringUtf8(32 * 1024).map(Done::new, Done::error);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
