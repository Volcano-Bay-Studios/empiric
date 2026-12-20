package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.graph.BehaviorGraphIO;
import xyz.volcanobay.empiric.api.prototype.ModuleChecks;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.circuit.Circuit;
import xyz.volcanobay.empiric.data.DataEntryLoader;
import xyz.volcanobay.empiric.studio.GraphSuggestions;
import xyz.volcanobay.empiric.studio.StudioIndex;
import xyz.volcanobay.empiric.studio.StudioPack;
import xyz.volcanobay.empiric.studio.StudioSystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.stream.Stream;

final class StudioGameTests {

    private static final String CHEMICAL = "empiric:studio_test_chemical";
    private static final String CHEMICAL_PATH = "data/empiric/chemistry/chemicals/studio_test_chemical.json";

    private StudioGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("studio_lists_packs", StudioGameTests::listsPacks),
                test.apply("studio_saves_data_live", StudioGameTests::savesDataLive),
                test.apply("studio_checks_files", StudioGameTests::checksFiles),
                test.apply("studio_saves_prototype", StudioGameTests::savesPrototype),
                test.apply("studio_overrides_and_uploads", StudioGameTests::overridesAndUploads),
                test.apply("studio_behavior_suggestions", StudioGameTests::behaviorSuggestions),
                test.apply("studio_extension_hooks", StudioGameTests::extensionHooks));
    }

    static DataNode request(MinecraftServer server, String action, String... pairs) {
        DataNode node = DataNode.object();
        node.put("action", DataNode.of(action));
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            node.put(pairs[i], DataNode.of(pairs[i + 1]));
        }
        return StudioSystem.request(server, new StudioSystem.Session(), node);
    }

    private static List<String> strings(DataNode node) {
        return node == null || !node.isArray() ? List.of() : node.elements().stream().map(DataNode::asString).toList();
    }

    private static void listsPacks(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        DataNode packs = request(server, "packs").get("packs");
        boolean vanilla = false;
        boolean empiric = false;
        for (DataNode pack : packs.elements()) {
            String id = pack.getString("id", "");
            vanilla |= id.equals("vanilla");
            empiric |= id.equals("mod/empiric");
        }
        helper.assertTrue(vanilla && empiric, "Studio should list vanilla and empiric, got " + packs);

        StudioIndex.StudioFile file = StudioIndex.classify("data/empiric/chemistry/chemicals/water.json");
        helper.assertTrue(file != null && file.category().equals("chemistry/chemicals") && file.id().equals("empiric:water"), "classify should find the chemical, got " + file);
        helper.assertValueEqual(StudioIndex.path("chemistry/chemicals", "empiric:water"), "data/empiric/chemistry/chemicals/water.json", "path");
        StudioIndex.StudioFile biome = StudioIndex.classify("data/minecraft/worldgen/biome/plains.json");
        helper.assertTrue(biome != null && biome.category().equals("worldgen/biome"), "a biome should be in worldgen/biome, got " + biome);
        StudioIndex.StudioFile tag = StudioIndex.classify("data/minecraft/tags/block/mineable/pickaxe.json");
        helper.assertTrue(tag != null && tag.category().equals("tags/block") && tag.id().equals("minecraft:mineable/pickaxe"), "a block tag should be in tags/block, got " + tag);

        DataNode recipes = request(server, "files", "pack", "vanilla", "category", "recipe").get("files");
        helper.assertTrue(recipes.elements().size() > 100, "vanilla should have recipes, got " + recipes.elements().size());
        DataNode read = request(server, "read", "pack", "vanilla", "path", "data/minecraft/recipe/stick.json");
        helper.assertTrue(read.get("content") != null && read.get("content").isObject(), "reading a vanilla recipe should work, got " + read);
        helper.assertTrue(!read.getBoolean("writable", true), "vanilla should be read-only");
        helper.assertTrue(strings(read.get("problems")).isEmpty(), "the stick recipe should check out, got " + read.get("problems"));

        DataNode schema = request(server, "schema", "type", Prototypes.TYPE.id());
        helper.assertTrue(schema.get("schema") != null, "the prototype schema should come back, got " + schema);
        DataNode ids = request(server, "ids", "registry", "minecraft:block");
        helper.assertTrue(strings(ids.get("ids")).contains("minecraft:stone") && strings(ids.get("tags")).contains("#minecraft:mineable/pickaxe"), "block ids and tags should come back");
        DataNode found = request(server, "search", "query", "stick");
        helper.assertTrue(!found.get("files").elements().isEmpty(), "search should find the stick recipe");
        helper.succeed();
    }

    private static void savesDataLive(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Path root;
        try {
            root = Files.createTempDirectory("empiric-studio");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        StudioPack pack = new StudioPack("test/studio", "Studio test", "source", root.resolve("data"), root.resolve("assets"), root, null);
        StudioIndex.addPack(pack);
        try {
            DataNode content = DataNode.object();
            content.put("name", DataNode.of("Studio test"));
            content.put("boilTemp", DataNode.of(123.5));
            DataNode save = DataNode.object();
            save.put("action", DataNode.of("save"));
            save.put("pack", DataNode.of(pack.id()));
            save.put("path", DataNode.of(CHEMICAL_PATH));
            save.put("content", content);
            DataNode reply = StudioSystem.request(server, new StudioSystem.Session(), save);
            helper.assertTrue(reply.get("error") == null, "saving should work, got " + reply);
            helper.assertTrue(Files.isRegularFile(root.resolve(CHEMICAL_PATH)), "the save should write the file");
            Chemical chemical = ChemicalRegistry.getChemical(CHEMICAL);
            helper.assertTrue(chemical != null && chemical.getBoilTemp() == 123.5, "the saved chemical should load at once");

            DataNode read = request(server, "read", "pack", pack.id(), "path", CHEMICAL_PATH);
            helper.assertValueEqual(read.getString("type", ""), ChemicalRegistry.CHEMICALS.id(), "type");
            helper.assertTrue(read.getBoolean("writable", false), "the test pack should be writable");

            DataNode broken = content.copy();
            broken.put("boilTemp", DataNode.of("hot"));
            DataNode check = DataNode.object();
            check.put("action", DataNode.of("check"));
            check.put("category", DataNode.of("chemistry/chemicals"));
            check.put("id", DataNode.of(CHEMICAL));
            check.put("content", broken);
            List<String> problems = strings(StudioSystem.request(server, new StudioSystem.Session(), check).get("problems"));
            helper.assertTrue(problems.stream().anyMatch(line -> line.startsWith("boilTemp: ")), "a bad number should be a problem on boilTemp, got " + problems);

            DataNode deleted = request(server, "delete", "pack", pack.id(), "path", CHEMICAL_PATH);
            helper.assertTrue(deleted.get("error") == null, "delete should work, got " + deleted);
            helper.assertTrue(ChemicalRegistry.getChemical(CHEMICAL) == null, "the deleted chemical should unload");
        } finally {
            StudioIndex.removePack(pack);
            DataEntryLoader.clearOverlay(ChemicalRegistry.CHEMICALS, CHEMICAL);
            DataEntryLoader.reloadType(server, ChemicalRegistry.CHEMICALS);
            try (Stream<Path> files = Files.walk(root)) {
                files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            } catch (IOException ignored) {
            }
        }
        helper.succeed();
    }

    private static void savesPrototype(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        String id = "empiric:test_studio_prototype";
        String path = "data/empiric/prototypes/test_studio_prototype.json";
        Path root;
        try {
            root = Files.createTempDirectory("empiric-studio-prototype");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        StudioPack pack = new StudioPack("test/studio_prototype", "Studio prototype test", "source", root.resolve("data"), root.resolve("assets"), root, null);
        StudioIndex.addPack(pack);
        try {
            DataNode schema = request(server, "schema", "type", Prototypes.TYPE.id()).get("schema");
            helper.assertTrue(schema != null && schema.toString().contains("empiric:test_marker"), "the prototype schema should offer the marker module");

            DataNode content = DataNode.object();
            DataNode blocks = DataNode.array();
            blocks.add(DataNode.of("minecraft:crying_obsidian"));
            content.put("blocks", blocks);
            DataNode values = DataNode.object();
            values.put("label", DataNode.of("studio"));
            DataNode modules = DataNode.object();
            modules.put("empiric:test_marker", values);
            content.put("modules", modules);
            DataNode save = DataNode.object();
            save.put("action", DataNode.of("save"));
            save.put("pack", DataNode.of(pack.id()));
            save.put("path", DataNode.of(path));
            save.put("content", content);
            DataNode reply = StudioSystem.request(server, new StudioSystem.Session(), save);
            helper.assertTrue(reply.get("error") == null && strings(reply.get("problems")).isEmpty(), "saving should work, got " + reply);
            helper.assertTrue(Prototypes.TYPE.get(id) != null, "the saved prototype should load at once");

            level.setBlockAndUpdate(pos, Blocks.CRYING_OBSIDIAN.defaultBlockState());
            EmpiricTestModules.Marker placed = EmpiricTestModules.MARKER.get(level, pos);
            helper.assertTrue(placed != null && "studio".equals(placed.label), "placing the block should use the saved prototype");

            DataNode broken = content.copy();
            broken.get("modules").put("empiric:no_such_module", DataNode.object());
            save.put("content", broken);
            reply = StudioSystem.request(server, new StudioSystem.Session(), save);
            helper.assertTrue(strings(reply.get("problems")).contains("modules.empiric:no_such_module: no such module type"), "an unknown module should come back as a problem, got " + reply);
            request(server, "delete", "pack", pack.id(), "path", path);
            helper.assertTrue(Prototypes.TYPE.get(id) == null, "the deleted prototype should unload");
        } finally {
            StudioIndex.removePack(pack);
            DataEntryLoader.clearOverlay(Prototypes.TYPE, id);
            DataEntryLoader.reloadType(server, Prototypes.TYPE);
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            try (Stream<Path> files = Files.walk(root)) {
                files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
            } catch (IOException ignored) {
            }
        }
        helper.succeed();
    }

    private static void overridesAndUploads(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Path root;
        try {
            root = Files.createTempDirectory("empiric-studio-world");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        StudioPack pack = new StudioPack("test/studio_world", "Studio world test", "world", root.resolve("data"), root.resolve("assets"), root, null);
        StudioIndex.addPack(pack);
        try {
            StudioSystem.Session session = new StudioSystem.Session();
            String water = "data/empiric/chemistry/chemicals/water.json";
            DataNode action = DataNode.object();
            action.put("action", DataNode.of("override"));
            action.put("pack", DataNode.of("mod/empiric"));
            action.put("path", DataNode.of(water));
            DataNode reply = StudioSystem.request(server, session, action);
            helper.assertTrue(reply.get("error") != null, "override should need a world pack to save to, got " + reply);

            DataNode editing = DataNode.object();
            editing.put("action", DataNode.of("editing"));
            editing.put("pack", DataNode.of(pack.id()));
            StudioSystem.request(server, session, editing);
            reply = StudioSystem.request(server, session, action);
            helper.assertTrue(reply.get("error") == null && reply.getString("pack", "").equals(pack.id()), "override should copy into the world pack, got " + reply);
            helper.assertTrue(Files.isRegularFile(root.resolve(water)), "the copy should be written");
            helper.assertTrue(StudioIndex.read(pack, water) != null, "the copy should be readable through Studio");

            DataNode bad = DataNode.object();
            bad.put("action", DataNode.of("newPack"));
            bad.put("id", DataNode.of("Not A Pack!"));
            helper.assertTrue(StudioSystem.request(server, session, bad).get("error") != null, "a bad pack id should be refused");

            byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
            String texture = "assets/studio_test/textures/block/upload.png";
            helper.assertTrue(StudioSystem.writeUpload(server, pack.id(), texture, png, DataNode.object()) == null, "a PNG upload should be written");
            helper.assertTrue(Files.isRegularFile(root.resolve(texture)), "the uploaded texture should exist");
            helper.assertTrue(StudioSystem.writeUpload(server, pack.id(), "assets/studio_test/textures/block/fake.png", new byte[]{1, 2, 3}, DataNode.object()) != null, "a file that isn't a PNG should be refused");
            helper.assertTrue(StudioSystem.writeUpload(server, pack.id(), "assets/studio_test/../../escape.png", png, DataNode.object()) != null, "a path leaving the pack should be refused");
            helper.assertTrue(StudioSystem.writeUpload(server, pack.id(), "data/studio_test/thing.png", png, DataNode.object()) != null, "uploads should only go to assets");
            helper.assertTrue(StudioSystem.writeUpload(server, "vanilla", texture, png, DataNode.object()) != null, "uploads to a read-only pack should be refused");
        } finally {
            StudioIndex.removePack(pack);
            try (Stream<Path> files = Files.walk(root)) {
                files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
            } catch (IOException ignored) {
            }
        }
        helper.succeed();
    }

    private static void checksFiles(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        DataNode recipe = DataNode.object();
        recipe.put("type", DataNode.of("minecraft:no_such_recipe_type"));
        List<String> problems = StudioSystem.check(server, "recipe", "minecraft:broken", recipe);
        helper.assertTrue(!problems.isEmpty(), "an unknown recipe type should be a problem");

        DataNode tag = DataNode.object();
        DataNode values = DataNode.array();
        values.add(DataNode.of("minecraft:stone"));
        tag.put("values", values);
        problems = StudioSystem.check(server, "tags/block", "minecraft:fine", tag);
        helper.assertTrue(problems.isEmpty(), "a plain tag should check out, got " + problems);

        DataNode prototype = DataNode.object();
        DataNode modules = DataNode.object();
        modules.put("empiric:no_such_module", DataNode.object());
        prototype.put("modules", modules);
        problems = StudioSystem.check(server, Prototypes.TYPE.directory(), "empiric:studio_check", prototype);
        helper.assertTrue(problems.contains("modules.empiric:no_such_module: no such module type"), "an unknown module should be a problem, got " + problems);
        helper.succeed();
    }

    private static void behaviorSuggestions(GameTestHelper helper) {
        String module = Empiric.MODID + ":test_thing_value";
        Map<String, String> fields = GraphSuggestions.fields(List.of(module));
        helper.assertTrue("bool".equals(fields.get(module + ".lamp")), "lamp should be a bool field, got " + fields);
        helper.assertTrue("number".equals(fields.get(module + ".level")), "level should be a number field, got " + fields);
        helper.assertTrue(fields.keySet().iterator().next().startsWith(module + "."), "the preferred module should come first, got " + fields);

        DataNode controls = DataNode.object();
        DataNode list = DataNode.array();
        DataNode control = DataNode.object();
        control.put("id", DataNode.of("lever"));
        list.add(control);
        controls.put("controls", list);
        DataNode types = DataNode.object();
        types.put("empiric:controls", controls);

        Circuit graph = new Circuit();
        CircuitNode out = graph.add("event_out", 0, 0);
        out.set("event", "flashed");
        CircuitNode in = graph.add("field_in", 20, 0);
        in.set("field", module + ".lamp");
        graph.connect(in.id, "value", out.id, "in");
        DataNode written = BehaviorGraphIO.write(graph);
        helper.assertTrue(written.get("nodes").elements().size() == 2 && written.get("links").elements().size() == 1 && written.get("_version") == null, "the graph should write as nodes and links, got " + written);
        Circuit read = BehaviorGraphIO.read(written);
        helper.assertTrue(read.nodes.size() == 2 && read.links.size() == 1 && read.node(out.id).text("event", "").equals("flashed"), "the graph should read back as written");

        List<String> events = GraphSuggestions.events(types, written);
        helper.assertTrue(events.containsAll(List.of("equipped", "ticked", "control:lever", "flashed")), "events should have built-ins, controls and fired events, got " + events);
        helper.assertTrue(BehaviorGraphIO.read(null).nodes.isEmpty(), "no data should read as an empty graph");
        helper.succeed();
    }

    private static void extensionHooks(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        String module = Empiric.MODID + ":studio_test_module";
        GraphSuggestions.eventSource(module, node -> List.of("hooked:" + node.getString("name", "")));
        DataNode own = DataNode.object();
        own.put("name", DataNode.of("one"));
        DataNode modules = DataNode.object();
        modules.put(module, own);
        List<String> events = GraphSuggestions.events(modules, null);
        helper.assertTrue(events.contains("hooked:one"), "a registered event source should add events, got " + events);
        helper.assertTrue(events.indexOf("ticked") < events.indexOf("hooked:one"), "built-in events should come first, got " + events);

        ModuleChecks.register(module, (node, lines) -> lines.add("bad: studio test problem"));
        DataNode prototype = DataNode.object();
        prototype.put("modules", modules);
        List<String> problems = StudioSystem.check(server, Prototypes.TYPE.directory(), "empiric:studio_hook_check", prototype);
        helper.assertTrue(problems.contains("modules." + module + ".bad: studio test problem"), "a registered module check should report problems, got " + problems);

        StudioSystem.check(Prototypes.TYPE, (id, node) -> id.equals("empiric:studio_hook_check") ? List.of("extra: studio test problem") : List.of());
        problems = StudioSystem.check(server, Prototypes.TYPE.directory(), "empiric:studio_hook_check", prototype);
        helper.assertTrue(problems.contains("extra: studio test problem"), "an additive check should run after the usual one, got " + problems);
        helper.succeed();
    }
}
