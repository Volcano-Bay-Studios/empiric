package xyz.volcanobay.empiric.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Mock players for game tests. Same as {@link GameTestHelper#makeMockServerPlayerInLevel()}
 */
public final class TestPlayers {

    private static Consumer<Connection> setup = connection -> {
    };

    private TestPlayers() {
    }

    public static void setup(Consumer<Connection> setup) {
        TestPlayers.setup = setup;
    }

    public static ServerPlayer mock(GameTestHelper helper) {
        return mock(helper, null);
    }

    /**
     * @param mode The game mode the player is in; null for a creative player that still reports survival abilities
     */
    public static ServerPlayer mock(GameTestHelper helper, @Nullable GameType mode) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return mode == null || mode == GameType.CREATIVE;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        setup.accept(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        if (mode != null) {
            player.setGameMode(mode);
        }
        return player;
    }

    /**
     * Gives the player a connection that keeps the custom payloads sent to it, in order, and sends nothing.
     */
    public static List<CustomPacketPayload> capture(ServerPlayer player) {
        List<CustomPacketPayload> sent = new ArrayList<>();
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new ServerGamePacketListenerImpl(player.server, connection, player, CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override
            public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    sent.add(custom.payload());
                }
            }
        };
        return sent;
    }
}
