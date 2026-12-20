package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import xyz.volcanobay.empiric.content.ContentPackages;
import xyz.volcanobay.empiric.core.content.ContentCategory;
import xyz.volcanobay.empiric.core.content.ContentFile;
import xyz.volcanobay.empiric.core.content.ContentManifest;

import java.util.List;
import java.util.Map;

/**
 * {@code /empiric content}: the content sources the server offers players.
 */
public final class ContentCommands {

    private ContentCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("content")
                .then(Commands.literal("packages").executes(ContentCommands::packages));
    }

    private static int packages(CommandContext<CommandSourceStack> context) {
        ContentManifest manifest = ContentPackages.manifest();
        EmpiricCommands.send(context, EmpiricCommands.label("Content sources offered to players (" + manifest.packs().size() + ")"));
        for (ContentManifest.Pack pack : manifest.packs()) {
            String tooltip = pack.optional() ? "optional" : "required";
            EmpiricCommands.send(context, Component.literal(" ").append(EmpiricCommands.hover(pack.id(), tooltip, pack.optional() ? ChatFormatting.AQUA : ChatFormatting.GREEN))
                    .append(EmpiricCommands.label("  " + pack.name() + " " + pack.version())));
        }
        for (Map.Entry<ContentCategory, List<ContentFile>> entry : manifest.byCategory().entrySet()) {
            long size = entry.getValue().stream().mapToLong(ContentFile::size).sum();
            EmpiricCommands.send(context, EmpiricCommands.label(" " + entry.getKey().label() + ": " + entry.getValue().size() + " files, " + size + " bytes"));
        }
        if (!manifest.isEmpty()) {
            EmpiricCommands.send(context, EmpiricCommands.label(" hash " + manifest.hash()));
        }
        return manifest.files().size();
    }

}
