package xyz.volcanobay.empiric.mixin.content;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.config.SynchronizeRegistriesTask;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.content.replay.ReplaySyncServer;
import xyz.volcanobay.empiric.mixin.ServerCommonPacketListenerAccessor;

import java.util.Queue;

/**
 * A player sent back through configuration after a structural edit gets the replay and the registry sync again, so
 * the client learns the new entries and their ids before it rejoins the world.
 */
@Mixin(ServerConfigurationPacketListenerImpl.class)
public abstract class ServerConfigurationListenerMixin {

    @Shadow
    @Final
    private Queue<ConfigurationTask> configurationTasks;

    @Shadow
    private SynchronizeRegistriesTask synchronizeRegistriesTask;

    @Inject(method = "returnToWorld", at = @At("HEAD"))
    private void empiric$replayAgain(CallbackInfo ci) {
        ServerConfigurationPacketListenerImpl listener = (ServerConfigurationPacketListenerImpl) (Object) this;
        if (!ReplaySyncServer.reconfiguring(listener)) {
            return;
        }
        MinecraftServer server = ((ServerCommonPacketListenerAccessor) listener).empiric$server();
        ReplaySyncServer.configure(listener, configurationTasks::add);
        ReplaySyncServer.loaderRegistrySync(listener, configurationTasks::add);
        synchronizeRegistriesTask = new SynchronizeRegistriesTask(server.getResourceManager().listPacks().flatMap(pack -> pack.location().knownPackInfo().stream()).toList(), server.registries());
        configurationTasks.add(synchronizeRegistriesTask);
    }
}
