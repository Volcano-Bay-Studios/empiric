package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.JetSource;
import xyz.volcanobay.empiric.api.atmosphere.flow.OutdoorWake;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.module.VolumeNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalComponent;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.network.NetworkAttachment;
import xyz.volcanobay.empiric.api.network.NetworkModule;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.system.*;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AtmosphereCommands {

    static final DynamicCommandExceptionType UNKNOWN_CHEMICAL = new DynamicCommandExceptionType(id -> Component.literal("No chemical " + id));
    private static final DynamicCommandExceptionType UNKNOWN_STATE = new DynamicCommandExceptionType(state -> Component.literal("No state " + state + ", use gas, liquid or solid"));
    static final SuggestionProvider<CommandSourceStack> STATES = (context, builder) ->
            SharedSuggestionProvider.suggest(Arrays.stream(Volume.State.values()).map(state -> state.name().toLowerCase(Locale.ROOT)), builder);

    private static final double KELVIN_OFFSET = 273.15;
    private static final double ATM_TO_PA = 101325.0;

    private AtmosphereCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("atmosphere")
                .then(NetworkCommands.octTarget("get", AtmosphereCommands::get))
                .then(change("add", true))
                .then(change("set", false))
                .then(flow())
                .then(NetworkCommands.octTarget("seepage", AtmosphereCommands::seepage))
                .then(Commands.literal("jets").executes(AtmosphereCommands::jets));
    }

    private static int jets(CommandContext<CommandSourceStack> context) {
        EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.JETS);
        List<JetSystem.Placement> placements = JetSystem.placements(context.getSource().getLevel());
        if (placements.isEmpty()) {
            context.getSource().sendSuccess(() -> EmpiricCommands.label("No jets ran last tick"), false);
            return 0;
        }
        for (JetSystem.Placement placement : placements) {
            JetSource source = placement.source();
            Vector3d force = placement.force();
            String wall = Double.isInfinite(placement.hitDistance()) ? "no wall" : String.format(Locale.ROOT, "wall at %.2f blocks, normal (%.2f, %.2f, %.2f)", placement.hitDistance(), placement.normal().x, placement.normal().y, placement.normal().z);
            context.getSource().sendSuccess(() -> EmpiricCommands.label(String.format(Locale.ROOT, "Jet at (%.1f, %.1f, %.1f): %.3g kg/s at %.1f m/s, %.3g N, %s, gas in at (%.1f, %.1f, %.1f), net push (%.2f, %.2f, %.2f) N over %d parts",
                    source.origin().x, source.origin().y, source.origin().z, source.massFlow(), source.exhaustSpeed(), source.thrust(), wall,
                    placement.point().x, placement.point().y, placement.point().z, force.x, force.y, force.z, placement.pushes().size())), false);
        }
        return placements.size();
    }

    private static int seepage(CommandContext<CommandSourceStack> context, OctPos pos) {
        EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.SEEPAGE);
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(context.getSource().getLevel()).getNetwork(pos);
        if (room == null || room.isWorldAtmosphere()) {
            context.getSource().sendFailure(Component.literal("No room at " + EmpiricCommands.describe(pos.pos()) + " octant " + pos.octant()));
            return 0;
        }
        List<SeepageSystem.Pair> pairs = SeepageSystem.pairs(room);
        if (pairs.isEmpty()) {
            context.getSource().sendSuccess(() -> EmpiricCommands.label("Room #" + room.id() + " has no leaks"), false);
            return 0;
        }
        for (SeepageSystem.Pair pair : pairs) {
            String far = pair.far().isWorldAtmosphere() ? "open air" : "room #" + pair.far().id();
            double difference = room.getVolume().getGasPressure() - pair.far().getVolume().getGasPressure();
            StringBuilder blocked = new StringBuilder();
            for (Chemical chemical : pair.blocked()) {
                blocked.append(blocked.isEmpty() ? ", keeps back " : " ").append(chemical.getName());
            }
            context.getSource().sendSuccess(() -> EmpiricCommands.label(String.format(Locale.ROOT, "Room #%d leaks to %s through %d faces: G %.3g mol/(s·Pa), %.1f Pa across, %.3g mol/s%s",
                    room.id(), far, pair.paths(), pair.conductance(), difference, pair.conductance() * difference, blocked)), false);
        }
        return pairs.size();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> flow() {
        return Commands.literal("flow").executes(AtmosphereCommands::flowStats)
                .then(NetworkCommands.octTarget("probe", AtmosphereCommands::flowProbe))
                .then(Commands.literal("inject").then(Commands.argument("chemical", ResourceLocationArgument.id()).suggests(ChemicalRegistry.chemicalsSuggestionProvider())
                        .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                .then(Commands.argument("kelvin", DoubleArgumentType.doubleArg(1))
                                        .then(NetworkCommands.octTarget("at", AtmosphereCommands::flowInject))))))
                .then(Commands.literal("heat").then(Commands.argument("joules", DoubleArgumentType.doubleArg())
                        .then(NetworkCommands.octTarget("at", AtmosphereCommands::flowHeat))))
                .then(flowDebug());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> flowDebug() {
        LiteralArgumentBuilder<CommandSourceStack> debug = Commands.literal("debug");
        for (FlowOverlaySystem.Mode mode : FlowOverlaySystem.Mode.values()) {
            debug.then(Commands.literal(mode.name().toLowerCase(Locale.ROOT)).executes(context -> {
                EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.FLOW);
                FlowOverlaySystem.show(context.getSource().getPlayerOrException(), mode);
                context.getSource().sendSuccess(() -> EmpiricCommands.label("Showing awake rooms by " + mode.name().toLowerCase(Locale.ROOT)), false);
                return 1;
            }));
        }
        debug.then(Commands.literal("tracers").executes(context -> {
            EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.FLOW);
            boolean on = FlowTracerSystem.toggle(context.getSource().getPlayerOrException());
            context.getSource().sendSuccess(() -> EmpiricCommands.label(on ? "Flow tracers on" : "Flow tracers off"), false);
            return 1;
        }));
        return debug.then(Commands.literal("off").executes(context -> {
            boolean hidden = FlowOverlaySystem.hide(context.getSource().getPlayerOrException());
            context.getSource().sendSuccess(() -> EmpiricCommands.label(hidden ? "Flow view off" : "The flow view wasn't on"), false);
            return hidden ? 1 : 0;
        }));
    }

    private static int flowStats(CommandContext<CommandSourceStack> context) {
        EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.FLOW);
        RoomFlowSystem.Stats stats = RoomFlowSystem.lastTick();
        int awake = RoomFlowSystem.awakeCount(context.getSource().getLevel());
        int rooms = 0;
        for (NetworkAttachment attachment : AtmosphereSystem.ATMOSPHERE.get(context.getSource().getLevel()).attachments()) {
            if (attachment.modules().get(AtmosphereSystem.ATMOSPHERE.moduleType()) instanceof AtmosphereNetwork room && !room.isWorldAtmosphere()) {
                rooms++;
            }
        }
        int asleep = Math.max(0, rooms - awake);
        int wakeCount = OutdoorWakeSystem.count(context.getSource().getLevel());
        int wakeCellCount = OutdoorWakeSystem.cellCount(context.getSource().getLevel());
        context.getSource().sendSuccess(() -> EmpiricCommands.label(String.format("Flow: %d awake and %d asleep rooms, %d outdoor wakes (%d of %d cells) here. Last tick: %d rooms, %d cells, %d faces, %d substeps, %d fields built, %.1f µs",
                awake, asleep, wakeCount, wakeCellCount, OutdoorWakeSystem.MAX_LEVEL_CELLS, stats.rooms(), stats.cells(), stats.faces(), stats.substeps(), stats.built(), stats.nanos() / 1000.0)), false);
        return awake;
    }

    private static int flowProbe(CommandContext<CommandSourceStack> context, OctPos pos) {
        EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.FLOW);
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(context.getSource().getLevel()).getNetwork(pos);
        if (room == null) {
            context.getSource().sendFailure(Component.literal("No atmosphere at " + EmpiricCommands.describe(pos.pos()) + " octant " + pos.octant()));
            return 0;
        }
        RoomField field = RoomFlowSystem.field(context.getSource().getLevel(), pos);
        int cell = field == null ? -1 : field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        String name = room.isWorldAtmosphere() ? "Open air" : "Room #" + room.id();
        if (cell < 0) {
            String still = room.isWorldAtmosphere() ? "Open air is still here, with no outdoor wake: " : name + " is asleep: ";
            context.getSource().sendSuccess(() -> EmpiricCommands.label(still).append(describe(room.getVolume())), false);
            return 0;
        }
        StringBuilder gases = new StringBuilder("chemical  share");
        for (Chemical chemical : room.getVolume().getChemicalComponentsList().keySet()) {
            double share = field.fraction(cell, chemical);
            if (share > 0) {
                gases.append('\n').append(chemical.getName()).append("  ").append(String.format("%.5f", share));
            }
        }
        double[] wind = field.wind();
        double windSpeed = Math.sqrt(wind[cell * 3] * wind[cell * 3] + wind[cell * 3 + 1] * wind[cell * 3 + 1] + wind[cell * 3 + 2] * wind[cell * 3 + 2]);
        String kind = room.isWorldAtmosphere() ? "outdoor wake" : "room";
        OutdoorWake wake = room.isWorldAtmosphere() ? OutdoorWakeSystem.at(context.getSource().getLevel(), pos) : null;
        String wakeState = wake == null ? "" : String.format(", %d anchored cells%s", wake.anchorCount(), OutdoorWakeSystem.building(wake) ? ", rebuilding" : "");
        context.getSource().sendSuccess(() -> EmpiricCommands.label(String.format("%s cell %d of %d: %.1f Pa, %.2f K, wind here %.3f m/s, %s flowing at up to %.3f m/s%s, ",
                        name, cell, field.cellCount(), field.pressure(cell), field.temperature(cell), windSpeed, kind, field.maxSpeed(), wakeState))
                .append(EmpiricCommands.hover("gases", gases.toString(), ChatFormatting.GOLD)), false);
        return 1;
    }

    private static int flowInject(CommandContext<CommandSourceStack> context, OctPos pos) throws CommandSyntaxException {
        EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.FLOW);
        Chemical chemical = chemical(context);
        double amount = DoubleArgumentType.getDouble(context, "amount");
        double kelvin = DoubleArgumentType.getDouble(context, "kelvin");
        boolean spot = RoomFlowSystem.inject(context.getSource().getLevel(), pos, chemical, amount, kelvin);
        context.getSource().sendSuccess(() -> EmpiricCommands.label(spot ? "Injected " + amount + " mol of " + chemical.getName() + " at " + kelvin + " K into its cell" : "Added to the volume only, there is no room to wake there"), false);
        return spot ? 1 : 0;
    }

    private static int flowHeat(CommandContext<CommandSourceStack> context, OctPos pos) {
        EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.FLOW);
        double joules = DoubleArgumentType.getDouble(context, "joules");
        boolean spot = RoomFlowSystem.heat(context.getSource().getLevel(), pos, joules);
        context.getSource().sendSuccess(() -> EmpiricCommands.label(spot ? "Heated its cell by " + joules + " J" : "No room to heat there"), false);
        return spot ? 1 : 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String name, boolean add) {
        return Commands.literal(name).then(Commands.argument("chemical", ResourceLocationArgument.id()).suggests(ChemicalRegistry.chemicalsSuggestionProvider())
                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                        .then(NetworkCommands.octTarget("at", (context, pos) -> change(context, pos, add, null)))
                        .then(Commands.argument("state", StringArgumentType.word()).suggests(STATES)
                                .then(NetworkCommands.octTarget("at", (context, pos) -> change(context, pos, add, state(context)))))));
    }

    static Chemical chemical(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Chemical chemical = ChemicalRegistry.getChemical(ResourceLocationArgument.getId(context, "chemical"));
        if (chemical == null) {
            throw UNKNOWN_CHEMICAL.create(ResourceLocationArgument.getId(context, "chemical"));
        }
        return chemical;
    }

    /**
     * The phase a chemical takes in a volume, at the volume's temperature and gas pressure. An empty volume (no gas, no
     * temperature yet) counts as room temperature at 1 atm, so filling an empty tank doesn't boil everything.
     */
    static Volume.State phaseIn(Chemical chemical, Volume volume) {
        double kelvin = volume.getTemperature();
        double pascal = volume.getGasPressure();
        double celsius = kelvin > 0 ? kelvin - KELVIN_OFFSET : Chemical.ROOM_TEMPERATURE;
        double atm = pascal > 0 ? pascal / ATM_TO_PA : 1;
        return chemical.phaseAt(celsius, atm);
    }

    static Volume.State state(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String name = StringArgumentType.getString(context, "state");
        for (Volume.State state : Volume.State.values()) {
            if (state.name().equalsIgnoreCase(name)) {
                return state;
            }
        }
        throw UNKNOWN_STATE.create(name);
    }

    static NetworkModule network(CommandContext<CommandSourceStack> context, OctPos pos) {
        EmpiricCommands.ensureEnabled(context.getSource(), AtmosphereSystem.VOLUME.moduleType());
        EmpiricCommands.ensureEnabled(context.getSource(), AtmosphereSystem.ATMOSPHERE.moduleType());
        ServerLevel level = context.getSource().getLevel();
        VolumeNetwork volume = AtmosphereSystem.VOLUME.get(level).getNetwork(pos);
        if (volume != null) {
            return volume;
        }
        AtmosphereNetwork atmosphere = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        if (atmosphere == null) {
            context.getSource().sendFailure(Component.literal("No volume or atmosphere at " + EmpiricCommands.describe(pos.pos()) + " octant " + pos.octant()));
        }
        return atmosphere;
    }

    static Volume volume(NetworkModule network) {
        if (network instanceof VolumeNetwork volume) {
            return volume.getVolume();
        }
        return ((AtmosphereNetwork) network).getVolume();
    }

    static MutableComponent describe(NetworkModule network) {
        Volume volume = volume(network);
        return EmpiricCommands.hover(network.type().id() + " #" + network.id(), EmpiricCommands.print(network), ChatFormatting.AQUA)
                .append(EmpiricCommands.label(" ")).append(describe(volume));
    }

    static MutableComponent describe(Volume volume) {
        StringBuilder chemicals = new StringBuilder("chemical  state  moles");
        for (Map.Entry<Chemical, ChemicalComponent> entry : volume.getChemicalComponentsList().entrySet()) {
            for (Volume.State state : Volume.State.values()) {
                double amount = volume.getChemicalAmount(entry.getKey(), state);
                if (amount > 0) {
                    chemicals.append('\n').append(entry.getKey().getName()).append("  ").append(state.name().toLowerCase(Locale.ROOT)).append("  ").append(String.format("%.3f", amount));
                }
            }
        }
        return EmpiricCommands.label(String.format("%.1f L, pressure %.2f, %.1f K, ", volume.getVolumeLiters(), volume.getGasPressure(), volume.getTemperature()))
                .append(EmpiricCommands.hover(volume.getChemicalComponentsList().size() + " chemicals", chemicals.toString(), ChatFormatting.GOLD));
    }

    private static int get(CommandContext<CommandSourceStack> context, OctPos pos) {
        NetworkModule network = network(context, pos);
        if (network == null) {
            return 0;
        }
        EmpiricCommands.send(context, EmpiricCommands.label("Volume at " + EmpiricCommands.describe(pos.pos()) + ": ").append(describe(network)));
        return 1;
    }

    private static int change(CommandContext<CommandSourceStack> context, OctPos pos, boolean add, Volume.State requested) throws CommandSyntaxException {
        Chemical chemical = chemical(context);
        NetworkModule network = network(context, pos);
        if (network == null) {
            return 0;
        }
        double amount = DoubleArgumentType.getDouble(context, "amount");
        Volume volume = volume(network);
        Volume.State state = requested != null ? requested : phaseIn(chemical, volume);
        if (add) {
            volume.addChemical(chemical, amount, state);
        } else {
            volume.setChemical(chemical, amount, state);
        }
        network.markDirty();
        MutableComponent line = Component.literal((add ? "Added " : "Set ") + chemical.getName() + " " + state.name().toLowerCase(Locale.ROOT) + (add ? " " : " to ") + amount + ", ").append(describe(network));
        context.getSource().sendSuccess(() -> line, true);
        return 1;
    }
}
