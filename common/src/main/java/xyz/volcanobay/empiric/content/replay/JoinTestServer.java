package xyz.volcanobay.empiric.content.replay;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import xyz.volcanobay.empiric.Empiric;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The server half of the join test, which checks that a real client gets runtime registry entries while joining and
 * again after a reconfigure. It only runs when the server's folder holds an {@code empiric-join-test} file, and it
 * stops the server when the client leaves or after four minutes.
 */
public final class JoinTestServer {

    public static final String MARKER = "empiric-join-test";
    public static final ResourceLocation FIRST = Empiric.id("join_test_first");
    public static final ResourceLocation SECOND = Empiric.id("join_test_second");
    public static final ResourceLocation ENTITY = Empiric.id("join_test_entity");
    private static final int TIMEOUT = 4 * 60 * 20;

    private static Boolean enabled;
    private static int ticks;
    private static int stage;
    private static int stageTicks;
    private static ServerPlayer seen;

    private JoinTestServer() {
    }

    public static boolean enabled() {
        if (enabled == null) {
            enabled = Files.exists(Path.of(MARKER));
        }
        return enabled;
    }

    public static BlockPos firstPos(BlockPos spawn) {
        return spawn.offset(1, 3, 0);
    }

    public static BlockPos secondPos(BlockPos spawn) {
        return spawn.offset(-1, 3, 0);
    }

    public static List<ReplayEntry> block(ResourceLocation id, int light) {
        JsonObject blockData = new JsonObject();
        blockData.addProperty("light", light);
        JsonObject itemData = new JsonObject();
        itemData.addProperty("block", id.toString());
        return List.of(new ReplayEntry(Registries.BLOCK.location(), id, ReplayKinds.BLOCK, blockData),
                new ReplayEntry(Registries.ITEM.location(), id, ReplayKinds.BLOCK_ITEM, itemData));
    }

    public static void tick(MinecraftServer server) {
        if (!server.isDedicatedServer() || !enabled()) {
            return;
        }
        ticks++;
        stageTicks++;
        if (ticks == 1) {
            RegistryReplay.apply(block(FIRST, 9));
            RegistryReplay.apply(List.of(new ReplayEntry(Registries.ENTITY_TYPE.location(), ENTITY, ReplayKinds.ENTITY, new JsonObject())));
            Empiric.LOGGER.info("[join test] registered the first entries, waiting for a player");
        }
        if (ticks > TIMEOUT) {
            Empiric.LOGGER.error("[join test] timed out at stage {}", stage);
            server.halt(false);
            return;
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        ServerLevel level = server.overworld();
        BlockPos spawn = level.getSharedSpawnPos();
        if (stage == 0 && !players.isEmpty()) {
            seen = players.getFirst();
            level.setBlockAndUpdate(firstPos(spawn), BuiltInRegistries.BLOCK.get(FIRST).defaultBlockState());
            next(1, "placed the first block");
        } else if (stage == 1 && stageTicks > 200) {
            RegistryReplay.apply(block(SECOND, 4));
            int sent = ReplaySyncServer.reconfigure(server);
            next(2, "registered the second block and sent " + sent + " players back through joining");
        } else if (stage == 2 && !players.isEmpty() && players.getFirst() != seen) {
            level.setBlockAndUpdate(secondPos(spawn), BuiltInRegistries.BLOCK.get(SECOND).defaultBlockState());
            next(3, "the player is back, placed the second block");
        } else if (stage >= 3 && players.isEmpty()) {
            Empiric.LOGGER.info("[join test] the player left, stopping");
            server.halt(false);
        }
    }

    private static void next(int nextStage, String message) {
        stage = nextStage;
        stageTicks = 0;
        Empiric.LOGGER.info("[join test] {}", message);
    }
}
