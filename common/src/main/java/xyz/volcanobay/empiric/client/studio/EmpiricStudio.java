package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.api.client.studio.Studio;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.ui.UiLayouts;
import xyz.volcanobay.empiric.client.studio.preview.builtin.PreviewBuiltins;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataInheritance;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.widget.Button;

import java.util.List;

public final class EmpiricStudio {

    static final String PROTOTYPES = "empiric:prototypes";
    static final String BEHAVIOR_MODULE = "modules.empiric:behavior";
    static final String ACTIONS = "modules.empiric:actions.actions";

    private EmpiricStudio() {
    }

    public static void register() {
        registerPrototypes();
        registerBehaviors();
        Studio.editor(UiLayouts.LAYOUTS.id(), LayoutFileEditor::create);
        registerFileIcons();
        StudioCompletion.registerBuiltIns();
        Studio.completion("graph_event", (context, path, schema) -> BehaviorNodeBodies.events(context));
        PreviewBuiltins.register();
    }

    private static void registerPrototypes() {
        Studio.editor(PROTOTYPES, PrototypeEditor::create);
        Studio.template(PROTOTYPES, "Block", template("blocks", "minecraft:stone"));
        Studio.template(PROTOTYPES, "Entity", template("entities", "minecraft:pig"));
        Studio.template(PROTOTYPES, "Block entity", template("block_entities", "minecraft:furnace"));
        DataNode base = DataNode.object();
        base.put(DataInheritance.ABSTRACT, DataNode.of(true));
        base.put("modules", DataNode.object());
        Studio.template(PROTOTYPES, "Abstract base (only a parent)", base);
        Studio.template(PROTOTYPES, "New block", hosted("block", true));
        Studio.template(PROTOTYPES, "New part", part());
        Studio.template(PROTOTYPES, "New entity", hosted("entity", true));
        Studio.field(PROTOTYPES, ACTIONS, ActionsStudio::body);
        Studio.toolbar((document, context) -> {
            if (!document.type().equals(PROTOTYPES)) {
                return null;
            }
            Button tryOut = new Button("Try in world").icon("icon.play").flat(true).onPress(() -> tryInWorld(document, context));
            tryOut.hint("Gives the block or entity you looked at before opening Studio this prototype's modules, as edited now, without saving");
            return tryOut;
        });
        Studio.menu("Tools", context -> {
            StudioDocument document = context.current();
            return List.of(ContextEntry.of("Try in world", "Give what you looked at the modules as they are now", () -> tryInWorld(document, context))
                    .enabledWhen(() -> document != null && document.type().equals(PROTOTYPES)));
        });
    }

    private static void registerBehaviors() {
        BehaviorNodeBodies.apply();
        Studio.editor(BehaviorGraphStudio.TYPE, BehaviorGraphStudio::createFile);
        Studio.template(BehaviorGraphStudio.TYPE, "Empty graph", BehaviorGraphStudio.emptyGraph());
        Studio.field(PROTOTYPES, BEHAVIOR_MODULE, BehaviorGraphStudio::card);
        BehaviorGraphStudio.graphSource(BehaviorGraphStudio.TYPE, List.of());
        BehaviorGraphStudio.graphSource(PROTOTYPES, List.of(BEHAVIOR_MODULE.split("\\.")));
        Studio.panel(BehaviorGraphStudio.PANEL, "Graph", BehaviorGraphStudio::panel, false);
    }

    private static void registerFileIcons() {
        Studio.fileIcon("prototypes", "icon.prototype");
        Studio.fileIcon("chemistry", "icon.chemical");
        Studio.fileIcon("recipe", "icon.recipe");
        Studio.fileIcon("loot_table", "icon.loot");
        Studio.fileIcon("tags", "icon.tag");
        Studio.fileIcon("advancement", "icon.advancement");
        Studio.fileIcon("ui", "icon.layout");
    }

    private static void tryInWorld(StudioDocument document, StudioContext context) {
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("try"));
        action.put("type", DataNode.of(document.type()));
        action.put("id", DataNode.of(document.id()));
        action.put("content", document.content().copy());
        context.request(action, reply -> context.status(reply.getString("error", reply.getString("message", ""))));
    }

    private static DataNode hosted(String kind, boolean withItem) {
        DataNode node = DataNode.object();
        DataNode host = DataNode.object();
        host.put(kind, DataNode.object());
        if (withItem) {
            host.put("item", DataNode.object());
        }
        node.put("host", host);
        node.put("modules", DataNode.object());
        return node;
    }

    private static DataNode part() {
        DataNode node = hosted("part", true);
        DataNode size = DataNode.array();
        size.add(DataNode.of(8L));
        size.add(DataNode.of(4L));
        size.add(DataNode.of(8L));
        node.get("host").get("part").put("size", size);
        node.get("host").get("part").put("particles", DataNode.of("minecraft:oak_planks"));
        DataNode modules = node.get("modules");
        modules.put("empiric:solid", DataNode.object());
        modules.put("empiric:rotatable", DataNode.object());
        DataNode slots = DataNode.object();
        slots.put("slots", DataNode.array());
        modules.put("empiric:slots", slots);
        return node;
    }

    private static DataNode template(String key, String target) {
        DataNode node = DataNode.object();
        DataNode list = DataNode.array();
        list.add(DataNode.of(target));
        node.put(key, list);
        node.put("modules", DataNode.object());
        return node;
    }
}
