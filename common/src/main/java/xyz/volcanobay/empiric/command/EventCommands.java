package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleEvent;
import xyz.volcanobay.empiric.core.module.ModuleEventBus;
import xyz.volcanobay.empiric.core.module.ModuleType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class EventCommands {

    private EventCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("events").executes(EventCommands::list);
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        Map<String, ModuleEvent<?>> events = new TreeMap<>();
        for (ModuleType<?, ?> type : EmpiricCore.modules().types()) {
            for (ModuleEventBus.Entry entry : type.events().entries()) {
                events.put(entry.event().id(), entry.event());
            }
        }
        EmpiricCommands.send(context, EmpiricCommands.label("Events with module listeners (" + events.size() + ")"));
        for (ModuleEvent<?> event : events.values()) {
            List<String> order = new ArrayList<>();
            try {
                for (ModuleType<?, ?> type : EmpiricCore.modules().listenerOrder(event)) {
                    order.add(type.id());
                }
            } catch (IllegalStateException e) {
                EmpiricCommands.send(context, Component.literal(" " + event.id() + "  " + e.getMessage()).withStyle(ChatFormatting.RED));
                continue;
            }
            EmpiricCommands.send(context, Component.literal(" " + event.id()).withStyle(ChatFormatting.AQUA)
                    .append(Component.literal("  " + String.join(" -> ", order)).withStyle(ChatFormatting.GRAY)));
        }
        return events.size();
    }
}
