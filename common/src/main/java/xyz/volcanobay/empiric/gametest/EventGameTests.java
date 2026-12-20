package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.api.event.UseBlockEvent;
import xyz.volcanobay.empiric.api.event.UseEntityEvent;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.module.SpatialModuleType;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.Subscribe;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class EventGameTests {

    static SpatialModuleType<UseCounter, BlockAttachment, BlockPos> COUNTER;
    static SpatialModuleType<UseLock, BlockAttachment, BlockPos> LOCK;
    static HolderModuleType<EntityLock, EntityAttachment, Entity> ENTITY_LOCK;

    private EventGameTests() {
    }

    static void register(ModuleSystem modules) {
        COUNTER = modules.register(SpatialModuleType.BLOCK.builder(Empiric.id("test_use_counter"), UseCounter.class, UseCounter::new).build());
        LOCK = modules.register(SpatialModuleType.BLOCK.builder(Empiric.id("test_use_lock"), UseLock.class, UseLock::new).build());
        ENTITY_LOCK = modules.register(HolderModuleType.ENTITY.builder(Empiric.id("test_entity_lock"), EntityLock.class, EntityLock::new).build());
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, COUNTER);
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, LOCK);
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, ENTITY_LOCK);
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("event_use_block", EventGameTests::useBlock),
                test.apply("event_use_entity", EventGameTests::useEntity));
    }

    private static void useBlock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        BlockAttachment block = BlockAttachment.get(level, pos);
        UseCounter counter = COUNTER.attach(block);
        UseLock lock = LOCK.attach(block);
        ServerPlayer player = TestPlayers.mock(helper, GameType.SURVIVAL);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        InteractionResult open = player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(counter.uses == 1, "an unlocked use should reach the counter, got " + counter.uses);
        helper.assertTrue(open != InteractionResult.CONSUME, "an unlocked use shouldn't be consumed");
        lock.locked = true;
        InteractionResult locked = player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(locked == InteractionResult.CONSUME, "a locked use should be consumed, got " + locked);
        helper.assertTrue(counter.uses == 1, "the lock runs first and stops the counter, got " + counter.uses);
        COUNTER.detach(block);
        LOCK.detach(block);
        player.discard();
        helper.succeed();
    }

    private static void useEntity(GameTestHelper helper) {
        Entity pig = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
        EntityLock lock = ENTITY_LOCK.attach(EntityAttachment.of(pig));
        ServerPlayer player = TestPlayers.mock(helper, GameType.SURVIVAL);
        InteractionResult result = player.interactOn(pig, InteractionHand.MAIN_HAND);
        helper.assertTrue(result == InteractionResult.SUCCESS, "the entity lock should consume the use, got " + result);
        helper.assertTrue(lock.uses == 1, "the lock should see one use, got " + lock.uses);
        player.discard();
        pig.discard();
        helper.succeed();
    }

    public static class UseCounter extends Module<BlockAttachment> {

        int uses;

        @Subscribe(after = "empiric:test_use_lock")
        void count(UseBlockEvent event) {
            uses++;
        }
    }

    public static class UseLock extends Module<BlockAttachment> {

        boolean locked;

        @Subscribe
        void check(UseBlockEvent event) {
            if (locked) {
                event.consume(InteractionResult.CONSUME);
            }
        }
    }

    public static class EntityLock extends Module<EntityAttachment> {

        int uses;

        @Subscribe
        void check(UseEntityEvent event) {
            uses++;
            event.consume(InteractionResult.SUCCESS);
        }
    }
}
