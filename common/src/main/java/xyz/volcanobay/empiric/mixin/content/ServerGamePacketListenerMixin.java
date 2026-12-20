package xyz.volcanobay.empiric.mixin.content;

import net.minecraft.network.protocol.game.ServerboundConfigurationAcknowledgedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.content.replay.ReplaySyncServer;
import xyz.volcanobay.empiric.mixin.ServerCommonPacketListenerAccessor;

/**
 * Vanilla leaves a player it sent back to configuration waiting there. A player empiric sent back goes through its
 * tasks and returns to the world.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerMixin {

    @Inject(method = "handleConfigurationAcknowledged", at = @At("RETURN"))
    private void empiric$resume(ServerboundConfigurationAcknowledgedPacket packet, CallbackInfo ci) {
        ServerCommonPacketListenerAccessor accessor = (ServerCommonPacketListenerAccessor) this;
        if (accessor.empiric$connection().getPacketListener() instanceof ServerConfigurationPacketListenerImpl listener && ReplaySyncServer.isReconfiguring(listener)) {
            MinecraftServer server = accessor.empiric$server();
            server.execute(listener::returnToWorld);
        }
    }
}
