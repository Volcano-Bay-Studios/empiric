package xyz.volcanobay.empiric.command;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import xyz.volcanobay.empiric.content.replay.RegistryReplay;
import xyz.volcanobay.empiric.content.replay.ReplayEntry;
import xyz.volcanobay.empiric.content.replay.ReplayKinds;
import xyz.volcanobay.empiric.content.replay.ReplaySyncServer;

import java.util.List;
import java.util.Set;

/**
 * {@code /empiric replay}: registry entries made while the server runs. {@code block} and {@code entity} make test
 * entries, {@code remove} turns one into air, and {@code reconfigure} sends players back through joining so they get
 * new entries.
 */
public final class ReplayCommands {

    private ReplayCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("replay")
                .executes(ReplayCommands::list)
                .then(Commands.literal("block")
                        .then(Commands.argument("id", ResourceLocationArgument.id())
                                .executes(context -> block(context, 0))
                                .then(Commands.argument("light", IntegerArgumentType.integer(0, 15))
                                        .executes(context -> block(context, IntegerArgumentType.getInteger(context, "light"))))))
                .then(Commands.literal("entity")
                        .then(Commands.argument("id", ResourceLocationArgument.id()).executes(ReplayCommands::entity)))
                .then(Commands.literal("remove")
                        .then(Commands.argument("id", ResourceLocationArgument.id()).executes(ReplayCommands::remove)))
                .then(Commands.literal("reconfigure").executes(ReplayCommands::reconfigure));
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        List<ReplayEntry> entries = RegistryReplay.entries();
        Set<ResourceKey<?>> removed = RegistryReplay.removedKeys();
        EmpiricCommands.send(context, EmpiricCommands.label("Runtime registry entries (" + entries.size() + ")"));
        for (ReplayEntry entry : entries) {
            boolean gone = removed.stream().anyMatch(key -> key.location().equals(entry.id()) && key.registry().equals(entry.registry()));
            EmpiricCommands.send(context, Component.literal(" ").append(EmpiricCommands.hover(entry.id().toString(), entry.kind().toString(), gone ? ChatFormatting.GRAY : ChatFormatting.GREEN))
                    .append(EmpiricCommands.label(" " + entry.registry().getPath() + (gone ? " (removed)" : ""))));
        }
        return entries.size();
    }

    private static int block(CommandContext<CommandSourceStack> context, int light) {
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        JsonObject blockData = new JsonObject();
        blockData.addProperty("light", light);
        JsonObject itemData = new JsonObject();
        itemData.addProperty("block", id.toString());
        return apply(context, List.of(
                new ReplayEntry(Registries.BLOCK.location(), id, ReplayKinds.BLOCK, blockData),
                new ReplayEntry(Registries.ITEM.location(), id, ReplayKinds.BLOCK_ITEM, itemData)));
    }

    private static int entity(CommandContext<CommandSourceStack> context) {
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        return apply(context, List.of(new ReplayEntry(Registries.ENTITY_TYPE.location(), id, ReplayKinds.ENTITY, new JsonObject())));
    }

    private static int apply(CommandContext<CommandSourceStack> context, List<ReplayEntry> entries) {
        int added;
        try {
            added = RegistryReplay.apply(entries).size();
        } catch (RuntimeException e) {
            context.getSource().sendFailure(Component.literal(String.valueOf(e.getMessage())));
            return 0;
        }
        EmpiricCommands.send(context, EmpiricCommands.label("Registered " + added + " entries. Run /empiric replay reconfigure so online players get them."));
        return added;
    }

    private static int remove(CommandContext<CommandSourceStack> context) {
        int count = RegistryReplay.remove(ResourceLocationArgument.getId(context, "id"));
        EmpiricCommands.send(context, EmpiricCommands.label("Removed " + count + " entries. Their blocks are now air."));
        return count;
    }

    private static int reconfigure(CommandContext<CommandSourceStack> context) {
        int count = ReplaySyncServer.reconfigure(context.getSource().getServer());
        EmpiricCommands.send(context, EmpiricCommands.label("Sent " + count + " players back through joining."));
        return count;
    }
}
