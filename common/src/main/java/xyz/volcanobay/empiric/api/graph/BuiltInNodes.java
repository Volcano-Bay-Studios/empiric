package xyz.volcanobay.empiric.api.graph;

import xyz.volcanobay.empiric.core.circuit.CircuitKinds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.thing.BlockThingRoot;
import xyz.volcanobay.empiric.api.thing.EntityThingRoot;
import xyz.volcanobay.empiric.api.thing.FieldRef;
import xyz.volcanobay.empiric.api.thing.HandRoot;
import xyz.volcanobay.empiric.api.thing.ModuleFields;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingRoot;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.circuit.CircuitNodes;
import xyz.volcanobay.empiric.core.ui.graph.GraphNodeType;
import xyz.volcanobay.empiric.core.ui.graph.GraphPalette;
import xyz.volcanobay.empiric.core.circuit.CircuitPort;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BuiltInNodes {

    private static final String SOURCES = "Sources";
    private static final String LOGIC = "Logic";
    private static final String STATE = "State";
    private static final String SINKS = "Sinks";
    private static final String EFFECTS = "Effects";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");

    private static final String CALLS = "Calls";

    private BuiltInNodes() {
    }

    static void register(GraphPalette palette) {
        GraphNodeType.ANCHOR.node().evaluator((GraphEvaluator) run -> run.output("out", run.input("in")));
        add(palette, GraphNodeType.of("field_in").title("Field in").label(node -> shortField(node.text("field", ""))).category(SOURCES).description("The value of a module field on the thing, which runs the graph when it changes. The setting of is self, parent or top, and reading another thing's field doesn't run the graph when it changes")
                .output("value", CircuitPort.ANY), new FieldNode(false));
        add(palette, GraphNodeType.of("context").title("Context").category(SOURCES).description("Where the thing is and who started the run")
                .output("root", CircuitKinds.TEXT).output("slot", CircuitKinds.TEXT).output("parent", CircuitKinds.TEXT).output("top", CircuitKinds.TEXT)
                .output("power", CircuitKinds.NUMBER).output("has_actor", CircuitKinds.BOOL).output("held", CircuitKinds.TEXT).output("sneaking", CircuitKinds.BOOL), new Context());
        add(palette, GraphNodeType.of("holding").title("Holding").label(node -> node.text("item", "")).category(SOURCES).description("Whether the player who started the run holds the item or tag in the setting item, such as minecraft:stick or #c:tools. The setting hand is main, off or either")
                .output("out", CircuitKinds.BOOL), new Holding());
        add(palette, GraphNodeType.of("event_in").title("Event in").label(node -> node.text("event", "")).category(SOURCES).description("Pulses when the named event fires on the thing, such as " + String.join(", ", GraphBehaviors.EVENTS) + ", action:<id> or control:<id>")
                .output("fired", CircuitKinds.PULSE).output("data", CircuitKinds.RECORD), new EventIn());
        add(palette, GraphNodeType.of("constant").title("Constant").label(node -> node.text("value", "")).category(SOURCES).description("A fixed number, bool or text")
                .output("out", CircuitPort.ANY), new Constant());

        add(palette, GraphNodeType.of("compare").title("Compare").label(node -> node.text("op", "=")).category(LOGIC).description("Compares a and b with the setting op, as numbers or as text for = and !=")
                .input("a", CircuitPort.ANY).input("b", CircuitPort.ANY).output("out", CircuitKinds.BOOL), new Compare());
        add(palette, GraphNodeType.of("select").title("Select").category(LOGIC).description("Gives then when cond is true, otherwise else")
                .input("cond", CircuitKinds.BOOL).input("then", CircuitPort.ANY).input("else", CircuitPort.ANY).output("out", CircuitPort.ANY),
                run -> run.output("out", run.bool("cond") ? run.input("then") : run.input("else")));
        add(palette, GraphNodeType.of("map").title("Map").label(BuiltInNodes::mapLabel).category(LOGIC).description("Gives the text set for the value that comes in, or the default for a value with none. Use it to turn a value into a name, such as the state of a model")
                .input("in", CircuitPort.ANY).output("out", CircuitPort.ANY), new MapNode());

        add(palette, GraphNodeType.of("latch").title("Latch").category(STATE).description("On after set, off after reset. Reset wins")
                .input("set", CircuitKinds.PULSE).input("reset", CircuitKinds.PULSE).output("out", CircuitKinds.BOOL), new Latch());
        add(palette, GraphNodeType.of("flip").title("Flip").category(STATE).description("Switches between on and off on each toggle pulse")
                .input("toggle", CircuitKinds.PULSE).output("out", CircuitKinds.BOOL), new Flip());
        add(palette, GraphNodeType.of("delay").title("Delay").label(node -> node.text("ticks", "1") + "t").category(STATE).description("Pulses out the setting ticks ticks after a pulse comes in")
                .input("in", CircuitKinds.PULSE).output("out", CircuitKinds.PULSE), new Delay());
        add(palette, GraphNodeType.of("on_change").title("On change").category(STATE).description("Pulses when the input differs from last time")
                .input("in", CircuitPort.ANY).output("out", CircuitKinds.PULSE), new OnChange());

        add(palette, GraphNodeType.of("field_out").title("Field out").label(node -> shortField(node.text("field", ""))).category(SINKS).description("Sets a module field on the thing")
                .input("in", CircuitPort.ANY), new FieldNode(true));
        add(palette, GraphNodeType.of("set_field").title("Set field").label(node -> shortField(node.text("field", ""))).category(SINKS).description("Sets a module field on the thing to value when a pulse comes in on when")
                .input("when", CircuitKinds.PULSE).input("value", CircuitPort.ANY), new SetField());
        add(palette, GraphNodeType.of("block_property").title("Block property").label(node -> node.text("property", "")).category(SINKS).description("Sets the block state property in the setting property, such as lit, of the block that a block thing sits in, to the value that comes in. It only runs on the server")
                .input("in", CircuitPort.ANY), new BlockProperty());
        add(palette, GraphNodeType.of("event_out").title("Event out").label(node -> node.text("event", "")).category(SINKS).description("Fires the named event on the thing when a pulse comes in")
                .input("in", CircuitKinds.PULSE), new EventOut());

        palette.add(GraphNodeType.of(CircuitNodes.branch()).title("Branch").category(LOGIC).description("Pulses true or false on a pulse in, by condition"));
        palette.add(GraphNodeType.of(CircuitNodes.inputs()).title("Inputs").category(CALLS).description("Where a behavior file's inputs arrive when a call node runs it. The setting ports lists them as name:kind, such as in:pulse,at:frame"));
        palette.add(GraphNodeType.of(CircuitNodes.outputs()).title("Outputs").category(CALLS).description("Where a behavior file's results leave to the call node that ran it, with the same ports setting as inputs"));
        palette.add(GraphNodeType.of(CircuitNodes.call(GraphBehaviors.FILES_LIBRARY)).title("Call").label(node -> node.text("circuit", "")).category(CALLS).description("Runs the behavior file in the setting circuit. Its ports are that file's inputs and outputs"));
        palette.add(GraphNodeType.of(CircuitNodes.record()).title("Record").label(node -> node.text("type", "")).category(CALLS).description("Builds a record of the setting type from the fields in the setting ports"));
        palette.add(GraphNodeType.of(CircuitNodes.get()).title("Get").label(node -> node.text("field", "")).category(CALLS).description("Reads the setting field from a record"));

        add(palette, GraphNodeType.of("message").title("Message").label(node -> node.text("text", "")).category(EFFECTS).description("Shows the text to players when a pulse comes in. Use {module:id.field} for the value of a field. The setting to is actor, nearby or viewers")
                .input("in", CircuitKinds.PULSE), new Message());
        add(palette, GraphNodeType.of("play_sound").title("Play sound").label(node -> node.text("sound", "")).category(EFFECTS).description("Plays the sound event in the setting sound at the thing when a pulse comes in. The setting source is a sound category such as blocks")
                .input("in", CircuitKinds.PULSE).input("volume", CircuitKinds.NUMBER).input("pitch", CircuitKinds.NUMBER), new PlaySound());
        add(palette, GraphNodeType.of("light").title("Light").category(EFFECTS).description("A point light at a frame or vector, or at the thing. It shows while on is true, and for lifetime ticks after each pulse in, so a flash is a light with a short lifetime. The color is hex text or a vector from 0 to 1. Only clients draw it, and it follows at every frame")
                .input("in", CircuitKinds.PULSE).input("on", CircuitKinds.BOOL).input("at", CircuitPort.ANY).input("color", CircuitPort.ANY)
                .input("brightness", CircuitKinds.NUMBER).input("radius", CircuitKinds.NUMBER).input("lifetime", CircuitKinds.NUMBER)
                .output("then", CircuitKinds.PULSE), new LightNode());
    }

    private static String mapLabel(CircuitNode node) {
        String fallback = node.text(FollowField.DEFAULT, "");
        return fallback.length() > 10 || fallback.isBlank() ? null : "-> " + fallback;
    }

    private static String shortField(String field) {
        int colon = field.indexOf(':');
        return field.length() > 16 && colon >= 0 ? field.substring(colon + 1) : field;
    }

    private static void add(GraphPalette palette, GraphNodeType type, GraphEvaluator evaluator) {
        palette.add(type);
        type.node().evaluator(evaluator);
    }

    private static @Nullable String eventName(CircuitNode node, List<String> problems) {
        String event = node.text("event", "");
        if (event.isBlank()) {
            problems.add("the setting event is empty");
            return null;
        }
        return event;
    }

    private static @Nullable FieldRef parseField(CircuitNode node, List<String> problems) {
        FieldRef ref = FieldRef.parse(node.text("field", ""));
        if (ref == null) {
            problems.add("the setting field has to look like module:id.field, not '" + node.text("field", "") + "'");
            return null;
        }
        String problem = ref.problem();
        if (problem != null) {
            problems.add("the field " + ref + " can't be used, " + problem);
            return null;
        }
        return ref;
    }

    private record FieldTarget(FieldRef ref, String of) {
    }

    private static final class FieldNode implements GraphEvaluator {

        private final boolean out;

        private FieldNode(boolean out) {
            this.out = out;
        }

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            FieldRef ref = parseField(node, problems);
            if (ref == null) {
                return null;
            }
            String of = out ? "self" : node.text("of", "self");
            if (!of.equals("self") && !of.equals("parent") && !of.equals("top")) {
                problems.add("the setting of has to be self, parent or top, not '" + of + "'");
                return null;
            }
            return new FieldTarget(ref, of);
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            FieldTarget target = (FieldTarget) run.prepared();
            if (target == null) {
                return;
            }
            FieldRef ref = target.ref();
            if (out) {
                Object value = run.isActive() ? run.input("in") : null;
                if (value != null) {
                    Thing thing = run.thing();
                    run.later(() -> ref.write(thing, value));
                }
            } else {
                Thing source = switch (target.of()) {
                    case "parent" -> run.thing().parent();
                    case "top" -> run.thing().top();
                    default -> run.thing();
                };
                Object value = source == null ? null : ref.read(source);
                if (value != null) {
                    run.output("value", value);
                }
            }
        }

        @Override
        public @Nullable FieldRef watchedField(@Nullable Object prepared) {
            FieldTarget target = (FieldTarget) prepared;
            return out || target == null || !target.of().equals("self") ? null : target.ref();
        }
    }

    private static final class SetField implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            return parseField(node, problems);
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            FieldRef ref = (FieldRef) run.prepared();
            if (ref == null || !run.isActive() || !run.pulsed("when")) {
                return;
            }
            Object value = run.input("value");
            if (value != null) {
                Thing thing = run.thing();
                run.later(() -> ref.write(thing, value));
            }
        }
    }

    private static final class BlockProperty implements GraphEvaluator {

        private static final Set<String> WARNED = new HashSet<>();

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            String name = node.text("property", "").trim();
            if (name.isEmpty()) {
                problems.add("the setting property is empty");
                return null;
            }
            return name;
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            String name = (String) run.prepared();
            Object value = name == null || !run.isServer() || !run.isActive() ? null : run.input("in");
            if (value == null || !(run.thing().root() instanceof BlockThingRoot block) || !(block.level() instanceof ServerLevel level)) {
                return;
            }
            BlockState state = level.getBlockState(block.pos());
            Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
            if (property == null) {
                if (WARNED.add(name)) {
                    Empiric.LOGGER.warn("A block_property node sets {}, which the block {} has no property of", name, state.getBlock());
                }
                return;
            }
            BlockState changed = withValue(state, property, value);
            if (changed != state) {
                run.later(() -> level.setBlock(block.pos(), changed, 3));
            }
        }

        @Override
        public boolean mainThread() {
            return true;
        }

        @SuppressWarnings("unchecked")
        private static <T extends Comparable<T>> BlockState withValue(BlockState state, Property<T> property, Object value) {
            T parsed;
            if (property instanceof BooleanProperty) {
                parsed = (T) (Object) (value instanceof Number number ? number.doubleValue() != 0 : Boolean.parseBoolean(String.valueOf(value)));
            } else if (property instanceof IntegerProperty) {
                parsed = (T) (Object) (value instanceof Number number ? number.intValue() : value instanceof Boolean flag ? (flag ? 1 : 0) : null);
            } else {
                parsed = property.getValue(String.valueOf(value)).orElse(null);
            }
            return parsed == null || !property.getPossibleValues().contains(parsed) ? state : state.setValue(property, parsed);
        }
    }

    private static final class Context implements GraphEvaluator {

        @Override
        public void evaluate(GraphNodeRun run) {
            Thing thing = run.thing();
            ThingRoot root = thing.root();
            String kind;
            if (root == null) {
                kind = "none";
            } else if (root instanceof BlockThingRoot) {
                kind = "block";
            } else if (root instanceof EntityThingRoot) {
                kind = "entity";
            } else if (root instanceof HandRoot) {
                kind = "hand";
            } else {
                kind = "other";
            }
            run.output("root", kind);
            run.output("slot", thing.slot() == null ? "" : thing.slot());
            run.output("parent", thing.parent() == null ? "" : thing.parent().type().id().toString());
            run.output("top", thing.top().type().id().toString());
            double power = 0;
            if (root instanceof BlockThingRoot block && block.level() != null) {
                power = block.level().getBestNeighborSignal(block.pos());
            }
            run.output("power", power);
            Player actor = run.actor();
            run.output("has_actor", actor != null);
            String held = "";
            if (actor != null && !actor.getMainHandItem().isEmpty()) {
                held = BuiltInRegistries.ITEM.getKey(actor.getMainHandItem().getItem()).toString();
            }
            run.output("held", held);
            run.output("sneaking", actor != null && actor.isShiftKeyDown());
        }

        @Override
        public boolean mainThread() {
            return true;
        }
    }

    private record Held(ResourceLocation id, boolean tag, @Nullable InteractionHand hand, boolean either) {

        boolean matches(Player actor) {
            if (either) {
                return matches(actor.getMainHandItem()) || matches(actor.getOffhandItem());
            }
            return matches(actor.getItemInHand(hand));
        }

        private boolean matches(ItemStack stack) {
            if (stack.isEmpty()) {
                return false;
            }
            if (tag) {
                return stack.is(TagKey.create(Registries.ITEM, id));
            }
            return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
        }
    }

    private static final class Holding implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            String text = node.text("item", "").trim();
            if (text.isEmpty()) {
                problems.add("the setting item is empty");
                return null;
            }
            boolean tag = text.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? text.substring(1) : text);
            if (id == null) {
                problems.add("the setting item has to be an item id or a #tag, not '" + text + "'");
                return null;
            }
            String hand = node.text("hand", "main");
            return switch (hand) {
                case "main" -> new Held(id, tag, InteractionHand.MAIN_HAND, false);
                case "off" -> new Held(id, tag, InteractionHand.OFF_HAND, false);
                case "either" -> new Held(id, tag, null, true);
                default -> {
                    problems.add("the setting hand has to be main, off or either, not '" + hand + "'");
                    yield null;
                }
            };
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            Held held = (Held) run.prepared();
            Player actor = run.actor();
            run.output("out", held != null && actor != null && held.matches(actor));
        }
    }

    private static final class EventIn implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            return eventName(node, problems);
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            if (run.isActive() && run.prepared() != null && run.prepared().equals(run.event())) {
                run.pulse("fired");
                run.output("data", run.eventData());
            }
        }

        @Override
        public @Nullable String watchedEvent(@Nullable Object prepared) {
            return (String) prepared;
        }
    }

    private static final class EventOut implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            return eventName(node, problems);
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            if (run.isActive() && run.prepared() != null && run.pulsed("in")) {
                run.fire((String) run.prepared());
            }
        }
    }

    private static final class Constant implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            String type = node.text("type", CircuitKinds.NUMBER);
            String value = node.text("value", "");
            switch (type) {
                case CircuitKinds.BOOL:
                    return Boolean.parseBoolean(value);
                case CircuitKinds.TEXT:
                    return value;
                case CircuitKinds.NUMBER:
                    try {
                        return value.isEmpty() ? 0.0 : Double.parseDouble(value);
                    } catch (NumberFormatException e) {
                        problems.add("the value '" + value + "' isn't a number");
                        return null;
                    }
                default:
                    problems.add("the setting type has to be number, bool or text, not '" + type + "'");
                    return null;
            }
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            if (run.prepared() != null) {
                run.output("out", run.prepared());
            }
        }
    }

    private static final class Compare implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            String op = switch (node.text("op", "=")) {
                case "=", "==" -> "=";
                case "!=", "≠" -> "!=";
                case "<" -> "<";
                case "<=", "≤" -> "<=";
                case ">" -> ">";
                case ">=", "≥" -> ">=";
                default -> null;
            };
            if (op == null) {
                problems.add("the setting op has to be one of = != < <= > >=, not '" + node.text("op", "") + "'");
            }
            return op;
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            String op = (String) run.prepared();
            if (op == null) {
                return;
            }
            Object a = run.input("a");
            Object b = run.input("b");
            boolean equal;
            int order = 0;
            if (isNumeric(a) && isNumeric(b)) {
                double x = ModuleFields.asNumber(a, 0);
                double y = ModuleFields.asNumber(b, 0);
                equal = x == y;
                order = Double.compare(x, y);
            } else {
                equal = ModuleFields.asText(a).equals(ModuleFields.asText(b));
                order = ModuleFields.asText(a).compareTo(ModuleFields.asText(b));
            }
            boolean result = switch (op) {
                case "=" -> equal;
                case "!=" -> !equal;
                case "<" -> order < 0;
                case "<=" -> order <= 0;
                case ">" -> order > 0;
                default -> order >= 0;
            };
            run.output("out", result);
        }

        private static boolean isNumeric(@Nullable Object value) {
            if (value instanceof Number || value instanceof Boolean) {
                return true;
            }
            if (value instanceof String text) {
                try {
                    Double.parseDouble(text.trim());
                    return true;
                } catch (NumberFormatException e) {
                    return false;
                }
            }
            return value == null;
        }
    }

    private record Table(Map<String, String> cases, String fallback) {
    }

    private static final class MapNode implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            Map<String, String> cases = new HashMap<>();
            for (Map.Entry<String, String> value : node.values.entrySet()) {
                if (value.getKey().startsWith(FollowField.CASE)) {
                    cases.put(value.getKey().substring(FollowField.CASE.length()), value.getValue());
                }
            }
            return new Table(cases, node.text(FollowField.DEFAULT, ""));
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            Table table = (Table) run.prepared();
            Object value = run.input("in");
            run.output("out", value == null ? table.fallback() : table.cases().getOrDefault(ModuleFields.asText(value), table.fallback()));
        }
    }

    private record MessageSettings(String text, boolean translate, String to, double radius, boolean overlay) {
    }

    private static final class Message implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            String to = node.text("to", "actor");
            if (!to.equals("actor") && !to.equals("nearby") && !to.equals("viewers")) {
                problems.add("the setting to has to be actor, nearby or viewers, not '" + to + "'");
                return null;
            }
            return new MessageSettings(node.text("text", ""), node.bool("translate", false), to, node.number("radius", 8), node.bool("overlay", true));
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            MessageSettings settings = (MessageSettings) run.prepared();
            if (settings == null || !run.isServer() || !run.isActive() || !run.pulsed("in")) {
                return;
            }
            Component message = settings.translate() ? Component.translatable(settings.text()) : Component.literal(fill(settings.text(), run.thing()));
            List<ServerPlayer> recipients = recipients(run, settings);
            run.later(() -> {
                for (ServerPlayer player : recipients) {
                    player.displayClientMessage(message, settings.overlay());
                }
            });
        }

        private static List<ServerPlayer> recipients(GraphNodeRun run, MessageSettings settings) {
            List<ServerPlayer> players = new ArrayList<>();
            switch (settings.to()) {
                case "actor" -> {
                    if (run.actor() instanceof ServerPlayer player) {
                        players.add(player);
                    }
                }
                case "nearby" -> {
                    Level level = run.thing().level();
                    Vec3 position = run.position();
                    if (level != null) {
                        double reach = settings.radius() * settings.radius();
                        for (Player player : level.players()) {
                            if (player instanceof ServerPlayer serverPlayer && serverPlayer.distanceToSqr(position) <= reach) {
                                players.add(serverPlayer);
                            }
                        }
                    }
                }
                default -> {
                    if (run.thing().viewers() != null) {
                        players.addAll(run.thing().viewers());
                    }
                }
            }
            return players;
        }

        private static String fill(String text, Thing thing) {
            Matcher matcher = PLACEHOLDER.matcher(text);
            StringBuilder result = new StringBuilder();
            while (matcher.find()) {
                String replacement = matcher.group();
                FieldRef ref = FieldRef.parse(matcher.group(1));
                if (ref != null && ref.problem() == null) {
                    Object value = ref.read(thing);
                    if (value != null) {
                        replacement = ModuleFields.asText(value);
                    }
                }
                matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
            }
            matcher.appendTail(result);
            return result.toString();
        }
    }

    private record SoundSettings(ResourceLocation id, SoundSource source) {
    }

    private static final class PlaySound implements GraphEvaluator {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            String text = node.text("sound", "").trim();
            ResourceLocation id = text.isEmpty() ? null : ResourceLocation.tryParse(text);
            if (id == null) {
                problems.add("the setting sound has to be a sound event id, not '" + text + "'");
                return null;
            }
            String name = node.text("source", "blocks").trim().toLowerCase(Locale.ROOT);
            for (SoundSource source : SoundSource.values()) {
                if (source.name().toLowerCase(Locale.ROOT).equals(name)) {
                    return new SoundSettings(id, source);
                }
            }
            problems.add("the setting source is not a sound category, '" + name + "'");
            return null;
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            SoundSettings settings = (SoundSettings) run.prepared();
            Level level = run.thing().level();
            if (settings == null || level == null || !run.isServer() || !run.isActive() || !run.pulsed("in")) {
                return;
            }
            SoundEvent event = BuiltInRegistries.SOUND_EVENT.get(settings.id());
            if (event == null) {
                event = SoundEvent.createVariableRangeEvent(settings.id());
            }
            Vec3 position = run.position();
            SoundEvent sound = event;
            float volume = (float) run.number("volume", 1);
            float pitch = (float) run.number("pitch", 1);
            run.later(() -> level.playSound(null, position.x, position.y, position.z, sound, settings.source(), volume, pitch));
        }
    }

    private abstract static class Memory implements GraphEvaluator {

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        public boolean isMemory() {
            return true;
        }

        boolean remembered(GraphNodeRun run) {
            String state = run.state();
            return state == null ? run.node().bool("initial", false) : Boolean.parseBoolean(state);
        }
    }

    private static final class Latch extends Memory {

        @Override
        public void evaluate(GraphNodeRun run) {
            boolean on = remembered(run);
            if (run.isActive()) {
                if (run.pulsed("reset")) {
                    on = false;
                } else if (run.pulsed("set")) {
                    on = true;
                }
                if (on != remembered(run)) {
                    run.setState(String.valueOf(on));
                }
            }
            run.output("out", on);
        }
    }

    private static final class Flip extends Memory {

        @Override
        public void evaluate(GraphNodeRun run) {
            boolean on = remembered(run);
            if (run.isActive() && run.pulsed("toggle")) {
                on = !on;
                run.setState(String.valueOf(on));
            }
            run.output("out", on);
        }
    }

    private static final class Delay extends Memory {

        @Override
        public Object prepare(CircuitNode node, List<String> problems) {
            return Math.max(0, (int) node.number("ticks", 1));
        }

        @Override
        public boolean ticks() {
            return true;
        }

        @Override
        public boolean awake(@Nullable String state) {
            return state != null;
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            if (!run.isActive()) {
                return;
            }
            String state = run.state();
            int wait = (Integer) run.prepared();
            if (run.pulsed("in")) {
                if (wait == 0) {
                    run.setState(null);
                    run.pulse("out");
                } else {
                    run.setState(String.valueOf(wait));
                }
            } else if (state != null && run.isTick()) {
                int left = Integer.parseInt(state) - 1;
                if (left <= 0) {
                    run.setState(null);
                    run.pulse("out");
                } else {
                    run.setState(String.valueOf(left));
                }
            }
        }
    }

    private static final class OnChange implements GraphEvaluator {

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        public void evaluate(GraphNodeRun run) {
            if (!run.isActive()) {
                return;
            }
            String now = ModuleFields.asText(run.input("in"));
            String before = run.state();
            if (before != null && !before.equals(now)) {
                run.pulse("out");
            }
            if (!now.equals(before)) {
                run.setState(now);
            }
        }
    }
}
