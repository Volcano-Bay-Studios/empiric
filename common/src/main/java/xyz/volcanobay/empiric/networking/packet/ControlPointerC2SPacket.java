package xyz.volcanobay.empiric.networking.packet;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

/**
 * A pointer action on a control, which the client already applied in its own world. See
 * {@link xyz.volcanobay.empiric.api.thing.ThingControls}.
 */
public record ControlPointerC2SPacket(CompoundTag pointer) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ControlPointerC2SPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("control_pointer"));
    public static final StreamCodec<ByteBuf, ControlPointerC2SPacket> CODEC = ByteBufCodecs.COMPOUND_TAG.map(ControlPointerC2SPacket::new, ControlPointerC2SPacket::pointer);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
