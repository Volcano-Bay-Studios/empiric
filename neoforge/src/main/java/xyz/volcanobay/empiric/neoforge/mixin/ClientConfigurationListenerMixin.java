package xyz.volcanobay.empiric.neoforge.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.network.Connection;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * When the server sends a player back through configuration, NeoForge starts the new client listener as if the server
 * were vanilla and then refuses it. The connection already negotiated its channels, so the listener keeps the
 * connection type it had.
 */
@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class ClientConfigurationListenerMixin {

    @Shadow(remap = false)
    private ConnectionType connectionType;

    @Shadow(remap = false)
    private boolean initializedConnection;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void empiric$keepConnectionType(Minecraft minecraft, Connection connection, CommonListenerCookie cookie, CallbackInfo ci) {
        if (cookie.connectionType().isNeoForge() && ChannelAttributes.getPayloadSetup(connection) != null) {
            connectionType = cookie.connectionType();
            initializedConnection = true;
        }
    }
}
