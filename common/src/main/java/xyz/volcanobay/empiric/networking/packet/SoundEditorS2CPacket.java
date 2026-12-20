package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/** Opens the sound editor on the client, on a sound or, if empty, on the first one loaded. */
public record SoundEditorS2CPacket(String sound) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SoundEditorS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("sound_editor"));
    public static final StreamCodec<ByteBuf, SoundEditorS2CPacket> CODEC = ByteBufCodecs.STRING_UTF8.map(SoundEditorS2CPacket::new, SoundEditorS2CPacket::sound);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
