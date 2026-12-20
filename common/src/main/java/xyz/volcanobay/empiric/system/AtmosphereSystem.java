package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.atmosphere.LevelAtmosphere;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.AtmosphereVoxels;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.module.BloodstreamModule;
import xyz.volcanobay.empiric.api.atmosphere.module.ItemVolumeModule;
import xyz.volcanobay.empiric.api.atmosphere.module.VolumeNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.PlanetAtmosphereVolume;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.api.data.DataTargets;
import xyz.volcanobay.empiric.api.data.GameDataType;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.module.ItemModuleType;
import xyz.volcanobay.empiric.api.move.BlockCarrier;
import xyz.volcanobay.empiric.api.move.SubLevelSpace;
import xyz.volcanobay.empiric.api.network.NetworkSpace;
import xyz.volcanobay.empiric.api.network.NetworkType;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.entry.DataEntrySystem;
import xyz.volcanobay.empiric.core.registry.Register;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class AtmosphereSystem {

    @Register
    public static final NetworkType<VolumeNetwork> VOLUME = new NetworkType<>(Empiric.id("volume"), VolumeNetwork.class, VolumeNetwork::new);
    /**
     * The air of each dimension, which also sets the dimension's ambient temperature.
     */
    public static final GameDataType<LevelAtmosphere> LEVEL_ATMOSPHERE = GameDataType.builder(Empiric.id("level_atmosphere"), LevelAtmosphere.class, LevelAtmosphere::new)
            .dimensions()
            .build();
    @Register
    public static final NetworkType<AtmosphereNetwork> ATMOSPHERE = new NetworkType<>(Empiric.id("atmosphere"), AtmosphereNetwork.class, AtmosphereNetwork::new) {
        @Override
        public int classify(BlockState state) {
            return AtmosphereVoxels.networkClass(state);
        }

        @Override
        public int generation() {
            return SealingSystem.generation() * 2 + (FlowSystem.SEALING.isEnabled() ? 1 : 0);
        }

        @Override
        public boolean isOpen(NetworkSpace<AtmosphereNetwork> space, int component) {
            return isOutdoors(space, component);
        }
    };
    @Register(value = "bloodstream", after = {"empiric:volume", "empiric:atmosphere"})
    public static final HolderModuleType<BloodstreamModule, EntityAttachment, Entity> BLOODSTREAM = HolderModuleType.ENTITY.builder(BloodstreamModule.class, BloodstreamModule::new)
            .autoAttach(attachment -> attachment.entity() instanceof LivingEntity)
            .requires(VOLUME.moduleType(), ATMOSPHERE.moduleType())
            .build();
    @Register("item_volume")
    public static final ItemModuleType<ItemVolumeModule> ITEM_VOLUME = ItemModuleType.builder(ItemVolumeModule.class, ItemVolumeModule::new).build();

    @Register("room_gas")
    public static final BlockCarrier<?> ROOM_GAS = BlockCarrier.of(RoomCarrier::capture, RoomCarrier::restore);

    private static final double OUTSIDE_VOLUME = 1_000_000;
    private static volatile Outside outside;

    private AtmosphereSystem() {
    }

    public static void registerData(DataEntrySystem data) {
        data.register(LEVEL_ATMOSPHERE);
        SealingSystem.registerData(data);
    }

    public static LevelAtmosphere levelAtmosphere(Level level) {
        return levelAtmosphere(level.dimension());
    }

    /**
     * The air of a dimension, the overworld's if it has no entry, or the defaults.
     */
    public static LevelAtmosphere levelAtmosphere(ResourceKey<Level> dimension) {
        LevelAtmosphere found = LEVEL_ATMOSPHERE.find(DataTargets.DIMENSIONS, dimension);
        if (found == null) {
            found = LEVEL_ATMOSPHERE.find(DataTargets.DIMENSIONS, Level.OVERWORLD);
        }
        return found == null ? LEVEL_ATMOSPHERE.defaultValue() : found;
    }

    /**
     * The open air of a level at a world height, by its {@link LevelAtmosphere#scaleHeight} and
     * {@link LevelAtmosphere#lapseRate}. The level's own air when it doesn't change with height.
     */
    public static LevelAtmosphere ambientAt(Level level, double worldY) {
        return levelAtmosphere(level).at(worldY);
    }

    /**
     * The world height of a point, which for a point in a Sable sub-level's plot is where the sub-level is now.
     */
    public static double worldHeight(Level level, double x, double y, double z) {
        SubLevelSpace.Frame frame = SubLevelSpace.frame(level, BlockPos.containing(x, y, z));
        return frame == null ? y : frame.toWorld(new Vector3d(x, y, z)).y;
    }

    /**
     * The world height of an oct's centre, as {@link #worldHeight(Level, double, double, double)}.
     */
    public static double worldHeight(Level level, OctPos pos) {
        return worldHeight(level, (pos.getLongX() + 0.5) / 2, (pos.getLongY() + 0.5) / 2, (pos.getLongZ() + 0.5) / 2);
    }

    /**
     * Open air as a room or wake at a world height meets it. That is {@code reservoir}, the level's open air network
     * volume, when the air doesn't change with height, and otherwise a reservoir like it filled with the air at that
     * height. Like any reservoir it doesn't change when gas or heat is moved into it.
     */
    public static Volume outsideAt(Level level, Volume reservoir, double worldY) {
        LevelAtmosphere atmosphere = levelAtmosphere(level);
        if (!atmosphere.variesWithHeight()) {
            return reservoir;
        }
        Outside cached = outside;
        if (cached == null || !cached.holds(atmosphere)) {
            cached = new Outside(atmosphere, atmosphere.temperature, atmosphere.pressure, atmosphere.seaLevel, atmosphere.scaleHeight, atmosphere.lapseRate, atmosphere.minTemperature, new ConcurrentHashMap<>());
            outside = cached;
        }
        return cached.byHeight.computeIfAbsent((int) Math.round(worldY), height -> {
            PlanetAtmosphereVolume volume = new PlanetAtmosphereVolume();
            volume.updateVolume(OUTSIDE_VOLUME);
            volume.fill(atmosphere.at(height));
            return volume;
        });
    }

    private record Outside(LevelAtmosphere atmosphere, double temperature, double pressure, double seaLevel, double scaleHeight, double lapseRate, double minTemperature, Map<Integer, Volume> byHeight) {

        boolean holds(LevelAtmosphere other) {
            return atmosphere == other && temperature == other.temperature && pressure == other.pressure && seaLevel == other.seaLevel
                    && scaleHeight == other.scaleHeight && lapseRate == other.lapseRate && minTemperature == other.minTemperature;
        }
    }

    /**
     * Whether an atmosphere network is outdoors air, by the level's {@link LevelAtmosphere#outdoors} rule. Air that
     * doesn't count is a room, however large it is.
     */
    public static boolean isOutdoors(NetworkSpace<?> space, int component) {
        String rule = levelAtmosphere(space.level()).outdoors;
        boolean unloaded = "unloaded".equals(rule) || "auto".equals(rule) && space.level().dimensionType().hasCeiling();
        return unloaded ? space.touchesUnloaded(component) : space.touchesSky(component);
    }
}
