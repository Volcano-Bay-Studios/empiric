package xyz.volcanobay.empiric.api.network;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import xyz.volcanobay.empiric.api.oct.OctUtil;
import xyz.volcanobay.empiric.core.network.VoxelSection;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;
import xyz.volcanobay.empiric.oct.FullOctBlock;
import xyz.volcanobay.empiric.oct.FullOctBlockEntity;

import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * Builds the {@link VoxelSection} of a network type from a chunk section. A section is 16³ blocks, or 32³ octs.
 */
public final class VoxelSections {

    private VoxelSections() {
    }

    /**
     * The members of {@code type} in the section at {@code sectionIndex} of a loaded chunk. Main thread only.
     */
    public static VoxelSection build(NetworkType<?> type, LevelChunk chunk, int sectionIndex) {
        Reference2IntOpenHashMap<BlockState> classes = new Reference2IntOpenHashMap<>();
        classes.defaultReturnValue(-1);
        Reference2IntOpenHashMap<BlockState> octClasses = new Reference2IntOpenHashMap<>();
        octClasses.defaultReturnValue(-1);
        return build(chunk, sectionIndex, state -> lookup(classes, state, type::classify), state -> lookup(octClasses, state, type::classifyOct), chunk::getBlockEntity);
    }

    /**
     * Classifies on the main thread every block state a section holds and every oct state of its oct blocks, so
     * {@link Prepared#build} can then run on another thread. Call once per section, all before any worker starts.
     */
    public static void prepare(NetworkType<?> type, LevelChunk chunk, int sectionIndex, Prepared prepared) {
        if (prepared.chunks.add(chunk.getPos().toLong())) {
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                if (chunk.getBlockEntity(pos) instanceof FullOctBlockEntity octs) {
                    for (int octant = 0; octant < 8; octant++) {
                        lookup(prepared.octClasses, octs.getOctState(octant), type::classifyOct);
                    }
                }
            }
        }
        lookup(prepared.classes, Blocks.AIR.defaultBlockState(), type::classify);
        PalettedContainer<BlockState> states = chunk.getSection(sectionIndex).getStates();
        boolean global = states.maybeHas(state -> {
            lookup(prepared.classes, state, type::classify);
            return false;
        });
        if (global) {
            states.getAll(state -> lookup(prepared.classes, state, type::classify));
        }
    }

    private static int lookup(Reference2IntOpenHashMap<BlockState> classes, BlockState state, ToIntFunction<BlockState> classify) {
        int value = classes.getInt(state);
        if (value < 0) {
            value = classify.applyAsInt(state);
            classes.put(state, value);
        }
        return value;
    }

    private static VoxelSection build(LevelChunk chunk, int sectionIndex, ToIntFunction<BlockState> classify, ToIntFunction<BlockState> classifyOct, Function<BlockPos, BlockEntity> blockEntities) {
        LevelChunkSection section = chunk.getSection(sectionIndex);
        if (section.hasOnlyAir()) {
            int air = classify.applyAsInt(Blocks.AIR.defaultBlockState());
            return air == 0 ? VoxelSection.EMPTY : VoxelSection.full(air);
        }
        int originX = chunk.getPos().getMinBlockX();
        int originY = chunk.getSectionYFromSectionIndex(sectionIndex) << 4;
        int originZ = chunk.getPos().getMinBlockZ();
        long[] members = new long[VoxelSection.CELLS];
        byte[] octClasses = new byte[VoxelSection.OCTS];
        int firstClass = 0;
        boolean mixed = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    FullOctBlockEntity octs = null;
                    if (state.getBlock() instanceof FullOctBlock) {
                        BlockEntity blockEntity = blockEntities.apply(pos.set(originX + x, originY + y, originZ + z));
                        if (blockEntity instanceof FullOctBlockEntity octBlockEntity) {
                            octs = octBlockEntity;
                        }
                    }
                    int blockClass = 0;
                    if (octs == null) {
                        blockClass = classify.applyAsInt(state);
                        if (blockClass == 0) {
                            continue;
                        }
                    }
                    for (int octant = 0; octant < 8; octant++) {
                        int octClass = octs == null ? blockClass : classifyOct.applyAsInt(octs.getOctState(octant));
                        if (octClass == 0) {
                            continue;
                        }
                        if (firstClass == 0) {
                            firstClass = octClass;
                        } else if (octClass != firstClass) {
                            mixed = true;
                        }
                        int octX = x * 2 + OctUtil.x(octant);
                        int octY = y * 2 + OctUtil.y(octant);
                        int octZ = z * 2 + OctUtil.z(octant);
                        members[VoxelSection.cell(octX >> 2, octY >> 2, octZ >> 2)] |= OctreeMasks.bit(octX & 3, octY & 3, octZ & 3);
                        octClasses[VoxelSection.octIndex(octX, octY, octZ)] = (byte) octClass;
                    }
                }
            }
        }
        if (firstClass == 0) {
            return VoxelSection.EMPTY;
        }
        if (!mixed) {
            return VoxelSection.of(members, firstClass);
        }
        VoxelSection.Builder builder = VoxelSection.builder();
        for (int cell = 0; cell < VoxelSection.CELLS; cell++) {
            long mask = members[cell];
            while (mask != 0) {
                int bit = Long.numberOfTrailingZeros(mask);
                mask &= mask - 1;
                int index = cell << 6 | bit;
                builder.set(octX(index), octY(index), octZ(index), octClasses[index] & 0xFF);
            }
        }
        return builder.build();
    }

    private static int octX(int index) {
        return (index >> 6 & 7) << 2 | index & 3;
    }

    private static int octY(int index) {
        return (index >> 12) << 2 | index >> 4 & 3;
    }

    private static int octZ(int index) {
        return (index >> 9 & 7) << 2 | index >> 2 & 3;
    }

    /**
     * The classes of every state a batch of sections holds, filled by {@link #prepare} on the main thread. Once filled
     * it is only read, so {@link #build} may run for many sections at once on other threads while the main thread
     * waits and nothing changes the chunks.
     */
    public static final class Prepared {

        private final Reference2IntOpenHashMap<BlockState> classes = new Reference2IntOpenHashMap<>();
        private final Reference2IntOpenHashMap<BlockState> octClasses = new Reference2IntOpenHashMap<>();
        private final LongOpenHashSet chunks = new LongOpenHashSet();

        public Prepared() {
            classes.defaultReturnValue(-1);
            octClasses.defaultReturnValue(-1);
        }

        /**
         * Builds a prepared section. Safe off the main thread while the chunk doesn't change.
         */
        public VoxelSection build(LevelChunk chunk, int sectionIndex) {
            Map<BlockPos, BlockEntity> blockEntities = chunk.getBlockEntities();
            return VoxelSections.build(chunk, sectionIndex, this::classOf, this::octClassOf, blockEntities::get);
        }

        private int classOf(BlockState state) {
            int value = classes.getInt(state);
            return value < 0 ? 0 : value;
        }

        private int octClassOf(BlockState state) {
            int value = octClasses.getInt(state);
            return value < 0 ? 0 : value;
        }
    }
}
