package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.core.circuit.CircuitKinds;
import net.minecraft.sounds.SoundSource;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.graph.FollowField;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.thing.ModuleFields;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.bind.Property;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.ui.graph.GraphNodeType;
import xyz.volcanobay.empiric.core.ui.graph.GraphPalette;
import xyz.volcanobay.empiric.core.ui.graph.NodeContext;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Checkbox;
import xyz.volcanobay.empiric.core.ui.widget.Completion;
import xyz.volcanobay.empiric.core.ui.widget.Cycle;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.NumberField;
import xyz.volcanobay.empiric.core.ui.widget.TextField;
import xyz.volcanobay.empiric.studio.GraphSuggestions;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

final class BehaviorNodeBodies {

    private static final int FIELD_WIDTH = 112;
    private static final int SMALL_WIDTH = 72;
    private static final List<String> KINDS = List.of(CircuitKinds.NUMBER, CircuitKinds.BOOL, CircuitKinds.TEXT);
    private static final List<String> OPERATORS = List.of("=", "!=", "<", "<=", ">", ">=");
    private static final List<String> FIELD_OWNERS = List.of("self", "parent", "top");
    private static final List<String> HANDS = List.of("main", "off", "either");
    private static final List<String> RECIPIENTS = List.of("actor", "nearby", "viewers");
    private static final List<String> SOUND_SOURCES = soundSources();
    private static boolean applied;

    private BehaviorNodeBodies() {
    }

    static void apply() {
        if (applied) {
            return;
        }
        applied = true;
        GraphPalette palette = GraphBehaviors.palette();
        body(palette, "field_in", BehaviorNodeBodies::fieldInBody);
        body(palette, "set_field", context -> fieldBody(context, "field"));
        body(palette, "holding", BehaviorNodeBodies::holdingBody);
        body(palette, "message", BehaviorNodeBodies::messageBody);
        body(palette, "play_sound", BehaviorNodeBodies::soundBody);
        body(palette, "field_out", context -> fieldBody(context, "field"));
        body(palette, "block_property", BehaviorNodeBodies::propertyBody);
        body(palette, "event_in", context -> eventBody(context, "event"));
        body(palette, "event_out", context -> eventBody(context, "event"));
        body(palette, "constant", BehaviorNodeBodies::constantBody);
        body(palette, "compare", BehaviorNodeBodies::compareBody);
        body(palette, "map", BehaviorNodeBodies::mapBody);
        body(palette, "latch", BehaviorNodeBodies::initialBody);
        body(palette, "flip", BehaviorNodeBodies::initialBody);
        body(palette, "delay", BehaviorNodeBodies::delayBody);
    }

    private static void body(GraphPalette palette, String id, Function<NodeContext, Widget> body) {
        GraphNodeType type = palette.type(id);
        if (type != null) {
            type.body(body).width(FIELD_WIDTH + 8);
        }
    }

    private static Widget column() {
        return new Widget().layout(FlexLayout.column(2).align(Align.STRETCH));
    }

    private static Widget fieldBody(NodeContext context, String key) {
        TextField field = new TextField().placeholder("module.field");
        field.completer(registered(field, "field", "field_ref")).completeOnFocus(true);
        field.hint("A synced field of a thing module, as namespace:module.field");
        field.bind(context.text(key, ""));
        field.width(Length.px(FIELD_WIDTH));
        return field;
    }

    private static List<String> soundSources() {
        List<String> names = new ArrayList<>();
        for (SoundSource source : SoundSource.values()) {
            names.add(source.name().toLowerCase(Locale.ROOT));
        }
        return names;
    }

    private static Widget fieldInBody(NodeContext context) {
        Widget column = column();
        column.add(fieldBody(context, "field"));
        Cycle<String> owner = new Cycle<>(String.class, FIELD_OWNERS);
        owner.bind(context.text("of", "self"));
        owner.hint("Whose field to read, this thing's, its parent's or the top thing's. The graph only runs when this thing's own field changes");
        column.add(owner);
        return column;
    }

    private static Widget holdingBody(NodeContext context) {
        Widget column = column();
        TextField item = new TextField().placeholder("item or #tag");
        item.completer(registered(item, "item", "id_or_tag")).completeOnFocus(true);
        item.hint("An item id such as minecraft:stick, or a tag such as #c:tools");
        item.bind(context.text("item", ""));
        item.width(Length.px(FIELD_WIDTH));
        column.add(item);
        Cycle<String> hand = new Cycle<>(String.class, HANDS);
        hand.bind(context.text("hand", "main"));
        hand.hint("Which hand of the player is checked");
        column.add(hand);
        return column;
    }

    private static Widget messageBody(NodeContext context) {
        Widget column = column();
        TextField text = new TextField().placeholder("text");
        text.hint("The message. Write {module:id.field} to show the value of a field");
        text.bind(context.text("text", ""));
        text.width(Length.px(FIELD_WIDTH));
        column.add(text);
        Checkbox translate = new Checkbox("Translate");
        translate.bind(context.bool("translate", false));
        translate.hint("Treat the text as a translation key, without field values");
        column.add(translate);
        Cycle<String> to = new Cycle<>(String.class, RECIPIENTS);
        to.bind(context.text("to", "actor"));
        to.hint("Who gets the message, the player who started the run, players near the thing or players viewing it");
        column.add(to);
        NumberField radius = new NumberField().compact().range(0, 1024);
        radius.bind(context.number("radius", 8));
        radius.width(Length.px(SMALL_WIDTH));
        radius.hint("How far from the thing players are for nearby, in blocks");
        column.add(radius);
        Checkbox overlay = new Checkbox("Action bar");
        overlay.bind(context.bool("overlay", true));
        overlay.hint("Show the message above the hotbar instead of in chat");
        column.add(overlay);
        return column;
    }

    private static Widget soundBody(NodeContext context) {
        Widget column = column();
        TextField sound = new TextField().placeholder("sound");
        sound.completer(registered(sound, "sound", "")).completeOnFocus(true);
        sound.hint("A sound event id, such as minecraft:block.note_block.bell");
        sound.bind(context.text("sound", ""));
        sound.width(Length.px(FIELD_WIDTH));
        column.add(sound);
        Cycle<String> source = new Cycle<>(String.class, SOUND_SOURCES);
        source.bind(context.text("source", "blocks"));
        source.hint("The sound category, which sets the volume slider that applies");
        column.add(source);
        return column;
    }

    private static Widget propertyBody(NodeContext context) {
        TextField property = new TextField().placeholder("property");
        property.hint("The block state property to set, such as lit");
        property.bind(context.text("property", ""));
        property.width(Length.px(FIELD_WIDTH));
        return property;
    }

    private static Widget eventBody(NodeContext context, String key) {
        TextField field = new TextField().placeholder("event");
        field.completer(registered(field, "event", "graph_event")).completeOnFocus(true);
        field.hint(String.join(", ", GraphBehaviors.EVENTS) + ", control:<id>, action:<id> or an event of an event_out node");
        field.bind(context.text(key, ""));
        field.width(Length.px(FIELD_WIDTH));
        return field;
    }

    private static Widget constantBody(NodeContext context) {
        Widget column = column();
        Cycle<String> type = new Cycle<>(String.class, KINDS);
        type.bind(context.text("type", CircuitKinds.NUMBER));
        type.hint("What kind of value this is");
        column.add(type);
        Widget holder = column();
        column.add(holder);
        String[] shown = {null};
        column.watch(() -> context.text("type", CircuitKinds.NUMBER).get(), kind -> valueFor(holder, context, kind, shown));
        valueFor(holder, context, context.text("type", CircuitKinds.NUMBER).get(), shown);
        return column;
    }

    private static void valueFor(Widget holder, NodeContext context, String kind, String[] shown) {
        if (kind.equals(shown[0])) {
            return;
        }
        shown[0] = kind;
        holder.clear();
        switch (kind) {
            case CircuitKinds.BOOL -> {
                Checkbox box = new Checkbox("On");
                box.bind(context.bool("value", false));
                holder.add(box);
            }
            case CircuitKinds.TEXT -> {
                TextField text = new TextField().placeholder("text");
                text.bind(context.text("value", ""));
                text.width(Length.px(FIELD_WIDTH));
                holder.add(text);
            }
            default -> {
                NumberField number = new NumberField().compact();
                number.bind(context.number("value", 0));
                number.width(Length.px(FIELD_WIDTH));
                holder.add(number);
            }
        }
    }

    private static Widget compareBody(NodeContext context) {
        Cycle<String> operator = new Cycle<>(String.class, OPERATORS);
        operator.bind(context.text("op", "="));
        operator.hint("How a and b are compared. Text only works with = and !=");
        return operator;
    }

    private static Widget mapBody(NodeContext context) {
        Widget column = column();
        Widget rows = column();
        column.add(rows);
        String[] shown = {null};
        column.watch(() -> caseKeys(context), keys -> rebuildCases(rows, context, shown));
        rebuildCases(rows, context, shown);
        Widget add = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
        TextField key = new TextField().placeholder("value");
        key.width(Length.px(SMALL_WIDTH));
        key.hint("A value that can come in, as text, such as true");
        TextField result = new TextField().placeholder("gives");
        result.width(Length.px(SMALL_WIDTH));
        result.hint("What comes out for that value");
        add.add(key);
        add.add(result);
        add.add(new Button("+", () -> {
            String name = key.text();
            if (!name.isBlank()) {
                context.text(FollowField.CASE + name.trim(), "").set(result.text());
                key.setText("");
                result.setText("");
            }
        }));
        column.add(add);
        TextField fallback = new TextField().placeholder("default");
        fallback.bind(context.text(FollowField.DEFAULT, ""));
        fallback.width(Length.px(FIELD_WIDTH));
        fallback.hint("What comes out for a value with no row above, and when nothing comes in");
        column.add(fallback);
        return column;
    }

    private static String caseKeys(NodeContext context) {
        CircuitNode node = context.node();
        if (node == null) {
            return "";
        }
        return String.join("\n", node.values.keySet().stream().filter(key -> key.startsWith(FollowField.CASE)).sorted().toList());
    }

    private static void rebuildCases(Widget rows, NodeContext context, String[] shown) {
        String keys = caseKeys(context);
        if (keys.equals(shown[0])) {
            return;
        }
        shown[0] = keys;
        rows.clear();
        if (keys.isEmpty()) {
            return;
        }
        for (String setting : keys.split("\n")) {
            Widget row = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
            Label name = new Label(setting.substring(FollowField.CASE.length())).textColor("text_dim");
            name.width(Length.px(SMALL_WIDTH / 2));
            row.add(name);
            TextField result = new TextField().placeholder("gives");
            result.bind(context.text(setting, ""));
            result.width(Length.px(SMALL_WIDTH));
            row.add(result);
            row.add(new Button("x", () -> {
                CircuitNode node = context.node();
                if (node != null) {
                    node.values.remove(setting);
                    Property<String> fallback = context.text(FollowField.DEFAULT, "");
                    fallback.set(fallback.get());
                }
            }));
            rows.add(row);
        }
    }

    private static Widget initialBody(NodeContext context) {
        Checkbox box = new Checkbox("Starts on");
        box.bind(context.bool("initial", false));
        box.hint("The output before anything has set it");
        return box;
    }

    private static Widget delayBody(NodeContext context) {
        Widget row = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
        NumberField ticks = new NumberField().integer(true).compact().range(0, 72000);
        ticks.bind(context.number("ticks", 1));
        ticks.width(Length.px(SMALL_WIDTH));
        ticks.hint("How many ticks the pulse waits, 20 to a second");
        row.add(ticks);
        row.add(new Label("ticks").textColor("text_dim"));
        return row;
    }

    private static Completion.Completer registered(TextField field, String key, String format) {
        return (text, cursor) -> {
            StudioContext context = BehaviorGraphEditor.contextOf(field);
            Completion.Completer completer = context == null ? null : context.completer(List.of(key), new Schema.Text(format));
            return completer == null ? List.of() : completer.complete(text, cursor);
        };
    }

    static Completion.Completer events(StudioContext context) {
        return (text, cursor) -> {
            StudioDocument document = context.current();
            DataNode effective = document == null ? null : document.effective();
            DataNode modules = effective != null && effective.isObject() ? effective.get("modules") : null;
            List<String> names = GraphSuggestions.events(modules, BehaviorGraphStudio.graphOf(document));
            int end = Math.max(0, Math.min(cursor, text.length()));
            String query = text.substring(Completion.tokenStart(text, end), end);
            return Completion.match(query, names, name -> name, Completion.Suggestion::of);
        };
    }
}
