package xyz.volcanobay.empiric.api.action;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.data.Extensions;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Selection;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingAim;
import xyz.volcanobay.empiric.api.thing.ThingRoot;
import xyz.volcanobay.empiric.api.thing.ThingTarget;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.networking.packet.ActionC2SPacket;
import xyz.volcanobay.empiric.studio.GraphSuggestions;
import xyz.volcanobay.empiric.system.HeldThings;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Named actions on things, the one way inputs, controls and mods ask a thing to do something. A prototype lists them
 * in its {@code empiric:actions} type module. Running one fires the behavior event {@code "action:<id>"} on the thing, which
 * its graph reads with an event_in node, and Java modules get it as a {@link ThingEvents.BehaviorEvent}.
 *
 * <p>Empiric binds the inputs {@link #USE}, {@link #ATTACK}, {@link #USE_SNEAK} and {@link #ATTACK_SNEAK} to the thing
 * the player aims at and to the things in their hands. The client checks each use and attack click, and a bound action
 * whose {@code when} holds takes it, so vanilla does nothing with it. Holding the button down runs the action once.
 * {@link xyz.volcanobay.empiric.api.thing.ThingClientOptions#setActions} turns this off. Mods add input names with
 * {@link #registerInput} and send them with {@link #trigger}, for example from a key binding.
 */
public final class Actions {

    public static final String USE = "use";
    public static final String ATTACK = "attack";
    public static final String USE_SNEAK = "use_sneak";
    public static final String ATTACK_SNEAK = "attack_sneak";

    private static final Set<String> INPUTS = new LinkedHashSet<>(List.of(USE, ATTACK, USE_SNEAK, ATTACK_SNEAK));
    private static final Extensions EXTENSIONS = new Extensions("action", Set.of("input", "when"));

    /**
     * The {@code empiric:actions} type module, see {@link ActionsModule}.
     */
    @Register("actions")
    public static final HolderModuleType<ActionsModule, TypeAttachment, Object> MODULE = HolderModuleType.TYPE.builder(ActionsModule.class, ActionsModule::new).build();

    private Actions() {
    }

    public static void bootstrap() {
        GraphSuggestions.eventSource(MODULE.id(), Actions::suggestedEvents);
    }

    private static List<String> suggestedEvents(DataNode node) {
        List<String> names = new ArrayList<>();
        DataNode actions = node.isObject() ? node.get("actions") : null;
        if (actions == null || !actions.isObject()) {
            return names;
        }
        for (Map.Entry<String, DataNode> action : actions.entries().entrySet()) {
            if (!action.getValue().isNull()) {
                names.add(GraphBehaviors.actionEvent(action.getKey()));
            }
        }
        return names;
    }

    /**
     * Adds an input name that actions can be bound to. Call it during mod setup, before data loads.
     *
     * @return The name
     */
    public static synchronized String registerInput(String name) {
        INPUTS.add(name);
        return name;
    }

    public static synchronized boolean isInput(String name) {
        return INPUTS.contains(name);
    }

    /**
     * @return Every registered input name, built-in ones first
     */
    public static synchronized List<String> inputs() {
        return List.copyOf(INPUTS);
    }

    /**
     * Registers typed extension data that action entries can carry under {@code key}, read through the data specs as
     * a record or a class with {@code @Data} fields. Studio shows the key as a field of every action. Keys no
     * extension claims are still kept and readable raw through {@link ActionSpec#extra(String)}.
     *
     * @throws IllegalArgumentException if the key is {@code input} or {@code when}, or another class has it
     */
    public static <T> void extension(String key, Class<T> type) {
        EXTENSIONS.register(key, type);
    }

    static Extensions extensions() {
        return EXTENSIONS;
    }

    public static @Nullable ActionSpec get(PartType type, String id) {
        ActionsModule set = MODULE.get(type);
        return set == null ? null : set.get(id);
    }

    /**
     * @return The actions of the thing's type bound to the input, in order, whether or not their {@code when} holds
     */
    public static List<ActionSpec> input(Thing thing, String input) {
        ActionsModule set = MODULE.get(thing.type());
        return set == null ? List.of() : set.boundTo(input);
    }

    /**
     * Finds what an input of the player would run. That is the first action bound to it whose {@code when} holds, on
     * the thing the player aims at, then the thing in their main hand, then the one in their offhand. Works on both
     * sides.
     *
     * @return The thing and action, or null if the input runs nothing
     */
    public static @Nullable ActionTarget input(Player player, String input) {
        for (Thing thing : targets(player)) {
            for (ActionSpec action : input(thing, input)) {
                if (action.allows(thing)) {
                    return new ActionTarget(thing, action);
                }
            }
        }
        return null;
    }

    /**
     * Sends an input of the player. On a client it requests the action it resolves to, see {@link #request}. On the
     * server it runs it, see {@link #run}. Spectators send nothing.
     *
     * @return Whether an action took the input
     */
    public static boolean trigger(Player player, String input) {
        if (player.isSpectator()) {
            return false;
        }
        ActionTarget target = input(player, input);
        if (target == null) {
            return false;
        }
        if (player.level().isClientSide) {
            return request(target.thing(), target.action().id());
        }
        return run(player, target.thing(), target.action().id());
    }

    /**
     * Asks the server to run an action of a thing, from the client. The thing's graph fires the event at once as a
     * prediction, then the server checks and runs it. Call it on the client thread.
     *
     * @return Whether the thing's type has the action and its {@code when} holds here, so a request was sent
     */
    public static boolean request(Thing thing, String id) {
        if (!predict(thing, id)) {
            return false;
        }
        PacketTarget.server().send(new ActionC2SPacket(thing.id(), id));
        return true;
    }

    /**
     * Fires the action's event on a client thing as a prediction and sends nothing. Controls use it, because their own
     * packet makes the server run the action.
     *
     * @return Whether the thing's type has the action and its {@code when} holds
     */
    public static boolean predict(Thing thing, String id) {
        ActionSpec action = get(thing.type(), id);
        if (action == null || !action.allows(thing)) {
            return false;
        }
        if (thing.side() == Side.CLIENT) {
            GraphBehaviors.fire(thing, GraphBehaviors.actionEvent(id));
        }
        return true;
    }

    /**
     * Runs an action of a thing on the server. It checks that the type has the action, that the player can reach the
     * thing, that its {@code when} holds and that no module cancels {@link ThingEvents.ActionRequested}. Then it fires
     * the behavior event {@link GraphBehaviors#actionEvent} on the thing.
     *
     * @param player The player asking, or null when code runs it, which skips the reach check
     * @return Whether the action ran
     */
    public static boolean run(@Nullable Player player, Thing thing, String id) {
        ActionSpec action = get(thing.type(), id);
        if (action == null) {
            return false;
        }
        if (player != null && !reaches(player, thing)) {
            return false;
        }
        if (!action.allows(thing)) {
            return false;
        }
        if (EmpiricEvents.raise(thing, new ThingEvents.ActionRequested(thing, player, action)).isCancelled()) {
            return false;
        }
        GraphBehaviors.fire(thing, GraphBehaviors.actionEvent(id), player);
        return true;
    }

    private static boolean reaches(Player player, Thing thing) {
        ThingRoot root = thing.root();
        return root != null && root.reachableBy(player);
    }

    private static List<Thing> targets(Player player) {
        List<Thing> things = new ArrayList<>(3);
        Thing aimed = aimed(player);
        if (aimed != null) {
            things.add(aimed);
        }
        for (InteractionHand hand : InteractionHand.values()) {
            Thing held = HeldThings.get(player, hand);
            if (held != null && !things.contains(held)) {
                things.add(held);
            }
        }
        return things;
    }

    /**
     * @return The thing in a slot or on a body point the player aims at, else the part or block thing they aim at, or
     * null
     */
    public static @Nullable Thing aimed(Player player) {
        Level level = player.level();
        Vec3 from = player.getEyePosition();
        double range = player.blockInteractionRange();
        Vec3 to = from.add(player.getViewVector(1.0f).scale(range));
        HitResult hit = player.pick(range, 1.0f, false);
        ThingTarget target = ThingAim.pick(level, from, to);
        if (target != null && target.thing() != null && !ThingAim.hides(level, hit, from, target.block(), target.entity(), target.distance(), true)) {
            return target.thing();
        }
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = blockHit.getBlockPos();
        if (Parts.isPart(level, blockHit)) {
            Selection selection = Selection.of(OctLevel.get(level), pos, player, blockHit);
            return selection == null ? null : selection.piece().thing;
        }
        return BlockThings.find(level, pos);
    }
}
