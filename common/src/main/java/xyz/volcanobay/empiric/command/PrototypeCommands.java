package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataInheritance;
import xyz.volcanobay.empiric.studio.StudioSystem;

import java.util.List;
import java.util.Map;

public final class PrototypeCommands {

    private static final SuggestionProvider<CommandSourceStack> IDS = (context, builder) ->
            SharedSuggestionProvider.suggest(Prototypes.TYPE.sources().keySet(), builder);

    private PrototypeCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("prototypes")
                .executes(PrototypeCommands::list)
                .then(Commands.literal("designer").executes(context -> {
                    StudioSystem.open(context.getSource().getPlayerOrException(), DataNode.object());
                    return 1;
                }))
                .then(Commands.literal("show").then(Commands.argument("id", StringArgumentType.greedyString()).suggests(IDS)
                        .executes(context -> show(context, StringArgumentType.getString(context, "id")))))
                .then(Commands.literal("apply").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("id", StringArgumentType.greedyString()).suggests(IDS)
                                .executes(context -> apply(context, BlockPosArgument.getLoadedBlockPos(context, "pos"), StringArgumentType.getString(context, "id"))))));
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        Map<String, DataNode> sources = Prototypes.TYPE.sources();
        EmpiricCommands.send(context, EmpiricCommands.label("Prototypes (" + sources.size() + ")"));
        for (Map.Entry<String, DataNode> source : sources.entrySet()) {
            String id = source.getKey();
            List<String> problems = Prototypes.problems().getOrDefault(id, List.of());
            boolean loaded = Prototypes.TYPE.entry(id) != null;
            boolean isAbstract = DataInheritance.isAbstract(source.getValue());
            ChatFormatting color = !loaded && !isAbstract ? ChatFormatting.RED : problems.isEmpty() ? ChatFormatting.GREEN : ChatFormatting.YELLOW;
            String tooltip = problems.isEmpty() ? "no problems" : String.join("\n", problems);
            Component line = Component.literal(" ").append(EmpiricCommands.hover(id, tooltip, color));
            List<String> parents = DataInheritance.parents(id, source.getValue());
            String suffix = (isAbstract ? "  abstract" : "") + (parents.isEmpty() ? "" : "  from " + String.join(", ", parents));
            EmpiricCommands.send(context, line.copy().append(EmpiricCommands.label(suffix)));
        }
        return sources.size();
    }

    private static int show(CommandContext<CommandSourceStack> context, String id) {
        DataNode resolved = Prototypes.TYPE.resolved().get(id);
        if (resolved == null) {
            context.getSource().sendFailure(Component.literal("No prototype " + id + " (or its parents couldn't be resolved)"));
            return 0;
        }
        EmpiricCommands.send(context, EmpiricCommands.label(id));
        EmpiricCommands.send(context, Component.literal(resolved.toString()).withStyle(ChatFormatting.GRAY));
        for (String problem : Prototypes.problems().getOrDefault(id, List.of())) {
            EmpiricCommands.send(context, Component.literal(" " + problem).withStyle(ChatFormatting.YELLOW));
        }
        return 1;
    }

    private static int apply(CommandContext<CommandSourceStack> context, BlockPos pos, String id) {
        ServerLevel level = context.getSource().getLevel();
        int attached = Prototypes.apply(BlockAttachment.get(level, pos), id);
        if (attached < 0) {
            context.getSource().sendFailure(Component.literal("No loaded prototype " + id));
            return 0;
        }
        EmpiricCommands.send(context, EmpiricCommands.label("Attached " + attached + " modules from " + id));
        return attached;
    }
}
