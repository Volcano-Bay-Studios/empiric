package xyz.volcanobay.empiric.api.attachment;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.prototype.Prototype;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.attachment.AttachmentType;
import xyz.volcanobay.empiric.core.data.DataBuffer;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleHolder;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.module.Side;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The attachment of a type, such as a block, holding its type modules. A type module is config that every instance of
 * the type shares, given in the prototype's {@code "modules"} like any other module. Its module type attaches to this
 * attachment, which is what makes it a type module. The attachment is built from data, never saved or synced, and is
 * replaced as a whole when prototypes reload, so its modules are {@linkplain Module#isFixed() fixed}. Both sides share it.
 */
public final class TypeAttachment implements Attachment {

    public static final TypeAttachment EMPTY = new TypeAttachment();

    private static final Map<Block, TypeAttachment> BLOCKS = new ConcurrentHashMap<>();

    private final ModuleHolder modules = new ModuleHolder(this);
    private final List<Module<?>> ordered = new ArrayList<>();
    private final Map<Class<?>, List<?>> hooks = new ConcurrentHashMap<>();

    private TypeAttachment() {
    }

    /**
     * The type attachment of a block, a block state's block, a part type, or another type holder.
     *
     * @throws IllegalArgumentException if the object isn't a type that has one
     */
    public static TypeAttachment of(Object holder) {
        if (holder instanceof BlockState state) {
            return of(state.getBlock());
        }
        if (holder instanceof Block block) {
            return of(block);
        }
        if (holder instanceof PartType part) {
            return part.types();
        }
        throw new IllegalArgumentException("No type attachment for " + holder);
    }

    /**
     * A data block's comes from its prototype. Any other block has that of a prototype that lists it under
     * {@code "blocks"}, which can only have type modules that add no state properties, since its states are vanilla's.
     */
    public static TypeAttachment of(Block block) {
        return BLOCKS.computeIfAbsent(block, TypeAttachment::find);
    }

    /**
     * Drops what was worked out from prototypes, so it is built again from the reloaded ones.
     */
    public static void clear() {
        BLOCKS.clear();
    }

    /**
     * Builds an attachment from a {@code "modules"} object. Entries that aren't type modules, and null entries, are
     * skipped. Fields that can't be read are added to {@code problems} as {@code "<module id>.<problem>"}.
     */
    public static TypeAttachment read(@Nullable DataNode modules, List<String> problems) {
        return builder().read(modules).build(problems);
    }

    /**
     * Builds an attachment from a prototype's modules, see {@link #read(DataNode, List)}.
     */
    public static TypeAttachment read(Map<String, DataObject> modules, List<String> problems) {
        Builder builder = builder();
        for (Map.Entry<String, DataObject> entry : modules.entrySet()) {
            builder.read(entry.getKey(), entry.getValue() == null ? null : entry.getValue().node());
        }
        return builder.build(problems);
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Whether the module type is a type module, which is one that attaches to a {@link TypeAttachment}.
     */
    public static boolean isTypeModule(@Nullable ModuleType<?, ?> type) {
        return type != null && type.attachmentType() == EmpiricAttachments.TYPE;
    }

    public static boolean isTypeModule(String id) {
        return isTypeModule(EmpiricCore.modules().type(id));
    }

    private static TypeAttachment find(Block block) {
        DataEntry<Prototype> entry = Prototypes.findForBlock(block);
        if (entry == null) {
            return block instanceof DataBlock data ? data.builtTypes() : EMPTY;
        }
        return read(entry.value().modules, new ArrayList<>());
    }

    /**
     * Its modules that implement the hook interface, in the order the prototype gives them.
     */
    @SuppressWarnings("unchecked")
    public <H> List<H> hooks(Class<H> hook) {
        return (List<H>) hooks.computeIfAbsent(hook, type -> {
            List<Object> found = new ArrayList<>();
            for (Module<?> module : ordered) {
                if (type.isInstance(module)) {
                    found.add(module);
                }
            }
            return List.copyOf(found);
        });
    }

    public boolean isEmpty() {
        return ordered.isEmpty();
    }

    @Override
    public AttachmentType<?, ?> attachmentType() {
        return EmpiricAttachments.TYPE;
    }

    @Override
    public ModuleHolder modules() {
        return modules;
    }

    @Override
    public Side side() {
        return Side.NONE;
    }

    /**
     * Gathers type modules, made in code or read from data, and builds the attachment that holds them. A module given
     * again replaces the earlier one and keeps its place.
     */
    public static final class Builder {

        private final Map<ModuleType<?, ?>, Step> steps = new LinkedHashMap<>();

        private Builder() {
        }

        /**
         * Adds a module made in code. One that is already on another attachment, or is used again, is copied through
         * its data, so only its {@code @Data} fields carry over.
         */
        public <M extends Module<TypeAttachment>> Builder with(ModuleType<M, TypeAttachment> type, M module) {
            steps.put(type, (attachment, problems) -> {
                if (module.type() == null) {
                    return EmpiricCore.modules().fixedInstance(attachment, type, module);
                }
                DataNode values = type.toNode(module, EmpiricCore.specs().context(Encoding.KEYED));
                return EmpiricCore.modules().fixed(attachment, type, values, problems);
            });
            return this;
        }

        /**
         * Adds a module with its defaults.
         */
        public <M extends Module<TypeAttachment>> Builder with(ModuleType<M, TypeAttachment> type) {
            steps.put(type, (attachment, problems) -> EmpiricCore.modules().fixed(attachment, type, module -> {
            }));
            return this;
        }

        /**
         * Adds the type modules of a {@code "modules"} object. Entries that aren't type modules, and null entries, are
         * skipped.
         */
        public Builder read(@Nullable DataNode modules) {
            if (modules != null && modules.isObject()) {
                for (Map.Entry<String, DataNode> entry : modules.entries().entrySet()) {
                    read(entry.getKey(), entry.getValue());
                }
            }
            return this;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private void read(String id, @Nullable DataNode values) {
            ModuleType type = EmpiricCore.modules().type(id);
            if (!isTypeModule(type) || values == null || values.isNull()) {
                return;
            }
            steps.put(type, (attachment, problems) -> {
                List<String> found = new ArrayList<>();
                Module<?> module = EmpiricCore.modules().fixed(attachment, type, values, found);
                for (String problem : found) {
                    problems.add(id + "." + problem);
                }
                return module;
            });
        }

        /**
         * Builds the attachment. Fields that can't be read are added to {@code problems} as
         * {@code "<module id>.<problem>"}.
         */
        public TypeAttachment build(List<String> problems) {
            if (steps.isEmpty()) {
                return EMPTY;
            }
            TypeAttachment attachment = new TypeAttachment();
            for (Step step : steps.values()) {
                attachment.ordered.add(step.attach(attachment, problems));
            }
            return attachment;
        }

        private interface Step {
            Module<?> attach(TypeAttachment attachment, List<String> problems);
        }
    }

    public static final class Type extends AttachmentType<TypeAttachment, Object> {

        Type() {
            super("empiric:type");
        }

        @Override
        public TypeAttachment get(Object holder) {
            return of(holder);
        }

        @Override
        public void writeKey(DataBuffer buffer, TypeAttachment attachment, DataContext context) {
            throw new UnsupportedOperationException("Type modules are built from data on each side and never sync");
        }

        @Override
        public TypeAttachment readKey(DataBuffer buffer, Side side, DataContext context) {
            throw new UnsupportedOperationException("Type modules are built from data on each side and never sync");
        }
    }
}
