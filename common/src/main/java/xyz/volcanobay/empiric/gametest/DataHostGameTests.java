package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.DataBlockItem;
import xyz.volcanobay.empiric.api.content.DataEntity;
import xyz.volcanobay.empiric.api.content.DataSpawnItem;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.module.SpatialModuleType;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.module.HoldMode;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.part.module.Slots;
import xyz.volcanobay.empiric.api.part.module.Support;
import xyz.volcanobay.empiric.api.event.BlockEvents;
import xyz.volcanobay.empiric.api.event.EntityEvents;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.content.DataTabs;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.Subscribe;
import xyz.volcanobay.empiric.core.content.ContentCategory;
import xyz.volcanobay.empiric.core.content.ContentFile;
import xyz.volcanobay.empiric.core.content.ContentManifest;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Prototypes in empiric's own data registered as real blocks and entities at startup, whose vanilla hooks reach their
 * modules. The test prototypes name test modules, so they only register on a game test server.
 */
final class DataHostGameTests {

    static final ResourceLocation BLOCK = Empiric.id("test_data_block");
    static final ResourceLocation ENTITY = Empiric.id("test_data_entity");
    static final ResourceLocation PART = Empiric.id("test_data_part");

    static SpatialModuleType<HookModule, BlockAttachment, BlockPos> BLOCK_HOOKS;
    static HolderModuleType<EntityHooks, EntityAttachment, Entity> ENTITY_HOOKS;

    private DataHostGameTests() {
    }

    static void register(ModuleSystem modules) {
        BLOCK_HOOKS = modules.register(SpatialModuleType.BLOCK.builder(Empiric.id("test_block_hooks"), HookModule.class, HookModule::new).build());
        ENTITY_HOOKS = modules.register(HolderModuleType.ENTITY.builder(Empiric.id("test_entity_hooks"), EntityHooks.class, EntityHooks::new).build());
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, BLOCK_HOOKS);
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, ENTITY_HOOKS);
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("data_block_registered", DataHostGameTests::blockRegistered),
                test.apply("data_block_hooks", DataHostGameTests::blockHooks),
                test.apply("data_entity_hooks", DataHostGameTests::entityHooks),
                test.apply("data_part_registered", DataHostGameTests::partRegistered),
                test.apply("network_member_module", DataHostGameTests::networkMember),
                test.apply("manifest_without_installed", DataHostGameTests::manifestWithout),
                test.apply("creative_tab_allocations", DataHostGameTests::creativeTabAllocations));
    }

    private static void creativeTabAllocations(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), false, level.registryAccess());
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        CreativeModeTab opBlocks = BuiltInRegistries.CREATIVE_MODE_TAB.get(ResourceLocation.withDefaultNamespace("op_blocks"));
        Item debugFire = BuiltInRegistries.ITEM.get(Empiric.id("debug_fire"));
        helper.assertTrue(opBlocks.getDisplayItems().stream().anyMatch(stack -> stack.is(debugFire)), "the operator tab should list the debug fire");
        JsonObject json = new JsonObject();
        json.addProperty("title", "itemGroup.empiric.content");
        json.addProperty("icon", "minecraft:diamond");
        CreativeModeTab made = DataTabs.create(Empiric.id("x"), json);
        helper.assertTrue(made.getIconItem().is(Items.DIAMOND), "the data tab should use its icon, got " + made.getIconItem());
        helper.succeed();
    }

    private static void partRegistered(GameTestHelper helper) {
        PartType type = PartTypes.get(PART);
        helper.assertTrue(type != null, "the test prototype wasn't registered as a part type");
        helper.assertTrue(type.width() == 6 && type.height() == 3 && type.depth() == 6, "the part should be 6x3x6, got " + type.width() + "x" + type.height() + "x" + type.depth());
        Support support = PartModules.SUPPORT.get(type);
        helper.assertTrue(support != null && support.top() == 3, "the part should support at height 3, got " + support);
        helper.assertTrue(PartModules.SOLID.get(type) != null, "the part should be solid");
        helper.assertTrue(PartModules.ROTATABLE.get(type) == null, "the part shouldn't be rotatable");
        Slots slots = PartModules.SLOTS.get(type);
        helper.assertTrue(slots != null && slots.slots.size() == 2, "the part should have two slots from data, got " + slots);
        SlotSpec tray = slots.get("tray");
        helper.assertTrue(tray != null && tray.kind == SlotKind.BAY && tray.hold == HoldMode.LATCHED && tray.capacity == 0
                && tray.width == 4 && tray.accepts.equals(List.of("#minecraft:planks", "empiric:test_data_part")), "the tray slot didn't read from data");
        SlotSpec rack = slots.get("rack");
        helper.assertTrue(rack != null && rack.unitHeight == 2 && rack.capacity == 1 && rack.hold == HoldMode.FRICTION, "the rack slot didn't read from data");
        Item item = BuiltInRegistries.ITEM.get(PART);
        helper.assertTrue(item instanceof PartItem part && part.type() == type, "the part's item should place the part type, found " + item);
        helper.assertTrue(type.item() == item, "the part type should know its item");
        helper.assertTrue(DataHosts.isRegistered(PART.toString()), "the data hosts don't list the test part");
        helper.succeed();
    }

    private static void blockRegistered(GameTestHelper helper) {
        Block block = BuiltInRegistries.BLOCK.get(BLOCK);
        helper.assertTrue(block instanceof DataBlock, "the test prototype wasn't registered as a block, found " + block);
        helper.assertTrue(DataHosts.isRegistered(BLOCK.toString()), "the data hosts don't list the test block");
        Item item = BuiltInRegistries.ITEM.get(BLOCK);
        helper.assertTrue(item instanceof DataBlockItem, "the test block has no data block item, found " + item);
        helper.assertTrue(item.getDefaultMaxStackSize() == 16, "the item should stack to 16, got " + item.getDefaultMaxStackSize());
        BlockState state = block.defaultBlockState();
        helper.assertTrue(state.hasProperty(DataBlock.FACING) && state.hasProperty(DataBlock.LIT), "the test block should face and light, has " + state.getProperties());
        helper.assertTrue(state.getLightEmission() == 9, "the lit block should glow 9, got " + state.getLightEmission());
        helper.assertTrue(state.setValue(DataBlock.LIT, false).getLightEmission() == 0, "the unlit block shouldn't glow");
        helper.assertTrue(BuiltInRegistries.BLOCK.get(Empiric.id("debug_jet")) instanceof DataBlock, "the debug jet prototype wasn't registered");
        helper.succeed();
    }

    private static void blockHooks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(pos, BuiltInRegistries.BLOCK.get(BLOCK).defaultBlockState());
        HookModule hooks = BLOCK_HOOKS.get(BlockAttachment.get(level, pos));
        helper.assertTrue(hooks != null, "the prototype's module didn't attach to the placed data block");
        hooks.placed = 0;
        level.setBlockAndUpdate(pos.east(), Blocks.STONE.defaultBlockState());
        helper.assertTrue(hooks.neighbors > 0, "the data block didn't hear its neighbour change");
        helper.assertTrue(level.getSignal(pos, Direction.NORTH) == 7, "the data block should give power 7, got " + level.getSignal(pos, Direction.NORTH));
        int output = level.getBlockState(pos).getAnalogOutputSignal(level, pos);
        helper.assertTrue(output == 5, "a comparator should read 5, got " + output);
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        helper.assertTrue(hooks.removed == 1, "the data block's removal should be raised once, got " + hooks.removed);
        level.setBlockAndUpdate(pos.east(), Blocks.AIR.defaultBlockState());
        helper.succeed();
    }

    private static void networkMember(GameTestHelper helper) {
        BlockState block = BuiltInRegistries.BLOCK.get(BLOCK).defaultBlockState();
        helper.assertTrue(EmpiricTestModules.PIPES.classify(block) == 3, "the test block's member module should make it pipe class 3, got " + EmpiricTestModules.PIPES.classify(block));
        helper.assertTrue(AtmosphereSystem.VOLUME.classify(block) == 0, "the test block isn't a volume member");
        BlockState vent = BuiltInRegistries.BLOCK.get(Empiric.id("debug_vent")).defaultBlockState();
        helper.assertTrue(vent.getBlock() instanceof DataBlock && AtmosphereSystem.VOLUME.classify(vent) == 1, "the debug vent prototype should make it a volume member");
        BlockState pipe = BuiltInRegistries.BLOCK.get(Empiric.id("debug_pipe")).defaultBlockState();
        helper.assertTrue(pipe.getBlock() instanceof DataBlock && AtmosphereSystem.VOLUME.classify(pipe) == 1, "the debug pipe prototype should make it a volume member");
        helper.assertTrue(AtmosphereSystem.VOLUME.classify(Blocks.STONE.defaultBlockState()) == 0, "stone isn't a volume member");
        helper.succeed();
    }

    private static void entityHooks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ENTITY);
        helper.assertTrue(BuiltInRegistries.ITEM.get(ENTITY) instanceof DataSpawnItem, "the test entity has no spawn item");
        Entity entity = type.create(level);
        helper.assertTrue(entity instanceof DataEntity, "the test prototype wasn't registered as an entity, made " + entity);
        DataEntity data = (DataEntity) entity;
        helper.assertTrue(Math.abs(data.getBbWidth() - 0.4f) < 1.0e-4 && Math.abs(data.getBbHeight() - 0.8f) < 1.0e-4,
                "the data entity should be 0.4 by 0.8, is " + data.getBbWidth() + " by " + data.getBbHeight());
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        data.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        level.addFreshEntity(data);
        EntityHooks hooks = ENTITY_HOOKS.get(EntityAttachment.of(data));
        helper.assertTrue(hooks != null, "the prototype's module didn't attach to the data entity");
        hooks.shield = true;
        data.hurt(level.damageSources().generic(), 1);
        helper.assertTrue(!data.isRemoved() && hooks.hits == 1, "a cancelled hit should leave the entity, hits " + hooks.hits);
        hooks.shield = false;
        data.hurt(level.damageSources().generic(), 1);
        helper.assertTrue(data.isRemoved() && hooks.removed == 1, "an uncancelled hit should remove it and raise its removal, removed " + hooks.removed);
        helper.succeed();
    }

    private static void manifestWithout(GameTestHelper helper) {
        ContentFile installed = new ContentFile("assets/a/textures/x.png", "mod:installed", "aa", 1, ContentCategory.of("assets/a/textures/x.png"), false);
        ContentFile world = new ContentFile("assets/b/textures/y.png", "datapack:world", "bb", 1, ContentCategory.of("assets/b/textures/y.png"), true);
        ContentManifest manifest = new ContentManifest(List.of(new ContentManifest.Pack("mod:installed", "Installed", "1.0", false),
                new ContentManifest.Pack("datapack:world", "World", "", true)), List.of(installed, world), Map.of());
        ContentManifest left = manifest.without(pack -> pack.id().equals("mod:installed"));
        helper.assertTrue(left.packs().size() == 1 && left.packs().getFirst().id().equals("datapack:world"), "only the datapack should stay, got " + left.packs());
        helper.assertTrue(left.files().size() == 1 && left.files().getFirst().hash().equals("bb"), "only the datapack's file should stay, got " + left.files());
        helper.assertTrue(manifest.without(pack -> false) == manifest, "dropping nothing should keep the manifest");
        helper.succeed();
    }

    public static class HookModule extends Module<BlockAttachment> {

        int placed;
        int neighbors;
        int removed;

        @Subscribe
        void placed(BlockEvents.Placed event) {
            placed++;
        }

        @Subscribe
        void neighbor(BlockEvents.NeighborChanged event) {
            neighbors++;
        }

        @Subscribe
        void removed(BlockEvents.Removed event) {
            if (event.blockChanged()) {
                removed++;
            }
        }

        @Subscribe
        void signal(BlockEvents.Signal event) {
            event.setPower(event.direct() ? 0 : 7);
        }

        @Subscribe
        void comparator(BlockEvents.Comparator event) {
            event.setOutput(5);
        }
    }

    public static class EntityHooks extends Module<EntityAttachment> {

        boolean shield;
        int hits;
        int removed;

        @Subscribe
        void hurt(EntityEvents.Hurt event) {
            hits++;
            if (shield) {
                event.cancel();
            }
        }

        @Subscribe
        void removed(EntityEvents.Removed event) {
            removed++;
        }
    }
}
