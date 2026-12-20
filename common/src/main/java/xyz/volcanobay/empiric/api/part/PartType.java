package xyz.volcanobay.empiric.api.part;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.content.ModelPiece;
import xyz.volcanobay.empiric.core.circuit.CompiledCircuit;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.model.EmpiricModel;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.registry.EmpiricBlocks;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Something placed off the block grid, on any pixel, several to a block. Its size is in pixels before rotation, and its
 * behaviour comes from its type modules. Code asks a module type for its module, such as
 * {@code PartModules.SLOTS.get(type)}, rather than which type a part is. Build one with
 * {@link #builder} and register it with {@link PartTypes#register} during mod init.
 */
public final class PartType {

    public static final int MAX_SIZE = 16;

    private final ResourceLocation id;
    private final int width;
    private final int height;
    private final int depth;
    private final @Nullable EmpiricModel model;
    private final List<ModelPiece> pieces;
    private final Supplier<? extends PartOctBlock> cell;
    private final @Nullable Supplier<? extends Item> item;
    private final Supplier<BlockState> particles;
    private final boolean fills;
    private final TypeAttachment.Builder typeModules;
    private final List<String> problems;
    private volatile @Nullable TypeAttachment types;

    private PartType(Builder builder) {
        this.id = builder.id;
        this.width = builder.width;
        this.height = builder.height;
        this.depth = builder.depth;
        this.model = builder.model;
        this.pieces = List.copyOf(builder.pieces);
        this.cell = builder.cell;
        this.item = builder.item;
        this.particles = builder.particles;
        this.fills = builder.fills;
        this.typeModules = builder.types;
        this.problems = builder.problems;
    }

    /**
     * @param width  Pixels along x before rotation, 1 to 16
     * @param height Pixels, 1 to 16
     * @param depth  Pixels along z before rotation, 1 to 16
     */
    public static Builder builder(ResourceLocation id, int width, int height, int depth) {
        return new Builder(id, width, height, depth);
    }

    public ResourceLocation id() {
        return id;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int depth() {
        return depth;
    }

    public @Nullable EmpiricModel model() {
        return model;
    }

    /**
     * @return The models stitched on top of {@link #model}, in the part's pixels. They come from {@code host.models} of a data part
     */
    public List<ModelPiece> pieces() {
        return pieces;
    }

    /**
     * @return The block the octants it fills become
     */
    public PartOctBlock cell() {
        return cell.get();
    }

    public Item item() {
        return item == null ? Items.AIR : item.get();
    }

    public ItemStack newStack() {
        return new ItemStack(item());
    }

    /**
     * @return What its break particles look like
     */
    public BlockState particles() {
        return particles.get();
    }

    /**
     * @return Whether a stack of its item grows taller with its count, see {@link PartStacking}. It is false unless set
     */
    public boolean fills() {
        return fills;
    }

    /**
     * @return Its type modules, which {@code PartModules.SLOTS.get(type)} and the like read. They are built on first
     * use, since a part type made during mod init may come before the module types are registered
     */
    public TypeAttachment types() {
        TypeAttachment built = types;
        if (built == null) {
            synchronized (this) {
                built = types;
                if (built == null) {
                    built = typeModules.build(problems);
                    types = built;
                }
            }
        }
        return built;
    }

    /**
     * @return Whether its things get a {@code ThingEvents.Ticked} every server tick, because it has the
     * {@link PartModules#TICKS} type module or a behavior graph that needs ticks
     */
    public boolean ticks() {
        if (PartModules.TICKS.get(this) != null) {
            return true;
        }
        CompiledCircuit graph = GraphBehaviors.compiled(this);
        return graph != null && GraphBehaviors.ticks(graph);
    }

    /**
     * @return Its type modules that implement the hook, in the order they were added
     */
    public <H> List<H> hooks(Class<H> hook) {
        return types().hooks(hook);
    }

    @Override
    public String toString() {
        return "PartType[" + id + "]";
    }

    public static final class Builder {
        private final ResourceLocation id;
        private final int width;
        private final int height;
        private final int depth;
        private @Nullable EmpiricModel model;
        private List<ModelPiece> pieces = List.of();
        private Supplier<? extends PartOctBlock> cell = EmpiricBlocks.PART;
        private @Nullable Supplier<? extends Item> item;
        private Supplier<BlockState> particles = Blocks.STONE::defaultBlockState;
        private boolean fills;
        private final TypeAttachment.Builder types = TypeAttachment.builder();
        private List<String> problems = new ArrayList<>();

        private Builder(ResourceLocation id, int width, int height, int depth) {
            if (width < 1 || width > MAX_SIZE || height < 1 || height > MAX_SIZE || depth < 1 || depth > MAX_SIZE) {
                throw new IllegalArgumentException("Part " + id + " must be 1 to 16 pixels each way, not " + width + "x" + height + "x" + depth);
            }
            this.id = id;
            this.width = width;
            this.height = height;
            this.depth = depth;
        }

        public Builder model(EmpiricModel model) {
            this.model = model;
            return this;
        }

        public Builder pieces(List<ModelPiece> pieces) {
            this.pieces = pieces;
            return this;
        }

        public Builder cell(Supplier<? extends PartOctBlock> cell) {
            this.cell = cell;
            return this;
        }

        public Builder item(Supplier<? extends Item> item) {
            this.item = item;
            return this;
        }

        public Builder particles(Supplier<BlockState> particles) {
            this.particles = particles;
            return this;
        }

        public Builder fills(boolean fills) {
            this.fills = fills;
            return this;
        }

        /**
         * Adds a type module made in code. It must be new, and is used by this part type only.
         */
        public <M extends Module<TypeAttachment>> Builder with(ModuleType<M, TypeAttachment> type, M module) {
            types.with(type, module);
            return this;
        }

        /**
         * Adds a type module with its defaults, such as a flag like {@link PartModules#SOLID}.
         */
        public Builder with(ModuleType<? extends Module<TypeAttachment>, TypeAttachment> type) {
            return withDefaults(type);
        }

        private <M extends Module<TypeAttachment>> Builder withDefaults(ModuleType<M, TypeAttachment> type) {
            types.with(type);
            return this;
        }

        /**
         * Adds the type modules of a {@code "modules"} object. Fields that can't be read are added to {@code problems}
         * when the type's modules are built, see {@link PartType#types()}.
         */
        public Builder types(@Nullable DataNode modules, List<String> problems) {
            types.read(modules);
            this.problems = problems;
            return this;
        }

        public PartType build() {
            return new PartType(this);
        }
    }
}
