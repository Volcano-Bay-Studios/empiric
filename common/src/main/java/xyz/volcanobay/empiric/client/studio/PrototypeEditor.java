package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataInheritance;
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
import xyz.volcanobay.empiric.core.ui.widget.Image;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.SchemaForm;
import xyz.volcanobay.empiric.core.ui.widget.Section;
import xyz.volcanobay.empiric.core.ui.widget.TextField;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Studio's editor for prototypes. The top names the prototype, whether it is abstract, and the parents it inherits from.
 * Below come what it applies to and its modules, each module added from a searchable list and shown with every field.
 * Values a parent or the module's defaults give show dimmed until changed, and the reset button takes a value back.
 * Removing a module a parent added keeps it removed with {@code null}, and it can be restored.
 */
final class PrototypeEditor {

    private static final List<String> TARGETS = List.of("blocks", "entities", "block_entities", "priority");
    private static final Set<String> OWN = Set.of(DataInheritance.PARENT, DataInheritance.ABSTRACT, "modules", "host");
    private static final List<String> KINDS = List.of("block", "item", "entity", "part");

    private PrototypeEditor() {
    }

    static Widget create(StudioDocument document, StudioContext view) {
        if (document.schema() == null) {
            return new Label("Loading the form...").textColor("text_dim");
        }
        SchemaForm form = view.form(document, document.schema(), null);
        form.rootBuilder((built, root) -> build(built, root, document, view));
        return form;
    }

    private static void build(SchemaForm form, Schema.Obj root, StudioDocument document, StudioContext view) {
        form.add(header(form, document, view));
        Schema.Field hostField = root.field("host");
        if (hostField != null && form.document().resolve(hostField.schema()) instanceof Schema.Obj host) {
            form.add(host(form, document, host));
        }

        Section targets = new Section("Applies to").icon("icon.host");
        targets.hint("What gets this prototype. Ids, or #tags, of blocks, entities and block entities");
        for (String key : TARGETS) {
            Schema.Field field = root.field(key);
            if (field != null) {
                targets.add(form.field(List.of(key), key, field.doc(), field.schema()));
            }
        }
        form.add(targets);

        form.add(keyed(form, document, view, root, "modules", "Modules", "module"));

        Section more = new Section("More").icon("icon.file");
        more.open(false);
        boolean any = false;
        for (Schema.Field field : root.fields()) {
            if (!TARGETS.contains(field.id()) && !OWN.contains(field.id())) {
                more.add(form.field(List.of(field.id()), field.id(), field.doc(), field.schema()));
                any = true;
            }
        }
        if (any) {
            form.add(more);
        }
    }

    private static Widget header(SchemaForm form, StudioDocument document, StudioContext view) {
        Widget header = new Widget().layout(FlexLayout.column(4).align(Align.STRETCH));
        header.padding(Insets.of(0, 2));
        Widget title = new Widget().layout(FlexLayout.row(6).align(Align.CENTER));
        title.add(new Image(view.theme().sprite("icon.prototype")).size(Length.px(12), Length.px(12)));
        title.add(new Label(document.id()).width(Length.FILL));
        Checkbox isAbstract = new Checkbox("Abstract");
        isAbstract.hint("An abstract prototype is only a parent for others and doesn't apply to anything itself");
        isAbstract.bind(new Property<>() {
            @Override
            public Boolean get() {
                return DataInheritance.isAbstract(document.content());
            }

            @Override
            public void set(Boolean value) {
                document.set(List.of(DataInheritance.ABSTRACT), value ? DataNode.of(true) : null);
            }

            @Override
            public boolean writable() {
                return document.writable();
            }
        });
        title.add(isAbstract);
        header.add(title);

        List<String> parents = document.parents();
        Widget parentRow = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
        Label label = new Label("Inherits from").textColor("text_dim").width(Length.px(120));
        label.hint("Parents give this prototype their targets, modules and values. Later parents win, and this file wins over all");
        parentRow.add(label);
        for (String parent : parents) {
            Widget chip = new Chip();
            chip.layout(FlexLayout.row(2).align(Align.CENTER));
            chip.padding(Insets.of(4, 1));
            chip.add(new Label(parent));
            if (document.writable()) {
                chip.add(Button.tool("icon.close", "Stop inheriting from " + parent, () -> {
                    List<String> next = new ArrayList<>(document.parents());
                    next.remove(parent);
                    setParents(document, next);
                }));
            }
            parentRow.add(chip);
        }
        if (parents.isEmpty()) {
            parentRow.add(new Label("nothing").textColor("text_dim"));
        }
        parentRow.add(new Widget().width(Length.FILL));
        if (document.writable()) {
            Schema.Ref prototypes = new Schema.Ref(document.type());
            TextField add = new TextField().placeholder("Add a parent...");
            add.completer(view.completer(List.of(DataInheritance.PARENT), prototypes)).completeOnFocus(true);
            onPick(add, value -> {
                List<String> known = view.options(prototypes);
                if (!known.contains(value) || value.equals(document.id())) {
                    return false;
                }
                List<String> next = new ArrayList<>(document.parents());
                if (!next.contains(value)) {
                    next.add(value);
                    setParents(document, next);
                }
                return true;
            });
            add.width(Length.px(170));
            parentRow.add(add);
        }
        header.add(parentRow);
        return header;
    }

    private static void onPick(TextField field, Predicate<String> pick) {
        Consumer<String> handler = value -> {
            if (pick.test(value)) {
                field.setText("");
            }
        };
        field.onSubmit(handler);
        field.onAccept(handler);
    }

    private static final class Chip extends Widget {

        @Override
        protected void draw(UiCanvas canvas, float partialTick) {
            canvas.fill(0, 0, width(), height(), color("badge"));
        }
    }

    private static void setParents(StudioDocument document, List<String> names) {
        DataNode value = null;
        if (names.size() == 1) {
            value = DataNode.of(names.getFirst());
        } else if (names.size() > 1) {
            value = DataNode.array();
            for (String name : names) {
                value.add(DataNode.of(name));
            }
        }
        document.set(List.of(DataInheritance.PARENT), value);
    }

    /**
     * Modules: a folding card for each, with a way to remove or restore them, and a search to add more.
     */
    private static Widget keyed(SchemaForm form, StudioDocument document, StudioContext view, Schema.Obj root, String key, String title, String noun) {
        Schema.Field field = root.field(key);
        Schema.Obj known = field != null && form.document().resolve(field.schema()) instanceof Schema.Obj object ? object : new Schema.Obj(title, List.of());
        DataNode shown = form.effective(List.of(key));
        Map<String, DataNode> present = new LinkedHashMap<>();
        if (shown != null && shown.isObject()) {
            shown.entries().forEach((id, value) -> {
                if (!value.isNull()) {
                    present.put(id, value);
                }
            });
        }
        Section section = new Section(title).icon("icon." + noun).note(present.isEmpty() ? "none" : String.valueOf(present.size()));
        section.hint(field == null ? null : field.doc());
        DataNode inherited = document.inherited() == null ? null : document.inherited().get(key);
        DataNode own = document.content().isObject() ? document.content().get(key) : null;
        if (document.writable()) {
            List<String> addable = new ArrayList<>();
            for (Schema.Field option : known.fields()) {
                if (!present.containsKey(option.id())) {
                    addable.add(option.id());
                }
            }
            if (!addable.isEmpty()) {
                TextField add = new TextField().placeholder("Add a " + noun + "...");
                add.completer(Completion.of(() -> addable)).completeOnFocus(true);
                add.hint("Type to search, then pick a " + noun + " to add");
                onPick(add, value -> {
                    if (!addable.contains(value)) {
                        return false;
                    }
                    document.set(List.of(key, value), DataNode.object());
                    return true;
                });
                add.width(Length.FILL);
                section.add(add);
            }
        }
        for (String id : present.keySet()) {
            boolean fromParent = inherited != null && inherited.isObject() && inherited.get(id) != null;
            boolean setHere = own != null && own.isObject() && own.get(id) != null;
            Schema.Field knownField = known.field(id);
            Schema schema = knownField == null ? Schema.RAW : form.document().resolve(knownField.schema());
            if (schema instanceof Schema.Nullable nullable) {
                schema = form.document().resolve(nullable.inner());
            }
            Section card = new Section(id).icon("icon." + noun);
            if (knownField == null) {
                card.note("unknown " + noun);
            } else if (fromParent) {
                card.note(setHere ? "changed from parent" : "from parent");
            }
            if (knownField != null && !knownField.doc().isEmpty()) {
                card.hint(knownField.doc());
            }
            if (document.writable()) {
                card.action(Button.tool("icon.delete", fromParent ? "Remove the " + noun + " the parent adds" : "Remove this " + noun,
                        () -> document.remove(List.of(key, id))));
            }
            List<String> path = List.of(key, id);
            Widget custom = form.source().custom(path, schema, form);
            if (custom != null) {
                card.add(custom);
            } else if (schema instanceof Schema.Obj object) {
                if (object.fields().isEmpty() && object.extra() == null) {
                    card.add(new Label("No settings").textColor("text_dim"));
                } else {
                    form.fields(card.body(), path, object);
                }
            } else if (schema instanceof Schema.RefOr refOr) {
                form.refOrBody(card.body(), path, refOr);
            } else {
                card.add(form.field(path, id, knownField == null ? "" : knownField.doc(), schema));
            }
            if (id.equals(ModelStates.CONFIG_MODULE) && document.writable()) {
                card.add(FollowFieldStudio.create(document, view));
            }
            card.body().padding(new Insets(8, 2, 0, 4));
            section.add(card);
        }
        if (own != null && own.isObject()) {
            for (Map.Entry<String, DataNode> entry : own.entries().entrySet()) {
                if (entry.getValue().isNull()) {
                    Widget row = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
                    row.add(new Label(entry.getKey()).textColor("text_dim"));
                    row.add(new Label("removed from the parent's").textColor("text_dim").width(Length.FILL));
                    if (document.writable()) {
                        row.add(Button.tool("icon.revert", "Restore the parent's " + noun, () -> document.set(List.of(key, entry.getKey()), null)));
                    }
                    section.add(row);
                }
            }
        }
        return section;
    }

    /**
     * What the prototype becomes in the game. A toggle per kind adds or removes its section, which then shows its fields.
     */
    private static Widget host(SchemaForm form, StudioDocument document, Schema.Obj host) {
        Section section = new Section("Host").icon("icon.host");
        section.hint(host.doc());
        DataNode shown = form.effective(List.of("host"));
        List<String> present = new ArrayList<>();
        for (String kind : KINDS) {
            DataNode value = shown != null && shown.isObject() ? shown.get(kind) : null;
            if (value != null && !value.isNull()) {
                present.add(kind);
            }
        }
        section.note(present.isEmpty() ? "content only" : String.join(", ", present));
        Widget toggles = new Widget().layout(FlexLayout.row(10).align(Align.CENTER));
        toggles.add(new Label("Is a").textColor("text_dim"));
        DataNode inherited = document.inherited() == null ? null : document.inherited().get("host");
        for (String kind : KINDS) {
            Schema.Field field = host.field(kind);
            if (field == null) {
                continue;
            }
            Checkbox toggle = new Checkbox(SchemaForm.pretty(kind));
            toggle.hint(field.doc());
            boolean on = present.contains(kind);
            boolean fromParent = inherited != null && inherited.isObject() && inherited.get(kind) != null && !inherited.get(kind).isNull();
            toggle.setValue(on);
            toggle.onChange(value -> {
                if (value == on) {
                    return;
                }
                if (value) {
                    document.set(List.of("host", kind), DataNode.object());
                } else {
                    document.set(List.of("host", kind), fromParent ? DataNode.NULL : null);
                }
            });
            boolean holdable = present.contains("block") || present.contains("entity") || present.contains("part");
            toggle.enabled(document.writable() && (!kind.equals("item") || holdable || on));
            if (kind.equals("item") && !holdable) {
                toggle.hint("An item needs a block, entity or part to place");
            }
            toggles.add(toggle);
        }
        section.add(toggles);
        for (String kind : present) {
            Schema.Field field = host.field(kind);
            if (field == null) {
                continue;
            }
            Schema schema = form.document().resolve(field.schema());
            if (schema instanceof Schema.Nullable nullable) {
                schema = form.document().resolve(nullable.inner());
            }
            if (!(schema instanceof Schema.Obj object)) {
                continue;
            }
            Section card = new Section(SchemaForm.pretty(kind)).icon(kindIcon(kind));
            form.fields(card.body(), List.of("host", kind), object);
            card.body().padding(new Insets(8, 2, 0, 4));
            section.add(card);
        }
        Schema.Field register = host.field("register");
        if (register != null && !present.isEmpty()) {
            section.add(form.field(List.of("host", "register"), "register", register.doc(), register.schema()));
        }
        return section;
    }

    private static String kindIcon(String kind) {
        return switch (kind) {
            case "block" -> "icon.prototype";
            case "item" -> "icon.loot";
            case "part" -> "icon.part";
            default -> "icon.module";
        };
    }
}
