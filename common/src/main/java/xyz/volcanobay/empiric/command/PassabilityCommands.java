package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import xyz.volcanobay.empiric.api.atmosphere.flow.PassabilitySection;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.PassabilitySystem;

final class PassabilityCommands {

    private PassabilityCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("passability")
                .executes(PassabilityCommands::stats)
                .then(Commands.literal("here").executes(PassabilityCommands::here));
    }

    private static int stats(CommandContext<CommandSourceStack> context) {
        EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.PASSABILITY);
        PassabilitySystem.Stats stats = PassabilitySystem.stats(context.getSource().getLevel());
        EmpiricCommands.send(context, EmpiricCommands.label("Passability: ")
                .append(Component.literal(stats.chunks + " chunks, " + stats.uniformOpen + " open, " + stats.uniformSolid + " solid, " + stats.mixed + " mixed sections, " + stats.bytes / 1024 + " KiB").withStyle(ChatFormatting.AQUA)));
        return stats.mixed;
    }

    private static int here(CommandContext<CommandSourceStack> context) {
        EmpiricCommands.ensureEnabled(context.getSource(), FlowSystem.PASSABILITY);
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPos.containing(context.getSource().getPosition());
        PassabilitySection section = PassabilitySystem.section(level, pos.getX() >> 4, level.getSectionIndex(pos.getY()), pos.getZ() >> 4);
        if (section == null) {
            context.getSource().sendFailure(Component.literal("No passability data here"));
            return 0;
        }
        String kind = section.isUniformOpen() ? "uniform open" : section.isUniformSolid() ? "uniform solid" : "mixed";
        EmpiricCommands.send(context, EmpiricCommands.label("Section at y " + (pos.getY() & ~15) + ": ")
                .append(Component.literal(kind + ", " + section.openCount() + " of " + PassabilitySection.OCTS + " octs open").withStyle(ChatFormatting.AQUA)));
        return section.openCount();
    }
}
