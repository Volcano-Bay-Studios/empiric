package xyz.volcanobay.empiric.api.atmosphere.module;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.VolumeHolder;
import xyz.volcanobay.empiric.api.atmosphere.flow.AtmosphereVoxels;
import xyz.volcanobay.empiric.api.atmosphere.flow.FlowCell;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.volume.AtmosphereVolume;
import xyz.volcanobay.empiric.api.atmosphere.volume.PlanetAtmosphereVolume;
import xyz.volcanobay.empiric.api.behavior.ServerTickBehavior;
import xyz.volcanobay.empiric.api.network.NetworkModule;
import xyz.volcanobay.empiric.api.network.NetworkSpace;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.network.RegionGraph;
import xyz.volcanobay.empiric.core.network.SectionKeys;
import xyz.volcanobay.empiric.core.network.VoxelSection;
import xyz.volcanobay.empiric.system.*;

import java.util.ArrayList;
import java.util.List;

public class AtmosphereNetwork extends NetworkModule implements ServerTickBehavior, VolumeHolder {

    private static final double PLANET_VOLUME = 1_000_000;
    private static final int INTERVAL = 20;

    @Data
    private AtmosphereVolume volume = new AtmosphereVolume();
    @Data
    private boolean outdoors;
    private int timer;
    private RoomField flowField;
    private final List<RoomField> previousFlowFields = new ArrayList<>();
    private RoomField.Snapshot pendingFlow;
    private boolean rebuild;
    private boolean regrouped;
    private List<FlowCell> shape;
    private final List<RoomField> resealed = new ArrayList<>();

    private double gasVolume() {
        RegionGraph graph = space().graph();
        if (graph == null) {
            return 0;
        }
        if (!FlowSystem.SEALING.isEnabled()) {
            return octCount() / 8.0;
        }
        OctLevel octLevel = OctLevel.get(level());
        double[] octs = {0};
        forEachFragment((node, key, cell, mask) -> {
            VoxelSection section = graph.section(SectionKeys.x(key), SectionKeys.y(key), SectionKeys.z(key));
            if (section.uniformClass() == AtmosphereVoxels.NETWORK_OPEN) {
                octs[0] += cell == RegionGraph.WHOLE ? graph.nodeOcts(node) : Long.bitCount(mask);
                return;
            }
            NetworkSpace.visitOcts(key, cell, mask, (x, y, z) -> {
                int localX = (int) Math.floorMod(x, 32L);
                int localY = (int) Math.floorMod(y, 32L);
                int localZ = (int) Math.floorMod(z, 32L);
                if (section.memberClass(localX, localY, localZ) == AtmosphereVoxels.NETWORK_OPEN) {
                    octs[0] += 1;
                } else {
                    octs[0] += AtmosphereVoxels.gasFraction(octLevel.getBlockState(new OctPos(x, y, z)));
                }
            });
        });
        return octs[0] / 8;
    }

    /**
     * Outdoors air shares the planet's atmosphere, which never runs out. A room keeps its own air, and starts with the
     * level's atmosphere.
     */
    @Override
    public void update() {
        AtmosphereThermalSystem.roomsChanged();
        SeepageSystem.changed();
        if (flowField != null && regrouped) {
            previousFlowFields.add(flowField);
            flowField = null;
        }
        rebuild = flowField != null || pendingFlow != null || !previousFlowFields.isEmpty();
        regrouped = false;
        if (!level().isClientSide()) {
            outdoors = isOpen();
            if (outdoors && !volume.isReservoir() && volume.getTemperature() > 0) {
                OutdoorWakeSystem.breach(this);
            }
            if (outdoors) {
                OutdoorWakeSystem.reshaped(level());
            }
            if (outdoors != volume.isReservoir()) {
                volume = outdoors ? new PlanetAtmosphereVolume() : new AtmosphereVolume();
            }
        }
        this.volume.updateVolume(isWorldAtmosphere() ? PLANET_VOLUME : gasVolume());
        if (!level().isClientSide() && (isWorldAtmosphere() || volume.getTemperature() <= 0)) {
            volume.fill(AtmosphereSystem.levelAtmosphere(level()));
        }
        if (!level().isClientSide()) {
            shape = outdoors ? null : collectShape();
            if (!resealed.isEmpty() && !outdoors) {
                for (RoomField wake : resealed) {
                    wake.replaceShare(volume, this::contains);
                }
                previousFlowFields.addAll(resealed);
            }
            resealed.clear();
        }
        markDirty();
        if (rebuild && !level().isClientSide()) {
            RoomFlowSystem.resume(this);
        }
    }

    @Override
    public void serverTick() {
        if (++timer < INTERVAL) {
            return;
        }
        timer = 0;
        if (isWorldAtmosphere()) {
            volume.fill(AtmosphereSystem.levelAtmosphere(level()));
            markDirty();
        } else if (AtmosphereThermalSystem.exchange(this)) {
            markDirty();
        }
    }

    /**
     * The kept network takes in the absorbed one's air. Open air ignores it, so a breached room simply vents.
     */
    @Override
    public void onMerged(NetworkModule absorbed) {
        if (absorbed instanceof AtmosphereNetwork other) {
            SeepageSystem.changed();
            regrouped = true;
            if (outdoors && !other.outdoors && !level().isClientSide()) {
                OutdoorWakeSystem.breach(other);
            }
            if (other.flowField != null) {
                previousFlowFields.add(other.flowField);
            }
            previousFlowFields.addAll(other.previousFlowFields);
            volume.absorb(other.volume);
            markDirty();
        }
    }

    /**
     * A split takes its share of the air by size, or, while the room is awake, the gas its cells hold. A pocket sealed
     * off open air keeps the level atmosphere it was filled with.
     */
    @Override
    public void onSplit(NetworkModule split) {
        if (!(split instanceof AtmosphereNetwork other)) {
            return;
        }
        SeepageSystem.changed();
        if (volume.isReservoir()) {
            OutdoorWakeSystem.resealed(other);
            return;
        }
        regrouped = true;
        if (flowField != null) {
            other.previousFlowFields.add(flowField);
        }
        other.previousFlowFields.addAll(previousFlowFields);
        long ours = octCount();
        long theirs = other.octCount();
        if (ours + theirs > 0) {
            volume.splitInto(other.volume, (double) theirs / (ours + theirs));
            RoomField spread = flowField != null ? flowField : previousFlowFields.size() == 1 ? previousFlowFields.getFirst() : null;
            if (spread != null) {
                spread.shareSplit(volume, other.volume, other::contains);
            }
            markDirty();
            other.markDirty();
        }
    }

    /**
     * Whether this is outdoors air, part of the planet's atmosphere. Synced, so it also answers on the client.
     */
    public boolean isWorldAtmosphere() {
        return outdoors;
    }

    /**
     * The spread of this room's gas while it is awake, or null while it sleeps. Server only.
     */
    @Nullable
    public RoomField flowField() {
        return flowField;
    }

    /**
     * Sets or drops the field, which also lets go of the fields from before the last reshape and of any field still
     * being built.
     */
    @ApiStatus.Internal
    public void setFlowField(@Nullable RoomField field) {
        this.flowField = field;
        previousFlowFields.clear();
        pendingFlow = null;
        rebuild = false;
    }

    /**
     * The field being built for this room, handed over next tick, or null. A reshape drops it. Server only.
     */
    @ApiStatus.Internal
    @Nullable
    public RoomField.Snapshot pendingFlow() {
        return pendingFlow;
    }

    /**
     * Starts building a field for the room as it is now, which takes care of any reshape so far.
     */
    @ApiStatus.Internal
    public void setPendingFlow(@Nullable RoomField.Snapshot pending) {
        this.pendingFlow = pending;
        if (pending != null) {
            rebuild = false;
        }
    }

    /**
     * Hands over to a field that was built, letting go of the fields it took its gas from. Fields the room took in after
     * its snapshot stay, for the next build.
     */
    @ApiStatus.Internal
    public void takeOver(RoomField field, List<RoomField> replaced) {
        this.flowField = field;
        previousFlowFields.removeIf(old -> replaced.stream().anyMatch(other -> other == old));
        pendingFlow = null;
    }

    /**
     * Whether the room was reshaped since its last field was snapshotted, so another build should start once the one in
     * flight is done. Its field keeps running meanwhile. Merges and splits stop it until the next build, since their gas
     * was shared out by volume. Server only.
     */
    @ApiStatus.Internal
    public boolean wantsRebuild() {
        return rebuild;
    }

    /**
     * The fields the room had before it was reshaped while awake, until its new field is built.
     */
    @ApiStatus.Internal
    public List<RoomField> previousFlowFields() {
        return previousFlowFields;
    }

    /**
     * The room's cells, kept from its last reshape when it has at most {@link OutdoorWakeSystem#MAX_WAKE_CELLS}, so its
     * gas can spread into open air cell by cell if it is breached while asleep. Null for open air and larger rooms.
     */
    @ApiStatus.Internal
    @Nullable
    public List<FlowCell> shape() {
        return shape;
    }

    /**
     * Hands the room a wake that held some of its octs, whose gas it takes there at its next reshape.
     */
    @ApiStatus.Internal
    public void resealedFrom(RoomField wake) {
        resealed.add(wake);
    }

    private List<FlowCell> collectShape() {
        List<FlowCell> fragments = new ArrayList<>();
        boolean[] over = {false};
        forEachFragment((node, key, cell, mask) -> {
            int first = cell == RegionGraph.WHOLE ? 0 : cell;
            int last = cell == RegionGraph.WHOLE ? VoxelSection.CELLS - 1 : cell;
            for (int c = first; c <= last && !over[0]; c++) {
                if (fragments.size() >= OutdoorWakeSystem.MAX_WAKE_CELLS) {
                    over[0] = true;
                    return;
                }
                fragments.add(new FlowCell(SectionKeys.x(key) * 8L + (c & 7), SectionKeys.y(key) * 8L + (c >> 6), SectionKeys.z(key) * 8L + (c >> 3 & 7), mask));
            }
        });
        return over[0] ? null : fragments;
    }

    public AtmosphereVolume getVolume() {
        return volume;
    }

    @Override
    public Volume simulatedVolume() {
        return level().isClientSide() ? null : volume;
    }

    /**
     * A flowing room is stirred by how fast its gas moves.
     */
    @Override
    public double mixing() {
        return flowField == null ? 0 : Math.min(1, flowField.maxSpeed() / RoomFlowSystem.STIRRED_SPEED);
    }

    /**
     * A flowing room runs its reactions per cell, so they happen where the gas is.
     */
    @Override
    public boolean reactsInVolume() {
        return flowField == null && previousFlowFields.isEmpty();
    }
}
