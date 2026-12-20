package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;

import java.util.ArrayList;
import java.util.List;

/**
 * The cells of the awake rooms around a player, each with one quantized value for the debug view. A hidden packet
 * removes the view.
 *
 * @param mode The ordinal of {@code FlowOverlaySystem.Mode}
 */
public record FlowOverlayS2CPacket(boolean visible, int mode, List<Cell> cells) implements CustomPacketPayload {

    public static final int VELOCITY = 1;
    public static final CustomPacketPayload.Type<FlowOverlayS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("flow_overlay"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlowOverlayS2CPacket> CODEC = StreamCodec.of(FlowOverlayS2CPacket::write, FlowOverlayS2CPacket::read);

    public static FlowOverlayS2CPacket hidden() {
        return new FlowOverlayS2CPacket(false, 0, List.of());
    }

    private static void write(RegistryFriendlyByteBuf buffer, FlowOverlayS2CPacket packet) {
        buffer.writeBoolean(packet.visible);
        buffer.writeVarInt(packet.mode);
        buffer.writeVarInt(packet.cells.size());
        for (Cell cell : packet.cells) {
            buffer.writeVarLong(Math.floorDiv(cell.x(), 4L));
            buffer.writeVarLong(Math.floorDiv(cell.y(), 4L));
            buffer.writeVarLong(Math.floorDiv(cell.z(), 4L));
            buffer.writeLong(cell.mask());
            buffer.writeByte(cell.value());
            buffer.writeByte(cell.span());
            if (packet.mode == VELOCITY) {
                buffer.writeByte(cell.vx());
                buffer.writeByte(cell.vy());
                buffer.writeByte(cell.vz());
            }
        }
    }

    private static FlowOverlayS2CPacket read(RegistryFriendlyByteBuf buffer) {
        boolean visible = buffer.readBoolean();
        int mode = buffer.readVarInt();
        int count = buffer.readVarInt();
        List<Cell> cells = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long x = buffer.readVarLong() * 4;
            long y = buffer.readVarLong() * 4;
            long z = buffer.readVarLong() * 4;
            long mask = buffer.readLong();
            int value = buffer.readUnsignedByte();
            int span = Math.max(1, Math.min(4, buffer.readByte()));
            int vx = mode == VELOCITY ? buffer.readByte() : 0;
            int vy = mode == VELOCITY ? buffer.readByte() : 0;
            int vz = mode == VELOCITY ? buffer.readByte() : 0;
            cells.add(new Cell(x, y, z, mask, value, vx, vy, vz, span));
        }
        return new FlowOverlayS2CPacket(visible, mode, cells);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /**
     * A cell whose 4³-oct block starts at the oct {@code (x, y, z)}, with its octs as an {@code OctreeMasks} mask.
     *
     * @param value 0 to 255, read by the view's mode
     * @param vx    The gas velocity in the velocity mode, -127 to 127 for {@code ±FlowOverlaySystem.FAST} m/s, else 0
     * @param span  The cell's size in 4³-oct blocks per axis
     */
    public record Cell(long x, long y, long z, long mask, int value, int vx, int vy, int vz, int span) {

        public Cell(long x, long y, long z, long mask, int value, int vx, int vy, int vz) {
            this(x, y, z, mask, value, vx, vy, vz, 1);
        }
    }
}
