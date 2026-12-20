package xyz.volcanobay.empiric.command;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.api.sound.ProceduralSound;
import xyz.volcanobay.empiric.api.sound.ServerSound;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.networking.packet.SoundDebugS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundEditorS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundMusicS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundStopS2CPacket;

import java.util.ArrayList;
import java.util.List;

public final class SoundCommands {

    private static final SuggestionProvider<CommandSourceStack> SOUNDS = (context, builder) ->
            SharedSuggestionProvider.suggest(EmpiricSounds.DEFINITIONS.definitions().keySet(), builder);

    private static final SuggestionProvider<CommandSourceStack> MUSIC = (context, builder) -> {
        List<String> ids = new ArrayList<>();
        for (DataEntry<MusicSong> entry : EmpiricSounds.MUSIC.entries()) {
            ids.add(entry.id());
        }
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    private SoundCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("sound")
                .then(Commands.literal("play").then(Commands.argument("sound", ResourceLocationArgument.id()).suggests(SOUNDS)
                        .executes(context -> play(context, context.getSource().getPosition()))
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                .executes(context -> play(context, Vec3Argument.getVec3(context, "pos"))))))
                .then(Commands.literal("set").then(Commands.argument("voice", IntegerArgumentType.integer(1))
                        .then(Commands.argument("input", StringArgumentType.string())
                                .then(Commands.argument("value", FloatArgumentType.floatArg())
                                        .executes(SoundCommands::set)))))
                .then(Commands.literal("stop")
                        .executes(SoundCommands::stopAll)
                        .then(Commands.argument("voice", IntegerArgumentType.integer(1))
                                .executes(SoundCommands::stop)))
                .then(Commands.literal("editor")
                        .executes(context -> editor(context, ""))
                        .then(Commands.argument("sound", ResourceLocationArgument.id()).suggests(SOUNDS)
                                .executes(context -> editor(context, ResourceLocationArgument.getId(context, "sound").toString()))))
                .then(Commands.literal("music")
                        .then(Commands.literal("play").then(Commands.argument("piece", ResourceLocationArgument.id())
                                .suggests(MUSIC)
                                .executes(context -> music(context, new SoundMusicS2CPacket(ResourceLocationArgument.getId(context, "piece").toString(), "", 0), "Playing music"))))
                        .then(Commands.literal("stop")
                                .executes(context -> music(context, new SoundMusicS2CPacket("", "", 0), "Stopped music")))
                        .then(Commands.literal("state").then(Commands.argument("name", StringArgumentType.string())
                                .then(Commands.argument("value", FloatArgumentType.floatArg())
                                        .executes(context -> music(context, new SoundMusicS2CPacket("", StringArgumentType.getString(context, "name"), FloatArgumentType.getFloat(context, "value")), "Set music state"))))))
                .then(Commands.literal("list").executes(context -> debug(context, true)))
                .then(Commands.literal("budget").executes(context -> debug(context, false)));
    }

    private static int play(CommandContext<CommandSourceStack> context, Vec3 position) throws CommandSyntaxException {
        ProceduralSound sound = ProceduralSound.of(ResourceLocationArgument.getId(context, "sound"));
        ServerSound playing = sound.at(new Vector3d(position.x, position.y, position.z)).send(context.getSource().getLevel());
        context.getSource().sendSuccess(() -> Component.literal("Playing " + sound.id() + " as voice " + playing.id()), false);
        return playing.id();
    }

    private static int music(CommandContext<CommandSourceStack> context, SoundMusicS2CPacket packet, String done) throws CommandSyntaxException {
        PacketTarget.player(context.getSource().getPlayerOrException()).send(packet);
        context.getSource().sendSuccess(() -> Component.literal(done), false);
        return 1;
    }

    private static PacketTarget levelTarget(CommandContext<CommandSourceStack> context) {
        return PacketTarget.level(context.getSource().getLevel());
    }

    private static int set(CommandContext<CommandSourceStack> context) {
        int voice = IntegerArgumentType.getInteger(context, "voice");
        String input = StringArgumentType.getString(context, "input");
        float value = FloatArgumentType.getFloat(context, "value");
        new ServerSound(voice, levelTarget(context)).set(input, value);
        context.getSource().sendSuccess(() -> Component.literal("Set " + input + " to " + value + " on voice " + voice), false);
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> context) {
        int voice = IntegerArgumentType.getInteger(context, "voice");
        new ServerSound(voice, levelTarget(context)).stop();
        context.getSource().sendSuccess(() -> Component.literal("Stopped voice " + voice), false);
        return 1;
    }

    private static int stopAll(CommandContext<CommandSourceStack> context) {
        levelTarget(context).send(new SoundStopS2CPacket(SoundStopS2CPacket.ALL));
        context.getSource().sendSuccess(() -> Component.literal("Stopped all procedural sounds"), false);
        return 1;
    }

    private static int editor(CommandContext<CommandSourceStack> context, String sound) throws CommandSyntaxException {
        PacketTarget.player(context.getSource().getPlayerOrException()).send(new SoundEditorS2CPacket(sound));
        return 1;
    }

    private static int debug(CommandContext<CommandSourceStack> context, boolean listVoices) throws CommandSyntaxException {
        PacketTarget.player(context.getSource().getPlayerOrException()).send(new SoundDebugS2CPacket(listVoices));
        return 1;
    }
}
