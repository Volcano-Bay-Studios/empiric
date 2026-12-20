package xyz.volcanobay.empiric.neoforge.mixin;

import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.neoforged.neoforge.network.ConfigurationInitialization;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.content.replay.ReplaySyncServer;
import xyz.volcanobay.empiric.networking.packet.ReplayPackets;

import java.util.function.Consumer;

/**
 * Queues the registry replay ahead of NeoForge's registry id sync, so the client has the entries before ids arrive.
 */
@Mixin(value = ConfigurationInitialization.class, remap = false)
public abstract class ConfigurationInitializationMixin {

    @Inject(method = "configureEarlyTasks", at = @At("HEAD"))
    private static void empiric$replayFirst(ServerConfigurationPacketListener listener, Consumer<ConfigurationTask> tasks, CallbackInfo ci) {
        if (listener instanceof ServerConfigurationPacketListenerImpl impl && listener.hasChannel(ReplayPackets.Entries.TYPE)) {
            ReplaySyncServer.configure(impl, tasks);
        }
    }
}
