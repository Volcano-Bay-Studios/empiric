package xyz.volcanobay.empiric.api.prototype;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.BlockEntityAttachment;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.DataEntity;
import xyz.volcanobay.empiric.api.content.HostSchema;
import xyz.volcanobay.empiric.api.data.DataTargets;
import xyz.volcanobay.empiric.api.data.GameDataType;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.attachment.AttachmentType;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.schema.SchemaContext;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.module.AttachRule;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.registry.Register;

import java.util.*;

/**
 * Prototypes attach modules to game objects from data. Each file in {@code data/<namespace>/prototypes/} lists the
 * blocks, entities or block entities it covers (with ids, {@code #tags} and {@code priority} like any
 * {@link GameDataType}) and the modules they get under {@code "modules"}, by module type id, with the field values each
 * new module starts with:
 * <pre>{@code
 * {
 *   "parent": "mymod:machine",
 *   "blocks": ["minecraft:furnace"],
 *   "modules": {
 *     "mymod:heat": {"capacity": 400},
 *     "mymod:fuel": {}
 *   }
 * }
 * }</pre>
 * A prototype can inherit from {@code parent} prototypes and be {@code abstract}. A {@code null} module removes one a
 * parent added.
 *
 * <p>The modules are attached on the server when the object gets its modules. That is when a block is placed, and when an
 * entity or block entity loads or spawns. Blocks already in the world when a prototype is added get nothing until they
 * change. A module the object already has keeps its saved values; shared config belongs in a type module, which always
 * follows the current prototype. Every module type a prototype names is subscribed while the prototype is loaded.
 */
public final class Prototypes {

    public static final String SUBSCRIBER = "empiric:prototypes";

    @Register
    public static final GameDataType<Prototype> TYPE = GameDataType.builder(Empiric.id("prototypes"), Prototype.class, Prototype::new)
            .blocks()
            .entities()
            .blockEntities()
            .inheritable()
            .build();

    private static final Set<ModuleType<?, ?>> SUBSCRIBED = new HashSet<>();
    private static volatile Map<String, List<String>> problems = Map.of();

    private Prototypes() {
    }

    public static void bootstrap() {
        TYPE.describeKey("modules", "The modules each covered object gets, by module type, with the values they start with. Null removes one a parent added", Prototypes::describeModules);
        TYPE.describeKey("host", "Makes the prototype a real block, item, entity or part", context -> HostSchema.describe());
        TYPE.onReload(Prototypes::reloaded);
        GraphBehaviors.BEHAVIORS.onReload(Prototypes::reloaded);
        TYPE.standalone(prototype -> !prototype.host.keys().isEmpty());
        EmpiricCore.modules().addRule(new Rule());
    }

    private static Schema describeModules(SchemaContext context) {
        List<Schema.Field> fields = new ArrayList<>();
        for (ModuleType<?, ?> type : EmpiricCore.modules().types()) {
            if (!covers(type)) {
                continue;
            }
            Schema schema;
            try {
                schema = context.describe(type.spec());
            } catch (RuntimeException e) {
                schema = Schema.RAW;
            }
            if (schema instanceof Schema.Obj object && object.defaults() == null) {
                DataNode defaults = moduleDefaults(type);
                if (defaults != null) {
                    schema = new Schema.Obj(object.name(), object.doc(), object.fields(), object.extra(), defaults);
                }
            }
            String doc = TypeAttachment.isTypeModule(type) ? "Shared by everything made from the prototype" : "Attaches to each " + type.attachmentType().id().replace('_', ' ');
            if (schema instanceof Schema.Obj object && !object.doc().isEmpty()) {
                doc = object.doc() + "\n" + doc;
            }
            fields.add(new Schema.Field(type.id(), List.of(), new Schema.Nullable(schema), doc));
        }
        return new Schema.Obj("Modules", fields);
    }

    /**
     * Whether prototypes can give modules of this type: a type module, or an enabled type that attaches to blocks,
     * entities, block entities or things.
     */
    public static boolean covers(ModuleType<?, ?> type) {
        return TypeAttachment.isTypeModule(type) || type.isEnabled() && fits(type.attachmentType());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static DataNode moduleDefaults(ModuleType<?, ?> type) {
        try {
            Module<?> module = type.newDetached();
            return ((ModuleType) type).toNode(module, EmpiricCore.specs().context(Encoding.KEYED));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The prototype entry that covers the attachment's object, or null. Only blocks, entities and block entities have
     * prototypes.
     */
    public static DataEntry<Prototype> find(Attachment attachment) {
        if (attachment instanceof BlockAttachment block) {
            return findForBlock(block.state().getBlock());
        }
        if (attachment instanceof EntityAttachment entity) {
            if (entity.entity() instanceof DataEntity) {
                return content(BuiltInRegistries.ENTITY_TYPE.getKey(entity.entity().getType()).toString());
            }
            return TYPE.findEntry(DataTargets.ENTITY_TYPES, entity.entity().getType());
        }
        if (attachment instanceof BlockEntityAttachment blockEntity) {
            BlockEntity value = blockEntity.blockEntity();
            return value == null ? null : TYPE.findEntry(DataTargets.BLOCK_ENTITY_TYPES, value.getType());
        }
        if (attachment instanceof Thing thing) {
            return content(thing.type().id().toString());
        }
        return null;
    }

    /**
     * The prototype entry that covers the block, or null. A data block has the prototype it was made from.
     */
    public static DataEntry<Prototype> findForBlock(Block block) {
        if (block instanceof DataBlock data) {
            return content(data.settings().id().toString());
        }
        return TYPE.findEntry(DataTargets.BLOCKS, block);
    }

    private static DataEntry<Prototype> content(String id) {
        return id == null ? null : TYPE.entry(id);
    }

    /**
     * Attaches the prototype's modules that fit the attachment and that it doesn't have yet, and sets their fields. A
     * module of another attachment kind is skipped, so one prototype can serve a block and its block entity. Modules the
     * attachment already has keep their values.
     *
     * @return how many modules were attached
     */
    public static int apply(Attachment attachment, Prototype prototype) {
        int attached = 0;
        for (Map.Entry<String, DataObject> entry : prototype.modules.entrySet()) {
            ModuleType<?, ?> type = fitting(attachment, entry.getKey());
            if (type == null || !type.isEnabled()) {
                continue;
            }
            Module<?> existing = attachment.modules().get(type);
            if (existing != null) {
                continue;
            }
            Module<?> module = attach(attachment, type);
            readInto(module, entry.getValue().node(), new ArrayList<>());
            attached++;
        }
        return attached;
    }

    private static @Nullable ModuleType<?, ?> fitting(Attachment attachment, String moduleId) {
        ModuleType<?, ?> type = EmpiricCore.modules().type(moduleId);
        return type == null || type.attachmentType() != attachment.attachmentType() ? null : type;
    }

    /**
     * Applies the prototype with this entry id. See {@link #apply(Attachment, Prototype)}.
     *
     * @return how many modules were attached, or -1 if there is no such prototype
     */
    public static int apply(Attachment attachment, String prototypeId) {
        Prototype prototype = TYPE.get(prototypeId);
        return prototype == null ? -1 : apply(attachment, prototype);
    }

    /**
     * Reads prototype values into a module's data, the way a prototype sets a new module. Fields the node doesn't name
     * keep their values. A field that can't be read keeps its value and adds a line to {@code problems}.
     */
    public static void readInto(Module<?> module, DataNode values, List<String> problems) {
        readInto(module.type(), module, values, problems);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void readInto(ModuleType type, Module<?> module, DataNode values, List<String> problems) {
        if (values == null || !values.isObject() || values.entries().isEmpty()) {
            return;
        }
        DataContext context = EmpiricCore.specs().context(Encoding.KEYED).with(DataContext.PROBLEMS, problems);
        type.spec(module).update(TreeDataBuffer.reader(values), type.data(module), context);
    }

    /**
     * What is wrong with each prototype since the last reload. These are unknown module types, modules that fit none of its
     * targets, and fields that can't be read. Files that couldn't load at all are logged instead.
     */
    public static Map<String, List<String>> problems() {
        return problems;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Module<?> attach(Attachment attachment, ModuleType type) {
        return type.attach(attachment);
    }

    private static void reloaded() {
        Things.invalidateViews();
        ModuleSystem modules = EmpiricCore.modules();
        Set<ModuleType<?, ?>> wanted = new HashSet<>();
        Map<String, List<String>> found = new TreeMap<>();
        for (DataEntry<Prototype> entry : TYPE.entries()) {
            List<String> lines = new ArrayList<>(TYPE.problems().getOrDefault(entry.id(), List.of()));
            check(entry.value(), lines, wanted);
            if (!lines.isEmpty()) {
                found.put(entry.id(), List.copyOf(lines));
            }
        }
        problems = Collections.unmodifiableMap(found);
        found.forEach((id, lines) -> lines.forEach(line -> Empiric.LOGGER.warn("Problem in prototype {}, {}", id, line)));
        synchronized (SUBSCRIBED) {
            for (ModuleType<?, ?> type : SUBSCRIBED) {
                if (!wanted.contains(type)) {
                    modules.unsubscribe(SUBSCRIBER, type);
                }
            }
            for (ModuleType<?, ?> type : wanted) {
                if (!SUBSCRIBED.contains(type)) {
                    modules.subscribe(SUBSCRIBER, type);
                }
            }
            SUBSCRIBED.clear();
            SUBSCRIBED.addAll(wanted);
        }
    }

    private static void check(Prototype prototype, List<String> lines, Set<ModuleType<?, ?>> wanted) {
        for (Map.Entry<String, DataObject> module : prototype.modules.entrySet()) {
            ModuleType<?, ?> type = EmpiricCore.modules().type(module.getKey());
            if (type == null) {
                lines.add("modules." + module.getKey() + ": no such module type");
                continue;
            }
            if (TypeAttachment.isTypeModule(type)) {
                check(type, module.getValue().node(), module.getKey(), lines);
                continue;
            }
            if (!fits(type.attachmentType())) {
                lines.add("modules." + module.getKey() + ": attaches to " + type.attachmentType().id() + ", which prototypes don't cover");
                continue;
            }
            wanted.add(type);
            check(type, module.getValue().node(), module.getKey(), lines);
        }
        DataNode modules = DataNode.object();
        for (Map.Entry<String, DataObject> module : prototype.modules.entrySet()) {
            if (module.getValue() != null && module.getValue().node() != null) {
                modules.put(module.getKey(), module.getValue().node());
            }
        }
        for (String problem : ModuleChecks.run(modules)) {
            lines.add("modules." + problem);
        }
    }

    /**
     * What would be wrong with a prototype file, without loading it. {@code resolved} is the file with its parents
     * merged in.
     */
    public static List<String> check(String id, DataNode resolved) {
        List<String> lines = new ArrayList<>();
        DataEntry<Prototype> entry;
        try {
            entry = TYPE.parse(id, resolved, new ArrayList<>());
        } catch (RuntimeException e) {
            return lines;
        }
        check(entry.value(), lines, new HashSet<>());
        return lines;
    }

    private static void check(ModuleType<?, ?> type, DataNode values, String moduleId, List<String> lines) {
        List<String> problems = new ArrayList<>();
        try {
            Module<?> detached = type.newDetached();
            DataContext context = EmpiricCore.specs().context(Encoding.KEYED).with(DataContext.PROBLEMS, problems);
            readDetached(type, detached, values, context);
        } catch (RuntimeException e) {
            problems.add(e.getMessage());
        }
        for (String problem : problems) {
            lines.add("modules." + moduleId + "." + problem);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void readDetached(ModuleType type, Module<?> module, DataNode values, DataContext context) {
        if (values == null || !values.isObject() || values.entries().isEmpty()) {
            return;
        }
        type.spec().update(TreeDataBuffer.reader(values), module, context);
    }

    private static boolean fits(AttachmentType<?, ?> type) {
        return type == EmpiricAttachments.BLOCK || type == EmpiricAttachments.ENTITY || type == EmpiricAttachments.BLOCK_ENTITY || type == EmpiricAttachments.THING;
    }

    private static final class Rule implements AttachRule {

        @Override
        public boolean appliesTo(AttachmentType<?, ?> type) {
            return fits(type) && !TYPE.entries().isEmpty();
        }

        @Override
        public void apply(Attachment attachment) {
            if (attachment.side() != Side.SERVER) {
                return;
            }
            if (attachment instanceof BlockAttachment block && !DataBlock.corePos(block.state(), block.pos()).equals(block.pos())) {
                return;
            }
            DataEntry<Prototype> entry = find(attachment);
            if (entry != null) {
                Prototypes.apply(attachment, entry.value());
            }
        }

        @Override
        public String toString() {
            return SUBSCRIBER;
        }
    }
}
