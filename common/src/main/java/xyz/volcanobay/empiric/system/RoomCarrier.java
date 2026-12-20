package xyz.volcanobay.empiric.system;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.AtmosphereVolume;
import xyz.volcanobay.empiric.api.move.BlockMove;
import xyz.volcanobay.empiric.api.network.NetworkSpace;
import xyz.volcanobay.empiric.api.oct.OctPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Carries the gas of rooms whose every wall moves. The gas is taken out before the move, so the room left behind spills
 * nothing when its walls leave, and poured into the room the walls make at their new place.
 */
final class RoomCarrier {

    private RoomCarrier() {
    }

    static List<Room> capture(Level level, Set<BlockPos> moved) {
        if (!AtmosphereSystem.ATMOSPHERE.isEnabled()) {
            return null;
        }
        List<Room> rooms = new ArrayList<>();
        NetworkSpace<AtmosphereNetwork> space = AtmosphereSystem.ATMOSPHERE.get(level);
        IntOpenHashSet seen = new IntOpenHashSet();
        for (BlockPos pos : moved) {
            for (Direction direction : Direction.values()) {
                BlockPos beside = pos.relative(direction);
                if (moved.contains(beside)) {
                    continue;
                }
                for (int octant = 0; octant < 8; octant++) {
                    AtmosphereNetwork room = space.getNetwork(new OctPos(beside, octant));
                    if (room == null || room.isWorldAtmosphere() || !seen.add(room.id())) {
                        continue;
                    }
                    if (walledBy(room, moved)) {
                        rooms.add(take(room));
                    }
                }
            }
        }
        return rooms.isEmpty() ? null : rooms;
    }

    static void restore(BlockMove move, List<Room> rooms) {
        if (!AtmosphereSystem.ATMOSPHERE.isEnabled()) {
            return;
        }
        NetworkSpace<AtmosphereNetwork> space = AtmosphereSystem.ATMOSPHERE.get(move.to());
        space.flush();
        for (Room room : rooms) {
            AtmosphereNetwork target = space.getNetwork(move.newPos(room.member()));
            if (target != null && !target.isWorldAtmosphere()) {
                room.gas().splitInto(target.getVolume(), 1);
                target.markDirty();
            }
        }
    }

    private static boolean walledBy(AtmosphereNetwork room, Set<BlockPos> moved) {
        if (room.touchesUnloaded()) {
            return false;
        }
        boolean[] inside = {true};
        BlockPos.MutableBlockPos wall = new BlockPos.MutableBlockPos();
        room.forEachBoundary((x, y, z, direction) -> {
            if (inside[0] && !moved.contains(wall.set(Math.floorDiv(x, 2), Math.floorDiv(y, 2), Math.floorDiv(z, 2)))) {
                inside[0] = false;
            }
        });
        return inside[0];
    }

    private static Room take(AtmosphereNetwork room) {
        OctPos[] member = {null};
        room.forEachOct((x, y, z) -> {
            if (member[0] == null) {
                member[0] = new OctPos(x, y, z);
            }
        });
        AtmosphereVolume gas = new AtmosphereVolume();
        room.getVolume().splitInto(gas, 1);
        room.setFlowField(null);
        room.markDirty();
        return new Room(member[0], gas);
    }

    record Room(OctPos member, AtmosphereVolume gas) {
    }
}
