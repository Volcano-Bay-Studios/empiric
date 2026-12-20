package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.content.HostSchema;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.schema.SchemaContext;
import xyz.volcanobay.empiric.core.data.schema.SchemaDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class SchemaGameTests {

    private SchemaGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("schema_every_data_type", SchemaGameTests::everyDataType),
                test.apply("schema_prototype_keys", SchemaGameTests::prototypeKeys),
                test.apply("schema_minecraft_specs", SchemaGameTests::minecraftSpecs),
                test.apply("schema_host_covers_prototypes", SchemaGameTests::hostCoversPrototypes));
    }

    private static Schema field(GameTestHelper helper, Schema.Obj object, String id) {
        Schema.Field field = object.field(id);
        if (field == null) {
            helper.fail(object.name() + " has no field " + id);
        }
        return field.schema();
    }

    private static Schema describe(Class<?> type) {
        return SchemaContext.document(EmpiricCore.specs().spec(type), EmpiricCore.specs().context(Encoding.KEYED)).root();
    }

    private static void everyDataType(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (DataEntryType<?> type : EmpiricCore.data().types()) {
            SchemaDocument document;
            try {
                document = type.schema();
            } catch (RuntimeException e) {
                problems.add(type.id() + " threw " + e);
                continue;
            }
            if (!(document.resolve(document.root()) instanceof Schema.Obj)) {
                problems.add(type.id() + " isn't described as an object");
            }
            if (!SchemaDocument.fromNode(document.toNode()).equals(document)) {
                problems.add(type.id() + " doesn't survive JSON");
            }
        }
        if (!problems.isEmpty()) {
            helper.fail(String.join("; ", problems));
        }
        helper.succeed();
    }

    private static void prototypeKeys(GameTestHelper helper) {
        SchemaDocument document = Prototypes.TYPE.schema();
        Schema.Obj root = (Schema.Obj) document.resolve(document.root());
        Schema.Obj modules = (Schema.Obj) field(helper, root, "modules");
        int expected = 0;
        for (ModuleType<?, ?> type : EmpiricCore.modules().types()) {
            if (!Prototypes.covers(type)) {
                helper.assertTrue(modules.field(type.id()) == null, "Module " + type.id() + " can't be in a prototype but is in the schema");
                continue;
            }
            expected++;
            if (!(field(helper, modules, type.id()) instanceof Schema.Nullable)) {
                helper.fail("Module " + type.id() + " isn't nullable in prototypes");
            }
        }
        helper.assertValueEqual(modules.fields().size(), expected, "module fields");
        helper.assertValueEqual(field(helper, root, "blocks"), new Schema.ListOf(new Schema.Ref("minecraft:block", true), true), "blocks");
        helper.assertValueEqual(field(helper, root, "parent"), new Schema.ListOf(new Schema.Ref(Prototypes.TYPE.id()), true), "parent");
        helper.assertValueEqual(field(helper, root, "priority"), Schema.INT, "priority");
        helper.assertTrue(root.field("traits") == null, "Prototypes still describe traits");
        helper.succeed();
    }

    private static void minecraftSpecs(GameTestHelper helper) {
        helper.assertValueEqual(describe(BlockPos.class), new Schema.Tuple(List.of(Schema.INT, Schema.INT, Schema.INT)), "block pos");
        helper.assertValueEqual(describe(Block.class), new Schema.Ref("minecraft:block"), "block");
        Schema.Obj stack = (Schema.Obj) describe(ItemStack.class);
        helper.assertValueEqual(field(helper, stack, "id"), new Schema.Ref("minecraft:item"), "item stack id");
        helper.succeed();
    }

    /**
     * The host is read by hand, so its schema is checked against every host in empiric's own prototypes, and its
     * defaults against what the readers fall back to.
     */
    private static void hostCoversPrototypes(GameTestHelper helper) {
        Schema.Obj host = (Schema.Obj) HostSchema.describe();
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, DataNode> entry : Prototypes.TYPE.sources().entrySet()) {
            DataNode node = entry.getValue().isObject() ? entry.getValue().get("host") : null;
            if (node == null || !node.isObject()) {
                continue;
            }
            for (Map.Entry<String, DataNode> section : node.entries().entrySet()) {
                Schema.Field field = host.field(section.getKey());
                if (field == null) {
                    missing.add(entry.getKey() + " host." + section.getKey());
                    continue;
                }
                if (!(field.schema() instanceof Schema.Nullable nullable) || !(nullable.inner() instanceof Schema.Obj sectionSchema) || !section.getValue().isObject()) {
                    continue;
                }
                for (String key : section.getValue().entries().keySet()) {
                    if (sectionSchema.field(key) == null) {
                        missing.add(entry.getKey() + " host." + section.getKey() + "." + key);
                    }
                }
            }
        }
        helper.assertTrue(missing.isEmpty(), "the host schema lacks keys that prototypes use: " + missing);

        DataSettings settings = new DataSettings(ResourceLocation.parse("empiric:host_schema_test"), JsonNodes.toJson(withSections(host)).getAsJsonObject());
        helper.assertValueEqual(settings.light(), DataSettings.DEFAULT_LIGHT, "light default");
        helper.assertValueEqual(settings.appearance(), HostSchema.block().defaults().getString(DataSettings.APPEARANCE, ""), "appearance default");
        helper.assertValueEqual(settings.stack(), (int) HostSchema.item().defaults().getNumber(DataSettings.STACK, 0), "stack default");
        helper.assertTrue(settings.fullBlock(), "a block without a shape should be full");
        helper.assertValueEqual(settings.number(DataSettings.ENTITY, DataSettings.WIDTH, 0.5), DataSettings.DEFAULT_ENTITY_SIZE, "entity width default");
        helper.succeed();
    }

    private static DataNode withSections(Schema.Obj host) {
        DataNode node = DataNode.object();
        node.put("block", HostSchema.block().defaults().copy());
        node.put("item", HostSchema.item().defaults().copy());
        node.put("entity", HostSchema.entity().defaults().copy());
        return node;
    }
}
