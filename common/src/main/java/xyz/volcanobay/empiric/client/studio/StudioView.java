package xyz.volcanobay.empiric.client.studio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import xyz.volcanobay.empiric.api.client.studio.FieldContext;
import xyz.volcanobay.empiric.api.client.studio.FieldEditor;
import xyz.volcanobay.empiric.api.client.studio.MenuContribution;
import xyz.volcanobay.empiric.api.client.studio.Studio;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.client.studio.StudioEditor;
import xyz.volcanobay.empiric.api.client.studio.ToolbarAction;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.schema.SchemaDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataInheritance;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.bind.Property;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Checkbox;
import xyz.volcanobay.empiric.core.ui.widget.Completion;
import xyz.volcanobay.empiric.core.ui.widget.DataTreeEditor;
import xyz.volcanobay.empiric.core.ui.widget.DockSpace;
import xyz.volcanobay.empiric.core.ui.widget.Draw;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.MenuBar;
import xyz.volcanobay.empiric.core.ui.widget.Panel;
import xyz.volcanobay.empiric.core.ui.widget.SchemaForm;
import xyz.volcanobay.empiric.core.ui.widget.ScrollPanel;
import xyz.volcanobay.empiric.core.ui.widget.Section;
import xyz.volcanobay.empiric.core.ui.widget.Splitter;
import xyz.volcanobay.empiric.core.ui.widget.TextArea;
import xyz.volcanobay.empiric.core.ui.widget.TextField;
import xyz.volcanobay.empiric.core.ui.widget.TreeView;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Empiric Studio's window, laid out like an IDE. A menu bar on top, then docked panels that can be dragged around: the
 * Project tree with every pack and its files, the Editor with a tab per open file, the Inspector with details of the
 * file, and Problems. A status bar runs along the bottom. Each file gets a dedicated editor for its type if one is
 * registered, else a form from the type's schema, else a tree, and every file can also be edited as JSON. Ctrl+S
 * saves, Ctrl+Z and Ctrl+Y undo and redo.
 */
public class StudioView extends Panel implements StudioContext {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final long CHECK_DELAY = 400;
    private static final long CONFIRM_MILLIS = 3000;
    private static final int ICON = 10;
    private static String savedLayout;

    private final Runnable close;
    private final Node root = new Node("root", "", "", "", "");
    private final Map<String, Node> nodes = new HashMap<>();
    private final TreeView<Node> tree;
    private final DockSpace dock = new DockSpace();
    private final ScrollPanel results = new ScrollPanel();
    private final Widget tabRow = new TabStrip();
    private final Widget toolbar = new Widget().layout(FlexLayout.row(1).align(Align.CENTER));
    private final Label problems = new Label("").wrap(true).textColor("error");
    private final Widget editorHolder = new Widget().layout(FlexLayout.column(0).align(Align.STRETCH));
    private final Widget inspector = new Widget().layout(FlexLayout.column(2).align(Align.STRETCH));
    private final Widget problemList = new Widget().layout(FlexLayout.column(1).align(Align.STRETCH));
    private final Label status = new Label("").textColor("text_dim");
    private final Button problemCount = new Button("").icon("icon.warning").flat(true);
    private final Dropdown<String> editingPicker = new Dropdown<>(String.class, List.of(""));
    private final Button reloadButton = new Button("Apply reload").icon("icon.reload");
    private final List<StudioDocument> documents = new ArrayList<>();
    private final Map<String, SchemaDocument> schemas = new HashMap<>();
    private final Set<String> schemaRequests = new HashSet<>();
    private final Map<String, Options> options = new HashMap<>();
    private final Map<String, String> categoryTypes = new HashMap<>();
    private final Map<String, String> packTitles = new LinkedHashMap<>();
    private final Map<String, String> packKinds = new HashMap<>();
    private final Set<String> writablePacks = new HashSet<>();
    private StudioDocument current;
    private List<String> focusedPath;
    private boolean jsonMode;
    private String editing = "";
    private int pending;
    private String search = "";
    private String searched = "";
    private long searchAt;
    private long lastChange;
    private String tabShape = "";
    private String editorShape = "";
    private String inspectorShape = "";
    private String problemShape = "";
    private String confirming = "";
    private long confirmAt;

    public StudioView(Runnable close) {
        this.close = close;
        StudioCompletion.clearCache();
        style("header", null);
        fill();
        layout(FlexLayout.column(0).align(Align.STRETCH));

        MenuBar menu = new MenuBar();
        menu.menu("File", this::fileMenu).menu("Edit", this::editMenu).menu("View", this::viewMenu).menu("Tools", this::toolsMenu);
        menu.trailing(new Label("Saving to").textColor("text_dim"));
        editingPicker.labels(id -> id.isEmpty() ? "no writable pack" : packTitles.getOrDefault(id, id));
        editingPicker.onChange(this::setEditing);
        editingPicker.hint("The pack new files and saves go to");
        editingPicker.width(Length.px(150));
        menu.trailing(editingPicker);
        menu.trailing(Button.tool("icon.close", "Close Studio", close));
        add(menu);

        Widget project = new Widget().layout(FlexLayout.column(2).align(Align.STRETCH));
        project.fill();
        project.padding(Insets.of(2));
        Widget projectTools = new Widget().layout(FlexLayout.row(1).align(Align.CENTER));
        projectTools.add(Button.tool("icon.new_file", "New file", this::newFileDialog));
        projectTools.add(Button.tool("icon.new_pack", "New pack in this world", this::newPackDialog));
        projectTools.add(Button.tool("icon.upload", "Upload a texture, sound or model", this::uploadDialog));
        projectTools.add(new Widget().width(Length.FILL));
        projectTools.add(Button.tool("icon.reload", "Refresh the file list", this::loadPacks));
        project.add(projectTools);
        TextField searchField = new TextField().placeholder("Search files").bind(Property.of(() -> search, value -> {
            search = value;
            searchAt = System.currentTimeMillis();
        }));
        project.add(searchField);
        tree = new TreeView<>(() -> root, node -> node.children);
        tree.label(node -> node.text).notes(node -> node.note).labelColor(this::labelColor).hints(node -> node.hint).menu(this::menu);
        tree.sprites(this::iconOf).expandable(node -> !node.kind.equals("file")).hideRoot(true);
        tree.onSelect(this::selected);
        tree.fill();
        project.add(tree);
        results.content().layout(FlexLayout.column(0).align(Align.STRETCH));
        results.fill();
        results.visible(false);
        project.add(results);

        Widget editor = new Widget().layout(FlexLayout.column(0).align(Align.STRETCH));
        editor.fill();
        editor.add(tabRow);
        toolbar.padding(Insets.of(3, 2));
        editor.add(toolbar);
        problems.padding(Insets.of(6, 0));
        editor.add(problems);
        ScrollPanel scroll = new ScrollPanel();
        scroll.fill();
        editorHolder.width(Length.FILL);
        editorHolder.padding(Insets.of(6, 4));
        scroll.add(editorHolder);
        editor.add(scroll);

        ScrollPanel inspectorScroll = new ScrollPanel();
        inspectorScroll.fill();
        inspector.width(Length.FILL);
        inspector.padding(Insets.of(4));
        inspectorScroll.add(inspector);
        ScrollPanel problemScroll = new ScrollPanel();
        problemScroll.fill();
        problemList.width(Length.FILL);
        problemList.padding(Insets.of(4));
        problemScroll.add(problemList);

        dock.panel("project", "Project", project);
        dock.panel("editor", "Editor", editor);
        dock.panel("inspector", "Inspector", inspectorScroll);
        dock.panel("problems", "Problems", problemScroll);
        dock.panel("preview", "Preview", new StudioPreview(this));
        for (Studio.PanelEntry panel : Studio.panels()) {
            dock.panel(panel.id(), panel.title(), panel.factory().apply(this));
        }
        if (savedLayout == null || !dock.applyLayout(savedLayout)) {
            defaultLayout();
        }
        add(dock);

        Widget statusBar = new StatusBar();
        statusBar.layout(FlexLayout.row(4).align(Align.CENTER));
        statusBar.padding(Insets.of(4, 1));
        status.width(Length.FILL);
        statusBar.add(status);
        problemCount.onPress(() -> dock.show("problems"));
        problemCount.hint("Show the Problems panel");
        statusBar.add(problemCount);
        reloadButton.onPress(this::applyReload);
        reloadButton.flat(true);
        reloadButton.hint("Vanilla files apply on a full reload, like /reload");
        reloadButton.visible(false);
        statusBar.add(reloadButton);
        statusBar.add(new Label("Ctrl+S save  Ctrl+Z undo  Ctrl+Space complete").textColor("text_dim"));
        add(statusBar);

        loadPacks();
    }

    private void defaultLayout() {
        dock.show("editor");
        dock.dock("project", "editor", DockSpace.Zone.LEFT);
        dock.dock("inspector", "editor", DockSpace.Zone.RIGHT);
        dock.dock("preview", "inspector", DockSpace.Zone.TOP);
        for (Studio.PanelEntry panel : Studio.panels()) {
            if (panel.openByDefault()) {
                dock.dock(panel.id(), "editor", DockSpace.Zone.CENTER);
                dock.show("editor");
            }
        }
    }

    @Override
    protected void onDetach() {
        savedLayout = dock.layoutState();
        super.onDetach();
    }

    private final class StatusBar extends Widget {

        @Override
        protected void draw(UiCanvas canvas, float partialTick) {
            canvas.fill(0, 0, width(), height(), color("menu_bar"));
            canvas.fill(0, 0, width(), 1, color("guide"));
        }
    }

    private final class TabStrip extends Widget {

        TabStrip() {
            layout(FlexLayout.row(0).align(Align.STRETCH));
        }

        @Override
        protected void draw(UiCanvas canvas, float partialTick) {
            canvas.fill(0, 0, width(), height(), color("menu_bar"));
            canvas.fill(0, height() - 1, width(), height(), color("guide"));
        }
    }

    /**
     * An open file's tab. Middle click or the cross closes it, and a dot shows unsaved changes.
     */
    private final class Tab extends Widget {

        private final StudioDocument document;

        Tab(StudioDocument document) {
            this.document = document;
            hint(packTitles.getOrDefault(document.pack(), document.pack()) + "\n" + document.path());
            contextEntry(ContextEntry.of("Close", () -> closeDocument(document)));
            contextEntry(ContextEntry.of("Close others", () -> {
                documents.removeIf(other -> other != document && !other.dirty());
                show(document);
            }));
        }

        private int closeX() {
            return width() - ICON - 5;
        }

        @Override
        protected boolean interactive() {
            return true;
        }

        @Override
        protected boolean pointerDown(double x, double y, int button) {
            if (button == Keys.MIDDLE_BUTTON || (button == Keys.LEFT_BUTTON && x >= closeX() - 2)) {
                closeDocument(document);
                return true;
            }
            if (button == Keys.LEFT_BUTTON) {
                show(document);
                return true;
            }
            return false;
        }

        @Override
        protected int contentWidth() {
            return root() == null ? 0 : 6 + ICON + 4 + font().width(document.name()) + 8 + ICON + 5;
        }

        @Override
        protected int contentHeight() {
            return root() == null ? 0 : font().lineHeight() + 10;
        }

        @Override
        protected void draw(UiCanvas canvas, float partialTick) {
            boolean selected = document == current;
            if (selected) {
                canvas.fill(0, 0, width(), height(), color("header"));
                canvas.fill(0, height() - 2, width(), height(), color("accent"));
            } else if (isHovered()) {
                canvas.fill(0, 0, width(), height(), color("widget_hover"));
            }
            canvas.fill(width() - 1, 3, width(), height() - 3, color("guide"));
            int iconY = (height() - ICON) / 2;
            Draw.icon(canvas, theme(), fileIcon(document.category(), document.path()), 6, iconY, ICON);
            int textColor = color(document.dirty() ? "modified" : selected ? "text" : "text_dim");
            canvas.text(document.name(), 6 + ICON + 4, (height() - font().lineHeight()) / 2 + 1, textColor, false);
            if (isHovered() || selected) {
                Draw.icon(canvas, theme(), "icon.close", closeX(), iconY, ICON);
            } else if (document.dirty()) {
                canvas.circle(closeX() + ICON / 2f, height() / 2f, 2.5f, color("modified"));
            }
        }
    }

    /**
     * A row of the browser: the root, a pack, a category or a file.
     */
    static final class Node {

        final String kind;
        final String pack;
        final String category;
        final String path;
        String text;
        String note;
        String hint;
        boolean problems;
        boolean overridden;
        boolean writable;
        String type = "";
        boolean loaded;
        boolean loading;
        final List<Node> children = new ArrayList<>();

        Node(String kind, String pack, String category, String path, String text) {
            this.kind = kind;
            this.pack = pack;
            this.category = category;
            this.path = path;
            this.text = text;
        }
    }

    private String iconOf(Node node) {
        return switch (node.kind) {
            case "pack" -> switch (packKinds.getOrDefault(node.pack, "")) {
                case "world" -> "icon.pack_world";
                case "source" -> "icon.pack_source";
                case "mod" -> "icon.pack_mod";
                default -> "icon.pack_vanilla";
            };
            case "category" -> tree.isFolded(node) ? "icon.folder" : "icon.folder_open";
            case "file" -> fileIcon(node.category, node.path);
            default -> null;
        };
    }

    /**
     * The icon for a file, by what kind of data it holds or else its extension.
     */
    static String fileIcon(String category, String path) {
        if (path.endsWith(".png")) {
            return "icon.file_png";
        }
        if (path.endsWith(".ogg")) {
            return "icon.file_ogg";
        }
        String icon = Studio.fileIconFor(category == null ? "" : category);
        if (icon != null) {
            return icon;
        }
        return path.endsWith(".json") ? "icon.file_json" : "icon.file";
    }

    private record Options(List<String> ids, List<String> tags) {
    }

    private String labelColor(Node node) {
        if (node.problems) {
            return "warning";
        }
        if (node.overridden || (node.kind.equals("pack") && !node.writable)) {
            return "text_dim";
        }
        return "text";
    }

    private Node node(String kind, String pack, String category, String path, String text) {
        String key = kind + "|" + pack + "|" + category + "|" + path;
        Node node = nodes.get(key);
        if (node == null) {
            node = new Node(kind, pack, category, path, text);
            nodes.put(key, node);
            if (!kind.equals("file")) {
                tree.fold(node, true);
            }
        }
        node.text = text;
        return node;
    }

    // Browser

    private void loadPacks() {
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("packs"));
        StudioClient.request(action, this::acceptPacks);
    }

    private void acceptPacks(DataNode reply) {
        DataNode types = reply.get("types");
        if (types != null && types.isArray()) {
            for (DataNode type : types.elements()) {
                categoryTypes.put(type.getString("category", ""), type.getString("id", ""));
            }
        }
        editing = reply.getString("editing", "");
        pending = (int) reply.getNumber("pending", 0);
        packTitles.clear();
        writablePacks.clear();
        root.children.clear();
        DataNode packs = reply.get("packs");
        if (packs != null && packs.isArray()) {
            for (DataNode pack : packs.elements()) {
                String id = pack.getString("id", "");
                boolean writable = pack.getBoolean("writable", false);
                packTitles.put(id, pack.getString("title", id));
                packKinds.put(id, pack.getString("kind", ""));
                if (writable) {
                    writablePacks.add(id);
                }
                Node packNode = node("pack", id, "", "", pack.getString("title", id));
                packNode.note = id.equals(reply.getString("editing", "")) ? "saving here" : writable ? null : "read-only";
                packNode.writable = writable;
                packNode.hint = id + "\n" + switch (pack.getString("kind", "")) {
                    case "world" -> "A datapack in this world";
                    case "source" -> "A mod's source resources. Saves land in the repository";
                    case "mod" -> "A mod's files. Use Override to change one in your pack";
                    default -> "Minecraft's own files. Use Override to change one in your pack";
                };
                packNode.children.clear();
                DataNode categories = pack.get("categories");
                if (categories != null && categories.isArray()) {
                    for (DataNode category : categories.elements()) {
                        String categoryId = category.getString("id", "");
                        Node categoryNode = node("category", id, categoryId, "", categoryTitle(categoryId));
                        categoryNode.note = String.valueOf(category.getNumber("count", 0));
                        categoryNode.type = category.getString("type", "");
                        categoryNode.hint = categoryNode.type.isEmpty() ? categoryId : categoryNode.type;
                        categoryNode.loaded = false;
                        packNode.children.add(categoryNode);
                    }
                }
                root.children.add(packNode);
            }
        }
        List<String> choices = new ArrayList<>(writablePacks.isEmpty() ? List.of("") : List.copyOf(packTitles.keySet().stream().filter(writablePacks::contains).toList()));
        editingPicker.options(choices);
        editingPicker.setValue(editing);
        Node editingNode = nodes.get("pack|" + editing + "||");
        if (editingNode != null) {
            tree.fold(editingNode, false);
        }
        tree.refresh();
    }

    private static String categoryTitle(String category) {
        return category.startsWith("assets:") ? "assets/" + category.substring("assets:".length()) : category;
    }

    private void loadFiles(Node category) {
        category.loading = true;
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("files"));
        action.put("pack", DataNode.of(category.pack));
        action.put("category", DataNode.of(category.category));
        StudioClient.request(action, reply -> {
            category.loading = false;
            category.loaded = true;
            category.children.clear();
            DataNode files = reply.get("files");
            if (files != null && files.isArray()) {
                for (DataNode file : files.elements()) {
                    category.children.add(fileNode(category.pack, file));
                }
            }
            tree.refresh();
        });
    }

    private Node fileNode(String pack, DataNode file) {
        String path = file.getString("path", "");
        Node node = node("file", pack, file.getString("category", ""), path, file.getString("id", ""));
        String winner = file.getString("winner", "");
        node.overridden = !winner.isEmpty() && !winner.equals(pack);
        node.problems = file.getBoolean("problems", false);
        node.note = node.overridden ? "overridden" : node.problems ? "has problems" : null;
        node.hint = path + (node.overridden ? "\nThe game uses the copy in " + packTitles.getOrDefault(winner, winner) : "") + (node.problems ? "\nHas problems" : "");
        return node;
    }

    private void selected(Node node) {
        if (node == null) {
            return;
        }
        if (node.kind.equals("file")) {
            open(node.pack, node.path);
        } else if (!node.kind.equals("root")) {
            tree.fold(node, !tree.isFolded(node));
        }
    }

    private List<ContextEntry> menu(Node node) {
        List<ContextEntry> entries = new ArrayList<>();
        if (node.kind.equals("file")) {
            entries.add(ContextEntry.of("Open", () -> open(node.pack, node.path)));
        }
        if (node.kind.equals("category") && !node.category.startsWith("assets:")) {
            entries.add(ContextEntry.of("New file here", () -> newFileDialog(node.category)));
        }
        if (node.kind.equals("pack") && writablePacks.contains(node.pack)) {
            entries.add(ContextEntry.of("Save new files here", () -> setEditing(node.pack)));
        }
        entries.add(ContextEntry.of("Refresh", this::loadPacks));
        return entries;
    }

    private void setEditing(String pack) {
        if (pack == null || pack.isEmpty() || pack.equals(editing)) {
            return;
        }
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("editing"));
        action.put("pack", DataNode.of(pack));
        StudioClient.request(action, reply -> {
            editing = reply.getString("editing", editing);
            editingPicker.setValue(editing);
            status("New files and overrides go to " + packTitles.getOrDefault(editing, editing));
        });
    }

    // Documents

    @Override
    public StudioDocument current() {
        return current;
    }

    /**
     * The list entry last opened in the form or picked in the preview, so the two show the same one.
     */
    @Override
    public List<String> focusedPath() {
        return focusedPath;
    }

    @Override
    public void focus(List<String> path) {
        focusedPath = path;
    }

    public String editingPack() {
        return editing;
    }

    /**
     * Opens a file, or shows it if it's open already.
     */
    public void open(String pack, String path) {
        for (StudioDocument document : documents) {
            if (document.same(pack, path)) {
                show(document);
                return;
            }
        }
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("read"));
        action.put("pack", DataNode.of(pack));
        action.put("path", DataNode.of(path));
        status("Opening " + path + "...");
        StudioClient.request(action, reply -> {
            if (!reply.getString("error", "").isEmpty()) {
                status(reply.getString("error", ""));
                return;
            }
            StudioDocument document = new StudioDocument(pack, path, reply.getString("category", ""), reply.getString("id", ""));
            fill(document, reply);
            documents.add(document);
            show(document);
            status("");
        });
    }

    @Override
    public void openEntry(String category, String id) {
        if (id.isEmpty()) {
            return;
        }
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("search"));
        action.put("query", DataNode.of(id));
        StudioClient.request(action, reply -> {
            DataNode files = reply.get("files");
            if (files != null && files.isArray()) {
                for (DataNode file : files.elements()) {
                    if (file.getString("category", "").equals(category) && file.getString("id", "").equals(id)) {
                        open(file.getString("pack", ""), file.getString("path", ""));
                        return;
                    }
                }
            }
            status("No " + category + " file named " + id);
        });
    }

    @Override
    public void showPanel(String id) {
        dock.show(id);
    }

    @Override
    public void request(DataNode action, Consumer<DataNode> reply) {
        StudioClient.request(action, reply);
    }

    private void fill(StudioDocument document, DataNode reply) {
        document.type = reply.getString("type", "");
        document.writable = reply.getBoolean("writable", false);
        document.inheritable = reply.getBoolean("inheritable", false);
        document.checked = reply.getBoolean("checked", false);
        document.binary = reply.getBoolean("binary", false);
        document.winner = reply.getString("winner", "");
        document.exists = true;
        DataNode content = reply.get("content");
        if (content != null) {
            document.saved = content.copy();
            document.content = content;
            document.invalidText = null;
        } else {
            document.invalidText = reply.getString("text", null);
        }
        document.inherited = reply.get("inherited");
        document.problems = strings(reply.get("problems"));
        document.version++;
        document.lastParents = parentsKey(document);
        loadSchema(document);
    }

    /**
     * Starts a new file in the pack new files go to. It exists on the server only once saved.
     */
    public void create(String category, String id, DataNode content) {
        if (editing.isEmpty()) {
            status("There is no pack to save to. Make one with New pack first");
            return;
        }
        String full = id.contains(":") ? id : "minecraft:" + id;
        String path = "data/" + full.substring(0, full.indexOf(':')) + "/" + category + "/" + full.substring(full.indexOf(':') + 1) + ".json";
        for (StudioDocument document : documents) {
            if (document.same(editing, path)) {
                show(document);
                return;
            }
        }
        StudioDocument document = new StudioDocument(editing, path, category, full);
        document.type = categoryTypes.getOrDefault(category, "");
        document.writable = true;
        document.checked = true;
        document.content = content == null || !content.isObject() ? DataNode.object() : content.copy();
        document.version++;
        documents.add(document);
        loadSchema(document);
        show(document);
        status("New file " + path + ". Save to create it in " + packTitles.getOrDefault(editing, editing));
    }

    public void show(StudioDocument document) {
        current = document;
        editorShape = "";
        tabShape = "";
    }

    private void closeDocument(StudioDocument document) {
        if (document.dirty() && !confirm("close|" + document.path())) {
            status("Unsaved changes in " + document.title() + ". Close again to drop them");
            return;
        }
        int index = documents.indexOf(document);
        documents.remove(document);
        if (current == document) {
            current = documents.isEmpty() ? null : documents.get(Math.max(0, Math.min(index, documents.size() - 1)));
        }
        editorShape = "";
        tabShape = "";
    }

    private boolean confirm(String key) {
        long now = System.currentTimeMillis();
        if (key.equals(confirming) && now - confirmAt < CONFIRM_MILLIS) {
            confirming = "";
            return true;
        }
        confirming = key;
        confirmAt = now;
        return false;
    }

    public void save() {
        StudioDocument document = current;
        if (document == null || document.invalidText != null) {
            return;
        }
        if (!document.writable) {
            status("This file is read-only. Use Override to copy it into " + packTitles.getOrDefault(editing, "a pack"));
            return;
        }
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("save"));
        action.put("pack", DataNode.of(document.pack()));
        action.put("path", DataNode.of(document.path()));
        DataNode sent = document.content.copy();
        action.put("content", sent);
        status("Saving...");
        StudioClient.request(action, reply -> {
            String error = reply.getString("error", "");
            if (!error.isEmpty()) {
                status(error);
                return;
            }
            boolean created = !document.exists;
            document.saved = sent;
            document.exists = true;
            document.saveProblems = List.of();
            document.problems = strings(reply.get("problems"));
            pending = (int) reply.getNumber("pending", pending);
            status(document.problems.isEmpty() ? "Saved " + document.path() : "Saved with problems");
            refreshCategory(document.pack(), document.category(), created);
        });
    }

    private void refreshCategory(String pack, String category, boolean created) {
        Node node = nodes.get("category|" + pack + "|" + category + "|");
        if (node == null || created) {
            loadPacks();
        }
        if (node != null) {
            loadFiles(node);
        }
    }

    private void delete() {
        StudioDocument document = current;
        if (document == null || !document.writable) {
            return;
        }
        if (!document.exists) {
            closeDocument(document);
            return;
        }
        if (!confirm("delete|" + document.path())) {
            status("Press Delete again to delete " + document.path() + " from " + packTitles.getOrDefault(document.pack(), document.pack()));
            return;
        }
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("delete"));
        action.put("pack", DataNode.of(document.pack()));
        action.put("path", DataNode.of(document.path()));
        StudioClient.request(action, reply -> {
            String error = reply.getString("error", "");
            if (!error.isEmpty()) {
                status(error);
                return;
            }
            pending = (int) reply.getNumber("pending", pending);
            documents.remove(document);
            if (current == document) {
                current = documents.isEmpty() ? null : documents.getLast();
            }
            editorShape = "";
            tabShape = "";
            status("Deleted " + document.path());
            refreshCategory(document.pack(), document.category(), true);
        });
    }

    private void applyReload() {
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("reload"));
        status("Reloading data...");
        StudioClient.request(action, reply -> {
        });
    }

    /**
     * Another editor saved or deleted a file.
     */
    void changed(String pack, String path, int pending) {
        this.pending = pending;
        for (StudioDocument document : documents) {
            if (document.same(pack, path)) {
                if (document.dirty()) {
                    status(path + " changed on the server while you edit it here");
                } else {
                    reread(document);
                }
            }
        }
        for (Node node : nodes.values()) {
            if (node.kind.equals("category") && node.pack.equals(pack) && path.contains("/" + node.category + "/")) {
                node.loaded = false;
                if (!tree.isFolded(node)) {
                    loadFiles(node);
                }
            }
        }
    }

    void reloaded(String error, int pending) {
        this.pending = pending;
        status(error.isEmpty() ? "Reloaded" : error);
        loadPacks();
    }

    private void reread(StudioDocument document) {
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("read"));
        action.put("pack", DataNode.of(document.pack()));
        action.put("path", DataNode.of(document.path()));
        StudioClient.request(action, reply -> {
            if (reply.getString("error", "").isEmpty()) {
                fill(document, reply);
                if (document == current) {
                    editorShape = "";
                }
            }
        });
    }

    // Schemas, ids and checks

    private void loadSchema(StudioDocument document) {
        String type = document.type();
        if (type.isEmpty()) {
            return;
        }
        SchemaDocument known = schemas.get(type);
        if (known != null) {
            document.schema = known;
            return;
        }
        if (!schemaRequests.add(type)) {
            return;
        }
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("schema"));
        action.put("type", DataNode.of(type));
        StudioClient.request(action, reply -> {
            DataNode node = reply.get("schema");
            if (node == null) {
                status("No schema for " + type + ": " + reply.getString("error", ""));
                return;
            }
            SchemaDocument schema;
            try {
                schema = SchemaDocument.fromNode(node);
            } catch (RuntimeException e) {
                status("Couldn't read the schema of " + type + ": " + e.getMessage());
                return;
            }
            schemas.put(type, schema);
            for (StudioDocument open : documents) {
                if (open.type().equals(type)) {
                    open.schema = schema;
                    open.inheritable |= schema.resolve(schema.root()) instanceof Schema.Obj object && object.field(DataInheritance.PARENT) != null;
                }
            }
            editorShape = "";
        });
    }

    /**
     * The data type id of a category, such as {@code empiric:prototypes} for {@code prototypes}, or null.
     */
    @Override
    public String typeOfCategory(String category) {
        return categoryTypes.get(category);
    }

    /**
     * Suggestions for a value of the schema, guessed from the field's name for plain text.
     */
    @Override
    public Completion.Completer completer(List<String> path, Schema schema) {
        return StudioCompletion.forSchema(this, path, schema);
    }

    /**
     * The ids a reference may take, with tags when it allows them. Empty until the server sends them.
     */
    @Override
    public List<String> options(Schema.Ref ref) {
        Options known = options.get(ref.registry());
        if (known == null) {
            options.put(ref.registry(), new Options(List.of(), List.of()));
            DataNode action = DataNode.object();
            action.put("action", DataNode.of("ids"));
            action.put("registry", DataNode.of(ref.registry()));
            StudioClient.request(action, reply -> {
                options.put(ref.registry(), new Options(strings(reply.get("ids")), strings(reply.get("tags"))));
                editorShape = "";
            });
            return List.of();
        }
        if (!ref.tags() || known.tags().isEmpty()) {
            return known.ids();
        }
        List<String> both = new ArrayList<>(known.ids());
        both.addAll(known.tags());
        return both;
    }

    private void check(StudioDocument document) {
        document.checkedVersion = document.version;
        if (!document.checked || document.invalidText != null) {
            return;
        }
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("check"));
        action.put("category", DataNode.of(document.category()));
        action.put("id", DataNode.of(document.id()));
        action.put("content", document.content.copy());
        long version = document.version;
        StudioClient.request(action, reply -> {
            if (document.version == version || document.checkedVersion == version) {
                document.problems = strings(reply.get("problems"));
                document.saveProblems = List.of();
            }
        });
        String parents = parentsKey(document);
        if (document.inheritable && !parents.equals(document.lastParents)) {
            document.lastParents = parents;
            DataNode inherit = DataNode.object();
            inherit.put("action", DataNode.of("inherited"));
            inherit.put("type", DataNode.of(document.type()));
            inherit.put("id", DataNode.of(document.id()));
            inherit.put("content", document.content.copy());
            StudioClient.request(inherit, reply -> {
                DataNode inherited = reply.get("inherited");
                if (inherited != null) {
                    document.inherited = inherited;
                }
            });
        }
    }

    private static String parentsKey(StudioDocument document) {
        DataNode parent = document.content == null || !document.content.isObject() ? null : document.content.get(DataInheritance.PARENT);
        return parent == null ? "" : parent.toString();
    }

    // Editors

    @Override
    protected void tick() {
        long now = System.currentTimeMillis();
        reloadButton.visible(pending > 0);
        reloadButton.text("Apply reload (" + pending + ")");
        String inspectorKey = current == null ? "" : current.pack() + "|" + current.path() + "|" + current.exists + "|" + current.writable + "|" + current.winner + "|" + (current.schema != null) + "|" + current.parents();
        if (!inspectorKey.equals(inspectorShape)) {
            inspectorShape = inspectorKey;
            rebuildInspector();
        }
        List<String> allProblems = current == null ? List.of() : current.problems();
        String problemKey = String.join("\n", allProblems) + "|" + (current == null ? "" : current.name());
        if (!problemKey.equals(problemShape)) {
            problemShape = problemKey;
            rebuildProblems(allProblems);
            problemCount.text(allProblems.size() + (allProblems.size() == 1 ? " problem" : " problems"));
            problemCount.visible(!allProblems.isEmpty());
        }
        if (!search.equals(searched) && now - searchAt > 300) {
            searched = search;
            runSearch();
        }
        for (Node node : nodes.values()) {
            if (node.kind.equals("category") && !node.loaded && !node.loading && !tree.isFolded(node)) {
                loadFiles(node);
            }
        }
        StringBuilder tabs = new StringBuilder();
        for (StudioDocument document : documents) {
            tabs.append(document.path()).append(document == current ? "<" : "").append('|');
        }
        if (!tabs.toString().equals(tabShape)) {
            tabShape = tabs.toString();
            rebuildTabs();
        }
        String shape = current == null ? "" : current.path() + "|" + current.pack() + "|" + jsonMode + "|" + (current.schema != null) + "|" + (current.invalidText != null) + "|" + current.writable;
        if (!shape.equals(editorShape)) {
            editorShape = shape;
            rebuildToolbar();
            rebuildEditor();
        }
        if (current != null && current.version != current.checkedVersion) {
            if (current.version != current.seenVersion) {
                current.seenVersion = current.version;
                lastChange = now;
            } else if (now - lastChange > CHECK_DELAY) {
                check(current);
            }
        }
        List<String> lines = current == null ? List.of() : current.schema != null && !jsonMode ? current.generalProblems() : current.problems();
        String text = String.join("\n", lines);
        if (!text.equals(problems.text())) {
            problems.setValue(text);
        }
    }

    private void rebuildTabs() {
        tabRow.clear();
        for (StudioDocument document : documents) {
            tabRow.add(new Tab(document));
        }
        if (documents.isEmpty()) {
            Label empty = new Label("Open a file from the Project panel, or make one with File > New file").textColor("text_dim");
            empty.padding(Insets.of(6, 4));
            tabRow.add(empty);
        }
    }

    private void rebuildToolbar() {
        toolbar.clear();
        StudioDocument document = current;
        if (document == null) {
            return;
        }
        Button save = toolbar.add(Button.tool("icon.save", "Save (Ctrl+S)", this::save));
        save.watch(document::dirty, dirty -> save.enabled(dirty && document.writable));
        save.enabled(document.dirty() && document.writable);
        Button undo = toolbar.add(Button.tool("icon.undo", "Undo (Ctrl+Z)", () -> document.undo()));
        undo.watch(document::canUndo, can -> undo.enabled(can));
        Button redo = toolbar.add(Button.tool("icon.redo", "Redo (Ctrl+Y)", () -> document.redo()));
        redo.watch(document::canRedo, can -> redo.enabled(can));
        Button revert = toolbar.add(Button.tool("icon.revert", "Revert to the saved file", document::revert));
        revert.watch(document::dirty, dirty -> revert.enabled(dirty && document.saved != null));
        toolbar.add(new Separator());
        if (!document.binary) {
            toolbar.add(Button.tool(jsonMode ? "icon.form" : "icon.code", jsonMode ? "Edit with the form" : "Edit the JSON text", () -> jsonMode = !jsonMode));
        }
        for (ToolbarAction action : Studio.toolbarActions()) {
            Widget widget = action.create(document, this);
            if (widget != null) {
                toolbar.add(widget);
            }
        }
        if (document.writable) {
            toolbar.add(Button.tool("icon.delete", "Delete this file (press twice)", this::delete));
        } else if (document.exists) {
            Button override = new Button("Override").icon("icon.new_file").flat(true).onPress(() -> override(document));
            override.hint("Copy this file into the pack you save to, so the game uses your copy");
            toolbar.add(override);
        }
        toolbar.add(new Widget().width(Length.FILL));
        String where = packTitles.getOrDefault(document.pack(), document.pack()) + "  >  " + document.path();
        if (!document.writable) {
            where += "  (read-only)";
        }
        toolbar.add(new Label(where).textColor("text_dim"));
    }

    private static final class Separator extends Widget {

        Separator() {
            size(Length.px(5), Length.px(12));
        }

        @Override
        protected void draw(UiCanvas canvas, float partialTick) {
            canvas.fill(2, 0, 3, height(), color("guide"));
        }
    }

    // Menus

    private List<ContextEntry> fileMenu() {
        StudioDocument document = current;
        List<ContextEntry> entries = new ArrayList<>();
        entries.add(ContextEntry.of("New file...", this::newFileDialog));
        entries.add(ContextEntry.of("New pack...", "Make a datapack in this world to save to", this::newPackDialog));
        entries.add(ContextEntry.of("Upload asset...", "Copy a texture, sound or model from your computer", this::uploadDialog));
        entries.add(ContextEntry.SEPARATOR);
        entries.add(ContextEntry.of("Save    Ctrl+S", this::save).enabledWhen(() -> document != null && document.dirty() && document.writable));
        entries.add(ContextEntry.of("Revert", () -> document.revert()).enabledWhen(() -> document != null && document.dirty() && document.saved != null));
        entries.add(ContextEntry.SEPARATOR);
        entries.add(ContextEntry.of("Close tab", () -> closeDocument(document)).enabledWhen(() -> document != null));
        entries.add(ContextEntry.of("Close Studio", close));
        return entries;
    }

    private List<ContextEntry> editMenu() {
        StudioDocument document = current;
        List<ContextEntry> entries = new ArrayList<>();
        entries.add(ContextEntry.of("Undo    Ctrl+Z", () -> document.undo()).enabledWhen(() -> document != null && document.canUndo()));
        entries.add(ContextEntry.of("Redo    Ctrl+Y", () -> document.redo()).enabledWhen(() -> document != null && document.canRedo()));
        entries.add(ContextEntry.SEPARATOR);
        entries.add(ContextEntry.of("Override", "Copy this file into the pack you save to", () -> override(document)).enabledWhen(() -> document != null && !document.writable && document.exists));
        entries.add(ContextEntry.of("Delete file", this::delete).enabledWhen(() -> document != null && document.writable));
        return entries;
    }

    private List<ContextEntry> viewMenu() {
        List<ContextEntry> entries = new ArrayList<>();
        entries.add(ContextEntry.of(jsonMode ? "Edit with the form" : "Edit as JSON", () -> jsonMode = !jsonMode).enabledWhen(() -> current != null && !current.binary));
        entries.add(ContextEntry.SEPARATOR);
        for (String id : dock.panelIds()) {
            boolean open = dock.isOpen(id);
            entries.add(ContextEntry.of((open ? "Hide " : "Show ") + dock.title(id), () -> {
                if (open) {
                    dock.close(id);
                } else {
                    dock.show(id);
                }
            }));
        }
        entries.add(ContextEntry.of("Reset layout", () -> {
            for (String id : dock.panelIds()) {
                dock.close(id);
            }
            defaultLayout();
        }));
        entries.add(ContextEntry.SEPARATOR);
        entries.add(ContextEntry.of("Fold all folders", () -> {
            for (Node node : nodes.values()) {
                if (!node.kind.equals("file")) {
                    tree.fold(node, true);
                }
            }
        }));
        return entries;
    }

    private List<ContextEntry> toolsMenu() {
        List<ContextEntry> entries = new ArrayList<>();
        for (MenuContribution contribution : Studio.menuContributions("Tools")) {
            entries.addAll(contribution.entries(this));
        }
        entries.add(ContextEntry.of("Apply reload (" + pending + ")", "Vanilla files apply on a full reload, like /reload", this::applyReload).enabledWhen(() -> pending > 0));
        entries.add(ContextEntry.of("Refresh files", this::loadPacks));
        return entries;
    }

    // Inspector and problems

    private void rebuildInspector() {
        inspector.clear();
        StudioDocument document = current;
        if (document == null) {
            inspector.add(new Label("No file open").textColor("text_dim"));
            return;
        }
        Section file = inspector.add(new Section(document.name()).icon(fileIcon(document.category(), document.path())));
        info(file, "Id", document.id());
        info(file, "Type", document.type().isEmpty() ? categoryTitle(document.category()) : document.type());
        info(file, "Pack", packTitles.getOrDefault(document.pack(), document.pack()));
        info(file, "Path", document.path());
        String state = !document.exists ? "New, not saved yet" : !document.writable ? "Read-only. Override copies it into your pack" : "Editable";
        info(file, "State", state);
        if (!document.winner.isEmpty() && !document.winner.equals(document.pack())) {
            info(file, "In game", "The game uses the copy in " + packTitles.getOrDefault(document.winner, document.winner));
        }
        if (document.inheritable) {
            List<String> parents = document.parents();
            info(file, "Inherits", parents.isEmpty() ? "nothing" : String.join(", ", parents));
        }
        SchemaDocument schema = document.schema;
        if (schema != null && schema.root() instanceof Schema.Obj obj && obj.doc() != null && !obj.doc().isEmpty()) {
            Section about = inspector.add(new Section("About this type").icon("icon.file"));
            about.add(new Label(obj.doc()).wrap(true).textColor("text_dim"));
        }
        Section keys = inspector.add(new Section("Keys"));
        keys.open(false);
        info(keys, "Ctrl+S", "Save");
        info(keys, "Ctrl+Z / Ctrl+Y", "Undo and redo");
        info(keys, "Ctrl+Space", "Suggest values");
        info(keys, "Middle click", "Close a tab");
    }

    private static void info(Section section, String key, String value) {
        Widget row = new Widget().layout(FlexLayout.row(4).align(Align.START));
        row.add(new Label(key).textColor("text_dim")).width(Length.px(64));
        Label text = new Label(value).wrap(true);
        text.width(Length.FILL);
        row.add(text);
        section.add(row);
    }

    private void rebuildProblems(List<String> lines) {
        problemList.clear();
        if (lines.isEmpty()) {
            problemList.add(new Label(current == null ? "No file open" : "No problems in " + current.name()).textColor("text_dim"));
            return;
        }
        for (String line : lines) {
            Widget row = new Widget().layout(FlexLayout.row(4).align(Align.START));
            row.add(new IconWidget("icon.error"));
            Label text = new Label(line).wrap(true);
            text.width(Length.FILL);
            row.add(text);
            problemList.add(row);
        }
    }

    private static final class IconWidget extends Widget {

        private final String key;

        IconWidget(String key) {
            this.key = key;
            size(Length.px(ICON), Length.px(ICON));
        }

        @Override
        protected void draw(UiCanvas canvas, float partialTick) {
            Draw.icon(canvas, theme(), key, 0, 0, ICON);
        }
    }

    private void rebuildEditor() {
        editorHolder.clear();
        StudioDocument document = current;
        if (document == null) {
            return;
        }
        if (document.binary) {
            editorHolder.add(new Label("This file isn't text. Pick another file to edit it.").textColor("text_dim"));
            return;
        }
        if (jsonMode || document.invalidText != null) {
            editorHolder.add(jsonEditor(document));
            return;
        }
        StudioEditor editor = Studio.editorFor(document.type());
        if (editor != null) {
            editorHolder.add(editor.create(document, this));
            return;
        }
        if (!document.type().isEmpty()) {
            if (document.schema == null) {
                editorHolder.add(new Label("Loading the form...").textColor("text_dim"));
                return;
            }
            editorHolder.add(form(document, document.schema, null));
            return;
        }
        editorHolder.add(new DataTreeEditor(new DataTreeEditor.Source() {
            @Override
            public DataNode shown() {
                return document.content;
            }

            @Override
            public void set(List<String> path, DataNode value) {
                document.set(path, value);
            }

            @Override
            public boolean writable() {
                return document.writable;
            }
        }));
    }

    /**
     * A form for the document from a schema. {@code custom} can show some fields its own way, as in
     * {@link SchemaForm.Source#custom}, or be null. Fields it leaves get the field editors registered for the
     * document's type.
     */
    @Override
    public SchemaForm form(StudioDocument document, SchemaDocument schema, CustomFields custom) {
        return new SchemaForm(schema, new SchemaForm.Source() {
            @Override
            public DataNode value() {
                return document.content;
            }

            @Override
            public DataNode fallback() {
                return document.inherited;
            }

            @Override
            public void set(List<String> path, DataNode value) {
                document.set(path, value);
            }

            @Override
            public boolean writable() {
                return document.writable;
            }

            @Override
            public List<String> options(Schema.Ref ref) {
                return StudioView.this.options(ref);
            }

            @Override
            public Completion.Completer completer(List<String> path, Schema schema) {
                return StudioView.this.completer(path, schema);
            }

            @Override
            public void focused(List<String> path) {
                focusedPath = List.copyOf(path);
            }

            @Override
            public List<String> problems(List<String> path) {
                return document.problemsAt(path);
            }

            @Override
            public Widget custom(List<String> path, Schema schema, SchemaForm form) {
                Widget own = custom == null ? null : custom.field(path, schema, form);
                if (own != null) {
                    return own;
                }
                FieldEditor editor = Studio.fieldEditor(document.type(), path);
                return editor == null ? null : editor.body(new FieldContext(form, document, StudioView.this, List.copyOf(path), schema));
            }
        });
    }

    private Widget jsonEditor(StudioDocument document) {
        Widget column = new Widget().layout(FlexLayout.column(3).align(Align.STRETCH));
        Label error = new Label("").textColor("error").wrap(true);
        TextArea area = new TextArea(document.invalidText != null ? document.invalidText : GSON.toJson(JsonNodes.toJson(document.content)));
        area.rows(30);
        area.width(Length.FILL);
        area.completer(JsonCompletion.of(this, document));
        long[] shown = {document.version};
        area.onChange(text -> {
            DataNode parsed = parse(text);
            if (parsed == null) {
                error.setValue("Not valid JSON yet. The form and saving wait until it is.");
                return;
            }
            error.setValue("");
            document.replace(parsed, List.of("<json>"));
            shown[0] = document.version;
        });
        area.watch(() -> document.version, version -> {
            if (version != shown[0] && !area.isFocused()) {
                shown[0] = version;
                area.setText(GSON.toJson(JsonNodes.toJson(document.content)));
            }
        });
        if (!document.writable) {
            area.enabled(false);
        }
        column.add(error);
        column.add(area);
        return column;
    }

    private static DataNode parse(String text) {
        try {
            JsonReader reader = new JsonReader(new StringReader(text));
            reader.setLenient(true);
            return JsonNodes.toNode(JsonParser.parseReader(reader));
        } catch (RuntimeException e) {
            return null;
        }
    }

    // Search and new files

    private void runSearch() {
        String query = searched.trim();
        tree.visible(query.isEmpty());
        results.visible(!query.isEmpty());
        if (query.isEmpty()) {
            return;
        }
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("search"));
        action.put("query", DataNode.of(query));
        StudioClient.request(action, reply -> {
            if (!Objects.equals(query, searched.trim())) {
                return;
            }
            results.content().clear();
            DataNode files = reply.get("files");
            if (files == null || !files.isArray() || files.elements().isEmpty()) {
                results.add(new Label("Nothing found").textColor("text_dim"));
                return;
            }
            for (DataNode file : files.elements()) {
                String pack = file.getString("pack", "");
                String path = file.getString("path", "");
                Button button = new Button(file.getString("id", "") + "  " + categoryTitle(file.getString("category", ""))).onPress(() -> open(pack, path));
                button.hint(packTitles.getOrDefault(pack, pack) + "\n" + path);
                results.add(button);
            }
        });
    }

    private void newFileDialog() {
        newFileDialog("");
    }

    private void newFileDialog(String category) {
        Panel dialog = new Panel();
        dialog.layout(FlexLayout.column(4).align(Align.STRETCH));
        dialog.padding(Insets.of(6));
        dialog.width(Length.px(280));
        dialog.add(new Label("New file in " + packTitles.getOrDefault(editing, "no pack")));
        List<String> categories = new ArrayList<>(categoryTypes.keySet());
        categories.sort(String::compareTo);
        for (Node pack : root.children) {
            for (Node node : pack.children) {
                if (!node.category.startsWith("assets:") && !categories.contains(node.category)) {
                    categories.add(node.category);
                }
            }
        }
        if (categories.isEmpty()) {
            categories.add("");
        }
        Dropdown<String> kind = new Dropdown<>(String.class, categories);
        kind.labels(id -> categoryTypes.containsKey(id) ? id + "  (" + categoryTypes.get(id) + ")" : id);
        kind.setValue(categories.contains(category) ? category : categories.getFirst());
        dialog.add(kind);
        List<String> templateNames = new ArrayList<>();
        Dropdown<String> template = new Dropdown<>(String.class, List.of("Empty"));
        Runnable updateTemplates = () -> {
            templateNames.clear();
            templateNames.add("Empty");
            templateNames.addAll(Studio.templates(categoryTypes.getOrDefault(kind.value(), "")).keySet());
            template.options(List.copyOf(templateNames));
            template.setValue("Empty");
            template.visible(templateNames.size() > 1);
        };
        kind.onChange(value -> updateTemplates.run());
        updateTemplates.run();
        template.hint("What the new file starts with");
        dialog.add(template);
        String namespace = editing.startsWith("mod/") ? editing.substring("mod/".length()) : editing.startsWith("world/") ? editing.substring("world/".length()) : "minecraft";
        String[] id = {namespace + ":"};
        TextField name = new TextField().placeholder("namespace:name").bind(Property.of(() -> id[0], value -> id[0] = value));
        dialog.add(name);
        Button make = new Button("Create").onPress(() -> {
            String typed = id[0].trim();
            if (typed.isEmpty() || typed.endsWith(":") || kind.value() == null) {
                return;
            }
            root().closePopup(dialog);
            DataNode start = Studio.templates(categoryTypes.getOrDefault(kind.value(), "")).get(template.value());
            create(kind.value(), typed, start == null ? DataNode.object() : start);
        });
        dialog.add(make);
        root().openPopup(dialog, x() + 40, y() + 60);
        root().focus(name);
    }

    private void override(StudioDocument document) {
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("override"));
        action.put("pack", DataNode.of(document.pack()));
        action.put("path", DataNode.of(document.path()));
        StudioClient.request(action, reply -> {
            String error = reply.getString("error", "");
            if (!error.isEmpty()) {
                status(error);
                return;
            }
            String pack = reply.getString("pack", editing);
            closeDocument(document);
            open(pack, reply.getString("path", document.path()));
            status("Copied into " + packTitles.getOrDefault(pack, pack) + ". The game uses this copy now");
        });
    }

    private void newPackDialog() {
        Panel dialog = new Panel();
        dialog.layout(FlexLayout.column(4).align(Align.STRETCH));
        dialog.padding(Insets.of(6));
        dialog.width(Length.px(280));
        dialog.add(new Label("New datapack in this world"));
        String[] id = {""};
        String[] namespace = {""};
        String[] title = {""};
        boolean[] optional = {false};
        TextField idField = new TextField().placeholder("Folder name, like my_pack").bind(Property.of(() -> id[0], value -> id[0] = value));
        dialog.add(idField);
        dialog.add(new TextField().placeholder("Namespace (the folder name if empty)").bind(Property.of(() -> namespace[0], value -> namespace[0] = value)));
        dialog.add(new TextField().placeholder("Title players see").bind(Property.of(() -> title[0], value -> title[0] = value)));
        Checkbox optionalBox = new Checkbox("Players may skip its assets");
        optionalBox.bind(Property.of(() -> optional[0], value -> optional[0] = value));
        dialog.add(optionalBox);
        Label error = new Label("").textColor("error");
        error.wrap(true);
        dialog.add(error);
        dialog.add(new Button("Create and save to it").onPress(() -> {
            String folder = id[0].trim();
            if (folder.isEmpty()) {
                return;
            }
            DataNode action = DataNode.object();
            action.put("action", DataNode.of("newPack"));
            action.put("id", DataNode.of(folder));
            action.put("namespace", DataNode.of(namespace[0].trim().isEmpty() ? folder : namespace[0].trim()));
            action.put("title", DataNode.of(title[0].trim().isEmpty() ? folder : title[0].trim()));
            action.put("optional", DataNode.of(optional[0]));
            StudioClient.request(action, reply -> {
                String message = reply.getString("error", "");
                if (!message.isEmpty()) {
                    error.setValue(message);
                    return;
                }
                root().closePopup(dialog);
                editing = reply.getString("editing", editing);
                status("Made " + folder + ". It turns on with the reload that is running now");
                loadPacks();
            });
        }));
        root().openPopup(dialog, x() + 60, y() + 30);
        root().focus(idField);
    }

    private void uploadDialog() {
        Panel dialog = new Panel();
        dialog.layout(FlexLayout.column(4).align(Align.STRETCH));
        dialog.padding(Insets.of(6));
        dialog.width(Length.px(320));
        dialog.add(new Label("Upload into " + packTitles.getOrDefault(editing, "no pack")));
        String[] file = {""};
        String[] target = {""};
        dialog.add(new Button("Browse...").onPress(() -> {
            String picked = StudioUploads.pick();
            if (picked != null) {
                file[0] = picked;
                target[0] = StudioUploads.suggest(editing, picked);
            }
        }));
        dialog.add(new TextField().placeholder("File on this computer").bind(Property.of(() -> file[0], value -> file[0] = value)));
        dialog.add(new Label("Into the pack at").textColor("text_dim"));
        dialog.add(new TextField().placeholder("assets/namespace/textures/block/name.png").bind(Property.of(() -> target[0], value -> target[0] = value)));
        Label error = new Label("").textColor("error");
        error.wrap(true);
        dialog.add(error);
        dialog.add(new Button("Upload").onPress(() -> {
            String message = StudioUploads.send(editing, file[0].trim(), target[0].trim());
            if (message != null) {
                error.setValue(message);
                return;
            }
            root().closePopup(dialog);
            status("Uploading " + target[0].trim() + "...");
        }));
        root().openPopup(dialog, x() + 60, y() + 30);
    }

    void uploaded(String path, String error) {
        status(error.isEmpty() ? "Uploaded " + path + ". Players in the world get it now" : error);
    }

    // Keys and status

    @Override
    protected boolean key(int key, int modifiers) {
        if (!Keys.control(modifiers) || current == null) {
            return false;
        }
        if (key == Keys.S) {
            save();
            return true;
        }
        if (key == Keys.Z && !Keys.shift(modifiers)) {
            current.undo();
            return true;
        }
        if (key == Keys.Y || (key == Keys.Z && Keys.shift(modifiers))) {
            current.redo();
            return true;
        }
        return false;
    }

    @Override
    public void status(String text) {
        status.setValue(text);
    }

    private static List<String> strings(DataNode node) {
        List<String> list = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (DataNode element : node.elements()) {
                list.add(element.asString());
            }
        }
        return list;
    }
}
