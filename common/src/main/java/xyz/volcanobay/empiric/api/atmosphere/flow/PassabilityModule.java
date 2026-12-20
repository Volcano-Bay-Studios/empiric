package xyz.volcanobay.empiric.api.atmosphere.flow;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import xyz.volcanobay.empiric.api.attachment.ChunkAttachment;
import xyz.volcanobay.empiric.api.oct.OctUtil;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;
import xyz.volcanobay.empiric.oct.FullOctBlock;
import xyz.volcanobay.empiric.oct.FullOctBlockEntity;
import xyz.volcanobay.empiric.system.McSystems;
import xyz.volcanobay.empiric.system.PassabilitySystem;
import xyz.volcanobay.empiric.system.SealingSystem;

/**
 * The passability snapshots of one chunk, built per section the first time something asks for them. Get it with
 * {@code FlowSystem.PASSABILITY}. Only read it on the main thread, and hand the snapshots to workers.
 */
public class PassabilityModule extends Module<ChunkAttachment> {

    private PassabilitySection[] sections;
    private int generation;

    public LevelChunk chunk() {
        return attachment().chunk();
    }

    /**
     * The snapshot of a section by section index, built now if it is missing or out of date.
     */
    public PassabilitySection section(int sectionIndex) {
        McSystems.guard("PassabilityModule.section");
        LevelChunk chunk = chunk();
        int current = SealingSystem.generation();
        if (sections == null || generation != current) {
            sections = new PassabilitySection[chunk.getSectionsCount()];
            generation = current;
        }
        PassabilitySection section = sections[sectionIndex];
        if (section == null) {
            section = build(chunk, sectionIndex);
            sections[sectionIndex] = section;
        }
        return section;
    }

    /**
     * The snapshot of a section if it is built and up to date, or null.
     */
    public PassabilitySection cached(int sectionIndex) {
        return sections == null || generation != SealingSystem.generation() ? null : sections[sectionIndex];
    }

    /**
     * Drops the snapshot of a section so the next request rebuilds it.
     */
    public void invalidate(int sectionIndex) {
        if (sections != null && sectionIndex >= 0 && sectionIndex < sections.length) {
            sections[sectionIndex] = null;
        }
    }

    public int sectionCount() {
        return sections == null ? 0 : sections.length;
    }

    @Override
    protected void onAttach() {
        PassabilitySystem.track(this);
    }

    @Override
    protected void onDetach() {
        PassabilitySystem.untrack(this);
        sections = null;
    }

    static PassabilitySection build(LevelChunk chunk, int sectionIndex) {
        LevelChunkSection section = chunk.getSection(sectionIndex);
        if (section.hasOnlyAir()) {
            return PassabilitySection.UNIFORM_OPEN;
        }
        BlockPos origin = new BlockPos(chunk.getPos().getMinBlockX(), chunk.getSectionYFromSectionIndex(sectionIndex) << 4, chunk.getPos().getMinBlockZ());
        return build(section, origin, chunk);
    }

    /**
     * Builds the snapshot of a section whose lowest corner is the block {@code origin}. Full oct blocks look up their
     * block entity in {@code chunk}, which may be null when the section holds none.
     */
    public static PassabilitySection build(LevelChunkSection section, BlockPos origin, LevelChunk chunk) {
        if (section.hasOnlyAir()) {
            return PassabilitySection.UNIFORM_OPEN;
        }
        long[] open = new long[PassabilitySection.CELLS];
        long[] porous = null;
        long[] seep = null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    FullOctBlockEntity octs = null;
                    if (state.getBlock() instanceof FullOctBlock && chunk != null) {
                        BlockEntity blockEntity = chunk.getBlockEntity(pos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z));
                        if (blockEntity instanceof FullOctBlockEntity octBlockEntity) {
                            octs = octBlockEntity;
                        }
                    }
                    int blockClass = octs == null ? AtmosphereVoxels.classify(state) : AtmosphereVoxels.SOLID;
                    for (int octant = 0; octant < 8; octant++) {
                        int octClass = octs == null ? blockClass : AtmosphereVoxels.classify(octs.getOctState(octant));
                        if (octClass == AtmosphereVoxels.SOLID) {
                            continue;
                        }
                        int ox = x * 2 + OctUtil.x(octant);
                        int oy = y * 2 + OctUtil.y(octant);
                        int oz = z * 2 + OctUtil.z(octant);
                        int cell = PassabilitySection.cell(ox >> 2, oy >> 2, oz >> 2);
                        long bit = OctreeMasks.bit(ox & 3, oy & 3, oz & 3);
                        if (octClass == AtmosphereVoxels.SEEP) {
                            if (seep == null) {
                                seep = new long[PassabilitySection.CELLS];
                            }
                            seep[cell] |= bit;
                            continue;
                        }
                        open[cell] |= bit;
                        if (octClass == AtmosphereVoxels.POROUS) {
                            if (porous == null) {
                                porous = new long[PassabilitySection.CELLS];
                            }
                            porous[cell] |= bit;
                        }
                    }
                }
            }
        }
        return PassabilitySection.of(open, porous, seep);
    }
}
