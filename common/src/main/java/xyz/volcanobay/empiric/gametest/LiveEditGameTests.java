package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.DataBlockItem;
import xyz.volcanobay.empiric.content.replay.RegistryReplay;
import xyz.volcanobay.empiric.content.replay.ReplayEntry;
import xyz.volcanobay.empiric.content.replay.ReplayKinds;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Structural edits while the server runs. A data block rebuilds its states in place, a block is added at runtime, and a
 * removed block turns into air.
 */
final class LiveEditGameTests {

    private static final ResourceLocation EDITED = Empiric.id("test_live_edit");
    private static final ResourceLocation ADDED = Empiric.id("test_live_added");

    private LiveEditGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("live_edit_restructures_block", LiveEditGameTests::restructure),
                test.apply("live_edit_adds_and_removes_block", LiveEditGameTests::addAndRemove));
    }

    private static void restructure(GameTestHelper helper) {
        Block block = BuiltInRegistries.BLOCK.get(EDITED);
        helper.assertTrue(block instanceof DataBlock, "the live edit prototype wasn't registered, found " + block);
        DataBlock data = (DataBlock) block;
        BlockPos pos = new BlockPos(1, 1, 1);
        BlockState before = data.defaultBlockState().setValue(DataBlock.LIT, false);
        helper.setBlock(pos, before);
        helper.assertTrue(!before.hasProperty(DataBlock.FACING), "the block shouldn't face before the edit");
        JsonObject host = data.settings().host().deepCopy();
        host.getAsJsonObject("block").addProperty("facing", true);
        host.getAsJsonObject("block").addProperty("light", 12);
        List<ReplayEntry> changed = RegistryReplay.apply(List.of(entry(EDITED, ReplayKinds.DATA_BLOCK, Registries.BLOCK.location(), host)));
        helper.assertTrue(changed.size() == 1, "the edit should change one entry, changed " + changed);
        helper.assertTrue(BuiltInRegistries.BLOCK.get(EDITED) == data, "the block should be rebuilt in place");
        BlockState after = helper.getBlockState(pos);
        helper.assertTrue(after.getBlock() == data && after.hasProperty(DataBlock.FACING), "the placed block should face after the edit, is " + after);
        helper.assertTrue(!after.getValue(DataBlock.LIT), "the placed block should stay unlit");
        int id = Block.getId(after);
        helper.assertTrue(id >= 0 && Block.stateById(id) == after, "the new state should have an id, got " + id);
        helper.assertTrue(data.defaultBlockState().setValue(DataBlock.LIT, true).getLightEmission() == 12, "the lit block should glow 12 after the edit");
        helper.assertTrue(RegistryReplay.apply(List.of(entry(EDITED, ReplayKinds.DATA_BLOCK, Registries.BLOCK.location(), host))).isEmpty(),
                "applying the same data again shouldn't change anything");
        helper.succeed();
    }

    private static void addAndRemove(GameTestHelper helper) {
        JsonObject block = new JsonObject();
        block.addProperty("appearance", "minecraft:gold_block");
        JsonObject host = new JsonObject();
        host.add("block", block);
        host.add("item", new JsonObject());
        RegistryReplay.apply(List.of(entry(ADDED, ReplayKinds.DATA_BLOCK, Registries.BLOCK.location(), host),
                entry(ADDED, ReplayKinds.DATA_BLOCK_ITEM, Registries.ITEM.location(), host)));
        Block added = BuiltInRegistries.BLOCK.get(ADDED);
        helper.assertTrue(added instanceof DataBlock, "the block added at runtime wasn't registered, found " + added);
        helper.assertTrue(BuiltInRegistries.ITEM.get(ADDED) instanceof DataBlockItem, "the block added at runtime has no item");
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, added.defaultBlockState());
        helper.assertTrue(Block.getId(helper.getBlockState(pos)) >= 0, "the added block's states should have ids");
        helper.assertTrue(RegistryReplay.remove(ADDED) > 0, "removing the added block should mark its entries");
        helper.assertTrue(helper.getBlockState(pos).isAir(), "the removed block should turn into air, is " + helper.getBlockState(pos));
        helper.succeed();
    }

    private static ReplayEntry entry(ResourceLocation id, ResourceLocation kind, ResourceLocation registry, JsonObject host) {
        JsonObject data = new JsonObject();
        data.add("host", host);
        data.add("modules", new JsonObject());
        return new ReplayEntry(registry, id, kind, data);
    }
}
