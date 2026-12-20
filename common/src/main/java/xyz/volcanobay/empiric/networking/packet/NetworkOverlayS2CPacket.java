package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.spatial.SpatialPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The networks of one type a player is viewing, as 4³-oct cells with a mask of their members. A hidden packet removes
 * the type's overlay.
 */
public record NetworkOverlayS2CPacket(String networkType, boolean visible,
                                      List<Network> networks) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<NetworkOverlayS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("network_overlay"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NetworkOverlayS2CPacket> CODEC = StreamCodec.of(NetworkOverlayS2CPacket::write, NetworkOverlayS2CPacket::read);

    public static NetworkOverlayS2CPacket hidden(String networkType) {
        return new NetworkOverlayS2CPacket(networkType, false, List.of());
    }

    private static void write(RegistryFriendlyByteBuf buffer, NetworkOverlayS2CPacket packet) {
        buffer.writeUtf(packet.networkType);
        buffer.writeBoolean(packet.visible);
        buffer.writeVarInt(packet.networks.size());
        for (Network network : packet.networks) {
            buffer.writeVarInt(network.id());
            buffer.writeVarInt(network.cells().size());
            for (Cell cell : network.cells()) {
                buffer.writeVarLong(Math.floorDiv(cell.x(), 4L));
                buffer.writeVarLong(Math.floorDiv(cell.y(), 4L));
                buffer.writeVarLong(Math.floorDiv(cell.z(), 4L));
                buffer.writeLong(cell.mask());
            }
        }
    }

    private static NetworkOverlayS2CPacket read(RegistryFriendlyByteBuf buffer) {
        String networkType = buffer.readUtf();
        boolean visible = buffer.readBoolean();
        int count = buffer.readVarInt();
        List<Network> networks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int id = buffer.readVarInt();
            int size = buffer.readVarInt();
            List<Cell> cells = new ArrayList<>(size);
            for (int j = 0; j < size; j++) {
                cells.add(new Cell(buffer.readVarLong() * 4, buffer.readVarLong() * 4, buffer.readVarLong() * 4, buffer.readLong()));
            }
            networks.add(new Network(id, cells));
        }
        return new NetworkOverlayS2CPacket(networkType, visible, networks);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record Network(int id, List<Cell> cells) {

        /**
         * Every member oct, expanded from the cell masks.
         */
        public Set<SpatialPos> members() {
            Set<SpatialPos> members = new HashSet<>();
            for (Cell cell : cells) {
                long bits = cell.mask();
                while (bits != 0) {
                    int bit = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    members.add(new SpatialPos(cell.x() + (bit & 3), cell.y() + (bit >> 4), cell.z() + (bit >> 2 & 3)));
                }
            }
            return members;
        }

        public int octCount() {
            int count = 0;
            for (Cell cell : cells) {
                count += Long.bitCount(cell.mask());
            }
            return count;
        }
    }

    /**
     * A 4³-oct cell whose lowest corner is the oct {@code (x, y, z)}, with its members as an {@code OctreeMasks} mask.
     */
    public record Cell(long x, long y, long z, long mask) {
    }
}
