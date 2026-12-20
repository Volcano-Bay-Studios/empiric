package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import xyz.volcanobay.empiric.api.attachment.*;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.data.DataPrinter;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.platform.ModCompat;
import xyz.volcanobay.empiric.system.DebugSubscriptionSystem;

public class EmpiricCommands {

    public static final SuggestionProvider<CommandSourceStack> MODULE_SUGGESTIONS = (context, builder) ->
            SharedSuggestionProvider.suggest(EmpiricCore.modules().types().stream().map(ModuleType::id), builder);

    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("empiric").requires(source -> isOp(source) || StudioCommands.allowed(source));
        root.then(ModuleCommands.build().requires(EmpiricCommands::isOp));
        root.then(TemperatureCommands.build().requires(EmpiricCommands::isOp));
        root.then(NetworkCommands.build().requires(EmpiricCommands::isOp));
        root.then(AtmosphereCommands.build().requires(EmpiricCommands::isOp));
        root.then(PassabilityCommands.build().requires(EmpiricCommands::isOp));
        root.then(ChemistryCommands.build().requires(EmpiricCommands::isOp));
        root.then(DataCommands.build().requires(EmpiricCommands::isOp));
        root.then(OctCommands.build().requires(EmpiricCommands::isOp));
        root.then(DropCommands.build().requires(EmpiricCommands::isOp));
        root.then(UiCommands.build().requires(EmpiricCommands::isOp));
        root.then(TrackingCommands.build().requires(EmpiricCommands::isOp));
        root.then(ModelCommands.build().requires(EmpiricCommands::isOp));
        root.then(SystemCommands.build().requires(EmpiricCommands::isOp));
        root.then(EventCommands.build().requires(EmpiricCommands::isOp));
        root.then(PrototypeCommands.build().requires(EmpiricCommands::isOp));
        root.then(InspectCommands.build().requires(EmpiricCommands::isOp));
        root.then(ContentCommands.build().requires(EmpiricCommands::isOp));
        root.then(ReplayCommands.build().requires(EmpiricCommands::isOp));
        root.then(SoundCommands.build().requires(EmpiricCommands::isOp));
        if (ModCompat.SABLE) {
            root.then(SubLevelCommands.build().requires(EmpiricCommands::isOp));
        }
        root.then(StudioCommands.studio());
        root.then(StudioCommands.edit());
        dispatcher.register(root);
    }

    private static boolean isOp(CommandSourceStack source) {
        return source.hasPermission(2);
    }

    public static boolean ensureEnabled(CommandSourceStack source, ModuleType<?, ?> type) {
        if (type.isEnabled()) {
            return false;
        }
        DebugSubscriptionSystem.subscribe(type);
        source.sendSuccess(() -> Component.literal("Subscribed " + DebugSubscriptionSystem.SUBSCRIBER + " to " + type.id())
                .withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW)
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Undo with /empiric modules " + type.id() + " unsubscribe")))), true);
        return true;
    }

    public static MutableComponent hover(String text, String tooltip, ChatFormatting color) {
        return Component.literal(text).withStyle(Style.EMPTY.withColor(color)
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(tooltip))));
    }

    public static MutableComponent label(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    public static void send(CommandContext<CommandSourceStack> context, Component component) {
        context.getSource().sendSuccess(() -> component, false);
    }

    public static String describe(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static String print(Module<?> module) {
        return DataPrinter.print(module.data(), module.spec());
    }

    public static String print(Object value) {
        return DataPrinter.print(value, EmpiricCore.specs());
    }

    public static int dump(CommandContext<CommandSourceStack> context, Attachment attachment, String name) {
        MutableComponent line = label(name + ": ");
        int[] count = {0};
        attachment.modules().forEach(module -> {
            line.append(hover(module.type().id() + " ", print(module), ChatFormatting.AQUA));
            count[0]++;
        });
        for (String dormant : attachment.modules().dormant().keySet()) {
            line.append(hover(dormant + " ", "dormant, " + attachment.modules().dormant().get(dormant).length + " bytes", ChatFormatting.DARK_GRAY));
        }
        if (count[0] == 0 && attachment.modules().dormant().isEmpty()) {
            line.append(Component.literal("no modules").withStyle(ChatFormatting.DARK_GRAY));
        }
        send(context, line);
        return count[0];
    }
}
