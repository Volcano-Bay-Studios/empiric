package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.studio.StudioSystem;
import xyz.volcanobay.empiric.studio.StudioTargets;

final class StudioCommands {

    private static final SuggestionProvider<CommandSourceStack> TYPES = (context, builder) ->
            SharedSuggestionProvider.suggest(EmpiricCore.data().types().stream().map(DataEntryType::id), builder);
    private static final SuggestionProvider<CommandSourceStack> IDS = (context, builder) -> {
        DataEntryType<?> type = EmpiricCore.data().type(ResourceLocationArgument.getId(context, "type").toString());
        return type == null ? builder.buildFuture() : SharedSuggestionProvider.suggest(type.sources().keySet(), builder);
    };

    private StudioCommands() {
    }

    static boolean allowed(CommandSourceStack source) {
        return source.getPlayer() != null && StudioSystem.canEdit(source.getPlayer());
    }

    static LiteralArgumentBuilder<CommandSourceStack> studio() {
        return Commands.literal("studio").requires(StudioCommands::allowed).executes(context -> {
            StudioSystem.open(context.getSource().getPlayerOrException(), DataNode.object());
            return 1;
        });
    }

    static LiteralArgumentBuilder<CommandSourceStack> edit() {
        return Commands.literal("edit").requires(StudioCommands::allowed)
                .executes(StudioCommands::editTarget)
                .then(Commands.argument("type", ResourceLocationArgument.id()).suggests(TYPES)
                        .then(Commands.argument("id", StringArgumentType.greedyString()).suggests(IDS)
                                .executes(context -> editEntry(context, ResourceLocationArgument.getId(context, "type").toString(), StringArgumentType.getString(context, "id")))));
    }

    private static int editTarget(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        StudioTargets.Target target = StudioTargets.find(player);
        if (target == null) {
            context.getSource().sendFailure(Component.literal("Look at a block or entity, or hold an item, to edit its prototype"));
            return 0;
        }
        StudioTargets.open(player, target);
        return 1;
    }

    private static int editEntry(CommandContext<CommandSourceStack> context, String typeId, String id) throws CommandSyntaxException {
        DataEntryType<?> type = EmpiricCore.data().type(typeId);
        if (type == null) {
            context.getSource().sendFailure(Component.literal("No data type " + typeId));
            return 0;
        }
        StudioTargets.open(context.getSource().getPlayerOrException(), new StudioTargets.Target(type, id.contains(":") ? id : "minecraft:" + id, null));
        return 1;
    }
}
