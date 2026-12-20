package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import xyz.volcanobay.empiric.content.ContentPackages;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.content.LegacyContentBlock;
import xyz.volcanobay.empiric.content.LegacyContentBlockEntity;
import xyz.volcanobay.empiric.core.content.ContentCategory;
import xyz.volcanobay.empiric.core.content.ContentManifest;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class ContentGameTests {

    private static final String JET = "empiric:debug_jet";

    private ContentGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("content_packages_make_a_manifest", ContentGameTests::packagesMakeManifest),
                test.apply("legacy_content_block_converts", ContentGameTests::legacyBlockConverts),
                test.apply("legacy_content_item_converts", ContentGameTests::legacyItemConverts));
    }

    private static void packagesMakeManifest(GameTestHelper helper) {
        Path root;
        try {
            root = Files.createTempDirectory("empiric-content");
            Path pack = root.resolve("testpack");
            Files.createDirectories(pack.resolve("data/empiric/prototypes"));
            Files.createDirectories(pack.resolve("assets/empiric/textures/block"));
            Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\": {\"description\": \"Test Pack\", \"pack_format\": 48}, \"empiric\": {\"optional\": true}}");
            Files.writeString(pack.resolve("data/empiric/prototypes/test_packaged.json"),
                    "{\"host\": {\"block\": {\"appearance\": \"minecraft:oak_planks\"}}, \"modules\": {\"empiric:test_marker\": {\"label\": \"packaged\"}}}");
            Files.write(pack.resolve("assets/empiric/textures/block/test_packaged.png"), new byte[]{1, 2, 3});
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        ContentPackages.Snapshot snapshot = ContentPackages.scan(List.of(ContentPackages.folder("testpack", root.resolve("testpack"))));
        ContentManifest manifest = snapshot.manifest();
        helper.assertTrue(manifest.files().size() == 1 && manifest.byCategory().containsKey(ContentCategory.TEXTURES), "only the texture should be offered, data never downloads, got " + manifest.files());
        helper.assertTrue(manifest.packs().size() == 1 && manifest.packs().getFirst().id().equals("datapack:testpack"), "the datapack should be the source, got " + manifest.packs());
        helper.assertTrue(manifest.allOptional(), "the pack marks its assets optional");
        helper.assertTrue(snapshot.byHash().containsKey(manifest.files().getFirst().hash()), "the server should be able to send the texture");
        List<String> blocks = manifest.details().get("Blocks");
        helper.assertTrue(blocks != null && blocks.contains("empiric:test_packaged"), "the summary should name the block, got " + manifest.details());
        helper.assertTrue(manifest.hash().equals(ContentPackages.scan(List.of(ContentPackages.folder("testpack", root.resolve("testpack")))).manifest().hash()), "the hash should be stable");
        helper.succeed();
    }

    private static void legacyBlockConverts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        helper.assertTrue(DataHosts.block(JET) != null, JET + " should be a registered block");
        level.setBlockAndUpdate(pos, LegacyContentBlock.Full.REF.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST).setValue(BlockStateProperties.LIT, false));
        CompoundTag tag = new CompoundTag();
        tag.putString("content", JET);
        ((LegacyContentBlockEntity) level.getBlockEntity(pos)).loadCustomOnly(tag, level.registryAccess());
        helper.succeedWhen(() -> {
            BlockState state = level.getBlockState(pos);
            helper.assertTrue(state.getBlock() == DataHosts.block(JET), "the old block should become the data block, got " + state);
            helper.assertTrue(!state.getValue(BlockStateProperties.LIT), "the lit state should carry over, got " + state);
        });
    }

    private static void legacyItemConverts(GameTestHelper helper) {
        CompoundTag components = new CompoundTag();
        components.putString("empiric:content", JET);
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "empiric:content_block");
        tag.putInt("count", 3);
        tag.put("components", components);
        ItemStack stack = ItemStack.parse(helper.getLevel().registryAccess(), tag).orElse(ItemStack.EMPTY);
        helper.assertTrue(stack.getItem() == DataHosts.item(JET) && stack.getCount() == 3, "the old item should become the registered item, got " + stack);
        helper.assertTrue(stack.get(EmpiricDataComponents.CONTENT.get()) == null, "the content id should be dropped, got " + stack.getComponentsPatch());
        helper.succeed();
    }
}
