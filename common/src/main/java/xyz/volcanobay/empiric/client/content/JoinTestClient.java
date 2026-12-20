package xyz.volcanobay.empiric.client.content;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.content.replay.JoinTestServer;
import xyz.volcanobay.empiric.mixin.client.content.BlockModelShaperAccessor;

import java.util.ArrayList;
import java.util.List;

/**
 * The client half of the join test. With an {@code empiric-join-test} file in the game folder, the client joins
 * {@code localhost}, checks the server's runtime entries before and after a reconfigure, logs PASS or FAIL and quits.
 */
public final class JoinTestClient {

    private static final int TIMEOUT = 3 * 60 * 20;
    private static final int WAIT = 20 * 20;

    private static int ticks;
    private static int stage;
    private static int stageTicks;
    private static final List<String> FAILURES = new ArrayList<>();

    private JoinTestClient() {
    }

    public static void tick() {
        if (!JoinTestServer.enabled() || stage == 99) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ticks++;
        stageTicks++;
        if (ticks > TIMEOUT) {
            FAILURES.add("timed out at stage " + stage);
            finish(minecraft);
            return;
        }
        switch (stage) {
            case 0 -> {
                if (minecraft.level == null && minecraft.screen != null && !(minecraft.screen instanceof ConnectScreen) && minecraft.getOverlay() == null && stageTicks > 40) {
                    ConnectScreen.startConnecting(minecraft.screen, minecraft, ServerAddress.parseString("localhost:25565"), new ServerData("join test", "localhost:25565", ServerData.Type.OTHER), false, null);
                    next(1);
                }
            }
            case 1 -> {
                if (inWorld(minecraft) && check(minecraft, JoinTestServer.FIRST, JoinTestServer.firstPos(minecraft.level.getSharedSpawnPos()), stageTicks > WAIT)) {
                    checkEntity(minecraft);
                    Empiric.LOGGER.info("[join test] first join checked, waiting for the reconfigure");
                    next(2);
                }
            }
            case 2 -> {
                if (minecraft.level == null) {
                    next(3);
                } else if (stageTicks > WAIT) {
                    FAILURES.add("the server never sent us back through joining");
                    finish(minecraft);
                }
            }
            case 3 -> {
                if (inWorld(minecraft) && check(minecraft, JoinTestServer.SECOND, JoinTestServer.secondPos(minecraft.level.getSharedSpawnPos()), stageTicks > WAIT)) {
                    if (!BuiltInRegistries.BLOCK.containsKey(JoinTestServer.FIRST)) {
                        FAILURES.add("the first block is gone after the reconfigure");
                    }
                    finish(minecraft);
                }
            }
            default -> {
            }
        }
    }

    private static boolean inWorld(Minecraft minecraft) {
        return minecraft.level != null && minecraft.player != null && minecraft.screen == null;
    }

    /**
     * @return true once the block showed up in the world, or once {@code giveUp} and the failure is recorded
     */
    private static boolean check(Minecraft minecraft, ResourceLocation id, BlockPos pos, boolean giveUp) {
        if (!BuiltInRegistries.BLOCK.containsKey(id) || !BuiltInRegistries.ITEM.containsKey(id)) {
            FAILURES.add(id + " is not registered on the client");
            return true;
        }
        Block block = BuiltInRegistries.BLOCK.get(id);
        if (!minecraft.level.getBlockState(pos).is(block)) {
            if (giveUp) {
                FAILURES.add(id + " never showed up at " + pos.toShortString() + ", found " + minecraft.level.getBlockState(pos));
                return true;
            }
            return false;
        }
        if (!((BlockModelShaperAccessor) minecraft.getModelManager().getBlockModelShaper()).empiric$models().containsKey(block.defaultBlockState())) {
            FAILURES.add(id + " has no baked model");
        }
        if (minecraft.level.getLightEmission(pos) != block.defaultBlockState().getLightEmission()) {
            FAILURES.add(id + " gives the wrong light");
        }
        return true;
    }

    private static void checkEntity(Minecraft minecraft) {
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(JoinTestServer.ENTITY)) {
            FAILURES.add("the entity type is not registered on the client");
            return;
        }
        Entity entity = BuiltInRegistries.ENTITY_TYPE.get(JoinTestServer.ENTITY).create(minecraft.level);
        if (entity == null || minecraft.getEntityRenderDispatcher().getRenderer(entity) == null) {
            FAILURES.add("the entity type has no renderer");
        }
    }

    private static void next(int nextStage) {
        stage = nextStage;
        stageTicks = 0;
    }

    private static void finish(Minecraft minecraft) {
        stage = 99;
        if (FAILURES.isEmpty()) {
            Empiric.LOGGER.info("[join test] PASS");
        } else {
            Empiric.LOGGER.error("[join test] FAIL: {}", String.join("; ", FAILURES));
        }
        minecraft.stop();
    }
}
