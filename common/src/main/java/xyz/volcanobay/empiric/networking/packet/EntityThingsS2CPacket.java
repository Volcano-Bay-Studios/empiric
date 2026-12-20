package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

public record EntityThingsS2CPacket(int entityId, CompoundTag things) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<EntityThingsS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("entity_things"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EntityThingsS2CPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EntityThingsS2CPacket::entityId,
            ByteBufCodecs.COMPOUND_TAG, EntityThingsS2CPacket::things,
            EntityThingsS2CPacket::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
