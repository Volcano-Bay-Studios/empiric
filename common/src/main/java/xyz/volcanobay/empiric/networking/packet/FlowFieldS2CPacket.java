package xyz.volcanobay.empiric.networking.packet;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.atmosphere.flow.WakeScaling;

import java.util.ArrayList;
import java.util.List;

/**
 * The flow cells around a player with their smoothed gas velocity, for flow tracers. An empty packet clears them.
 *
 * @param seed    whether the player has the tracer view on, so the client seeds tracers through the cells
 * @param sources the tracer blocks near the player
 */
public record FlowFieldS2CPacket(boolean seed, List<Cell> cells, List<Source> sources) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<FlowFieldS2CPacket> TYPE = new CustomPacketPayload.Type<>(Empiric.id("flow_field"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlowFieldS2CPacket> CODEC = StreamCodec.of(FlowFieldS2CPacket::write, FlowFieldS2CPacket::read);

    private static void write(RegistryFriendlyByteBuf buffer, FlowFieldS2CPacket packet) {
        buffer.writeBoolean(packet.seed);
        buffer.writeVarInt(packet.cells.size());
        for (Cell cell : packet.cells) {
            buffer.writeVarLong(Math.floorDiv(cell.x(), 4L));
            buffer.writeVarLong(Math.floorDiv(cell.y(), 4L));
            buffer.writeVarLong(Math.floorDiv(cell.z(), 4L));
            buffer.writeLong(cell.mask());
            buffer.writeFloat(cell.vx());
            buffer.writeFloat(cell.vy());
            buffer.writeFloat(cell.vz());
            buffer.writeBoolean(cell.opening());
            buffer.writeByte(cell.span());
        }
        buffer.writeVarInt(packet.sources.size());
        for (Source source : packet.sources) {
            buffer.writeBlockPos(source.pos());
            buffer.writeDouble(source.x());
            buffer.writeDouble(source.y());
            buffer.writeDouble(source.z());
            buffer.writeVarInt(source.interval());
            buffer.writeFloat(source.turbulence());
        }
    }

    private static FlowFieldS2CPacket read(RegistryFriendlyByteBuf buffer) {
        boolean seed = buffer.readBoolean();
        int count = buffer.readVarInt();
        List<Cell> cells = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long x = buffer.readVarLong() * 4;
            long y = buffer.readVarLong() * 4;
            long z = buffer.readVarLong() * 4;
            long mask = buffer.readLong();
            float vx = buffer.readFloat();
            float vy = buffer.readFloat();
            float vz = buffer.readFloat();
            boolean opening = buffer.readBoolean();
            int span = Math.max(1, Math.min(WakeScaling.LARGEST, buffer.readByte()));
            cells.add(new Cell(x, y, z, mask, vx, vy, vz, opening, span));
        }
        int sourceCount = buffer.readVarInt();
        List<Source> sources = new ArrayList<>(sourceCount);
        for (int i = 0; i < sourceCount; i++) {
            sources.add(new Source(buffer.readBlockPos(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readVarInt(), buffer.readFloat()));
        }
        return new FlowFieldS2CPacket(seed, cells, sources);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /**
     * One pocket of a cell whose 4³-oct block starts at the oct {@code (x, y, z)}, with its octs as an
     * {@code OctreeMasks} mask and its gas velocity in m/s.
     *
     * @param opening whether a vent, a fan or another opening in a wall takes gas from it, so tracers there go in
     * @param span    the cell's size in 4³-oct blocks per axis
     */
    public record Cell(long x, long y, long z, long mask, float vx, float vy, float vz, boolean opening, int span) {

        public Cell(long x, long y, long z, long mask, float vx, float vy, float vz, boolean opening) {
            this(x, y, z, mask, vx, vy, vz, opening, 1);
        }
    }

    /**
     * A tracer block, releasing a tracer every {@code interval} ticks from around the point {@code (x, y, z)} in blocks.
     *
     * @param turbulence the eddy speed as a fraction of the wind speed
     */
    public record Source(BlockPos pos, double x, double y, double z, int interval, float turbulence) {
    }
}
