package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import xyz.volcanobay.empiric.content.replay.RegistryReplay;
import xyz.volcanobay.empiric.content.replay.ReplayEntry;
import xyz.volcanobay.empiric.content.replay.ReplayKinds;
import xyz.volcanobay.empiric.mixin.content.MappedRegistryAccessor;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class ReplayGameTests {

    private static final ResourceLocation BLOCK = ResourceLocation.parse("empiric:test_replay_block");
    private static final ResourceLocation ENTITY = ResourceLocation.parse("empiric:test_replay_entity");
    private static final ResourceLocation COMMAND_BLOCK = ResourceLocation.parse("empiric:test_replay_command");

    private ReplayGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("replay_registers_real_entries_at_runtime", ReplayGameTests::registersAtRuntime),
                test.apply("replay_removed_entries_turn_into_air", ReplayGameTests::removedTurnIntoAir),
                test.apply("replay_command_registers_and_lists", ReplayGameTests::command));
    }

    private static List<ReplayEntry> entries() {
        JsonObject blockData = new JsonObject();
        blockData.addProperty("light", 7);
        JsonObject itemData = new JsonObject();
        itemData.addProperty("block", BLOCK.toString());
        return List.of(
                new ReplayEntry(Registries.BLOCK.location(), BLOCK, ReplayKinds.BLOCK, blockData),
                new ReplayEntry(Registries.ITEM.location(), BLOCK, ReplayKinds.BLOCK_ITEM, itemData),
                new ReplayEntry(Registries.ENTITY_TYPE.location(), ENTITY, ReplayKinds.ENTITY, new JsonObject()));
    }

    private static void registersAtRuntime(GameTestHelper helper) {
        RegistryReplay.apply(entries());
        Block block = BuiltInRegistries.BLOCK.get(BLOCK);
        Item item = BuiltInRegistries.ITEM.get(BLOCK);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ENTITY);
        helper.assertTrue(block != Blocks.AIR && BuiltInRegistries.BLOCK.getKey(block).equals(BLOCK), "the block should be registered, got " + block);
        helper.assertTrue(BuiltInRegistries.ITEM.containsKey(BLOCK) && block.asItem() == item, "the block item should be registered and linked, got " + item);
        helper.assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(ENTITY), "the entity type should be registered");
        for (MappedRegistry<?> registry : List.of((MappedRegistry<?>) BuiltInRegistries.BLOCK, (MappedRegistry<?>) BuiltInRegistries.ITEM, (MappedRegistry<?>) BuiltInRegistries.ENTITY_TYPE)) {
            helper.assertTrue(((MappedRegistryAccessor<?>) registry).empiric$frozen(), registry.key().location() + " should be frozen again");
        }
        BlockState state = block.defaultBlockState();
        int stateId = Block.getId(state);
        helper.assertTrue(stateId > 0 && Block.stateById(stateId) == state, "the block's state should have a network id, got " + stateId);
        int expected = 0;
        for (Block each : BuiltInRegistries.BLOCK) {
            for (BlockState eachState : each.getStateDefinition().getPossibleStates()) {
                if (Block.getId(eachState) != expected) {
                    helper.fail(eachState + " should have state id " + expected + " in registry order, got " + Block.getId(eachState));
                }
                expected++;
            }
        }
        helper.assertTrue(Block.BLOCK_STATE_REGISTRY.size() == expected, "the state ids should be compact, got " + Block.BLOCK_STATE_REGISTRY.size() + " for " + expected + " states");
        helper.assertTrue(RegistryReplay.apply(entries()).isEmpty(), "replaying again should add nothing");

        BlockPos pos = new BlockPos(1, 2, 1);
        BlockPos absolute = helper.absolutePos(pos);
        ServerLevel level = helper.getLevel();
        helper.assertTrue(run(level, "setblock " + at(absolute) + " " + BLOCK) == 1, "setblock should place the runtime block");
        helper.assertBlockPresent(block, pos);
        helper.assertTrue(level.getLightEmission(absolute) == 7, "the runtime block should glow at 7, got " + level.getLightEmission(absolute));
        helper.assertTrue(!new ItemStack(item).isEmpty(), "a stack of the runtime item should not be empty");
        helper.assertTrue(run(level, "summon " + ENTITY + " " + at(absolute.above())) == 1, "summon should spawn the runtime entity");
        helper.assertTrue(!level.getEntities(type, new AABB(absolute).inflate(2), entity -> true).isEmpty(), "the runtime entity should exist");
        helper.succeed();
    }

    private static void removedTurnIntoAir(GameTestHelper helper) {
        RegistryReplay.apply(entries());
        Block block = BuiltInRegistries.BLOCK.get(BLOCK);
        Item item = BuiltInRegistries.ITEM.get(BLOCK);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ENTITY);
        BlockPos pos = new BlockPos(1, 2, 1);
        BlockPos absolute = helper.absolutePos(pos);
        ServerLevel level = helper.getLevel();
        helper.setBlock(pos, block);
        Entity entity = type.create(level);
        helper.assertTrue(entity != null, "the runtime entity should be creatable");
        entity.moveTo(absolute.getX() + 0.5, absolute.getY() + 1, absolute.getZ() + 0.5);
        level.addFreshEntity(entity);
        ItemStack stack = new ItemStack(item);
        try {
            helper.assertTrue(RegistryReplay.remove(BLOCK) == 2, "removing should mark the block and its item");
            helper.assertTrue(RegistryReplay.remove(ENTITY) == 1, "removing should mark the entity type");
            helper.assertBlockPresent(Blocks.AIR, pos);
            helper.assertTrue(stack.isEmpty(), "a stack of a removed item should count as empty");
            helper.assertTrue(entity.isRemoved(), "an entity of a removed type should be discarded");
        } finally {
            RegistryReplay.apply(entries());
        }
        helper.assertTrue(!RegistryReplay.isRemoved(block) && !stack.isEmpty(), "replaying again should bring the entries back");
        helper.succeed();
    }

    private static void command(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.assertTrue(run(level, "empiric replay block " + COMMAND_BLOCK + " 3") >= 0, "the replay command should run");
        helper.assertTrue(BuiltInRegistries.BLOCK.containsKey(COMMAND_BLOCK) && BuiltInRegistries.ITEM.containsKey(COMMAND_BLOCK), "the command should register a block and its item");
        helper.assertTrue(run(level, "empiric replay") >= 2, "the list should show the entries");
        helper.succeed();
    }

    private static int run(ServerLevel level, String command) {
        CommandSourceStack source = level.getServer().createCommandSourceStack().withLevel(level).withPermission(4).withSuppressedOutput();
        try {
            return level.getServer().getCommands().getDispatcher().execute(command, source);
        } catch (CommandSyntaxException | RuntimeException e) {
            return -1;
        }
    }

    private static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
