package xyz.volcanobay.empiric.gametest;

import xyz.volcanobay.empiric.api.thing.BodyAnchors;
import xyz.volcanobay.empiric.api.thing.BodyPoints;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.networking.packet.ModuleSyncS2CPacket;
import xyz.volcanobay.empiric.data.EmpiricBuffers;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.data.DataBuffer;
import xyz.volcanobay.empiric.api.thing.BlockThingRoot;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.part.PartContext;
import xyz.volcanobay.empiric.api.part.PartInteraction;
import xyz.volcanobay.empiric.api.part.PartInteractions;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartOctBlock;
import xyz.volcanobay.empiric.api.part.PartOctEntity;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Hitbox;
import xyz.volcanobay.empiric.api.part.OrientedBox;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.module.Attachments;
import xyz.volcanobay.empiric.api.part.module.Hitboxes;
import xyz.volcanobay.empiric.api.part.module.HoldSpec;
import xyz.volcanobay.empiric.api.part.module.PointKind;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.part.module.Points;
import xyz.volcanobay.empiric.api.thing.PartPoints;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.thing.ThingReach;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.api.part.Workspace;
import xyz.volcanobay.empiric.api.part.module.ControlSpec;
import xyz.volcanobay.empiric.api.part.module.Controls;
import xyz.volcanobay.empiric.api.part.module.HoldMode;
import xyz.volcanobay.empiric.api.part.module.PortSpec;
import xyz.volcanobay.empiric.api.part.module.Ports;
import xyz.volcanobay.empiric.api.part.module.RackUnits;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.part.module.Slots;
import xyz.volcanobay.empiric.api.thing.ControlPhase;
import xyz.volcanobay.empiric.api.thing.ThingControls;
import xyz.volcanobay.empiric.api.thing.EntityThingRoot;
import xyz.volcanobay.empiric.api.thing.EntityThings;
import xyz.volcanobay.empiric.api.thing.HandRoot;
import xyz.volcanobay.empiric.api.thing.PortTarget;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingAim;
import xyz.volcanobay.empiric.api.thing.ThingAttachments;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.ThingDrag;
import xyz.volcanobay.empiric.api.thing.ThingDocks;
import xyz.volcanobay.empiric.api.thing.ThingPorts;
import xyz.volcanobay.empiric.api.thing.ThingSlots;
import xyz.volcanobay.empiric.api.thing.ThingTarget;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.api.thing.ThingUse;
import xyz.volcanobay.empiric.api.thing.ThingPlace;
import xyz.volcanobay.empiric.api.thing.ThingCarrier;
import xyz.volcanobay.empiric.api.thing.ThingDrops;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.oct.FullOctBlockEntity;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.platform.Registrar;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;
import xyz.volcanobay.empiric.system.HeldThings;
import xyz.volcanobay.empiric.system.ThingSystem;

import java.util.ArrayList;
import java.util.TreeMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class ThingGameTests {

    static PartType PLAIN;
    static PartType TICKING;
    static PartType CONSOLE;
    static PartType LOCKER;
    static PartType CARD;
    static PartType AIM_CONSOLE;
    static PartType SERVER_2U;
    static PartType PORT_MOUNT;
    static PartType PORT_CANISTER;
    static PartType TEST_CONSOLE;
    static PartType BLOCK_MOUNT;
    static PartType FILLED;
    static PartType PITCHED;
    static int interactions;
    static int earlyInteractions;

    private ThingGameTests() {
    }

    static void bootstrap() {
        Registrar<Item> items = Platform.registrar(Registries.ITEM);
        Supplier<Item> plainItem = items.register("test_thing_plain", () -> new PartItem(() -> PLAIN, new Item.Properties()));
        Supplier<Item> tickingItem = items.register("test_thing_ticking", () -> new PartItem(() -> TICKING, new Item.Properties()));
        PLAIN = PartTypes.register(PartType.builder(id("test_thing_plain"), 4, 4, 4).item(plainItem).with(PartModules.SNEAK_PICKUP)
                .with(PartModules.ATTACHMENTS, Attachments.of(PointSpec.of(ThingAttachments.FOREGRIP, 1, 2, 3))).build());
        TICKING = PartTypes.register(PartType.builder(id("test_thing_ticking"), 4, 4, 4).item(tickingItem).with(PartModules.SNEAK_PICKUP).with(PartModules.TICKS).build());
        Supplier<Item> consoleItem = items.register("test_thing_console", () -> new PartItem(() -> CONSOLE, new Item.Properties()));
        Supplier<Item> lockerItem = items.register("test_thing_locker", () -> new PartItem(() -> LOCKER, new Item.Properties()));
        Supplier<Item> cardItem = items.register("test_thing_card", () -> new PartItem(() -> CARD, new Item.Properties()));
        Supplier<Item> serverItem = items.register("test_thing_server_2u", () -> new PartItem(() -> SERVER_2U, new Item.Properties()));
        String card = Empiric.MODID + ":test_thing_card";
        SlotSpec cardB = socket("card_b", card);
        cardB.hold = HoldMode.LOCKED;
        CONSOLE = PartTypes.register(PartType.builder(id("test_thing_console"), 8, 4, 8).item(consoleItem)
                .with(PartModules.SLOTS, slots(socket("card_a", card), cardB)).build());
        Supplier<Item> aimItem = items.register("test_thing_aim_console", () -> new PartItem(() -> AIM_CONSOLE, new Item.Properties()));
        SlotSpec aimA = socket("card_a", card);
        aimA.x = 2;
        aimA.y = 4;
        aimA.z = 2;
        SlotSpec aimB = socket("card_b", card);
        aimB.x = 6;
        aimB.y = 4;
        aimB.z = 2;
        aimB.hold = HoldMode.LOCKED;
        AIM_CONSOLE = PartTypes.register(PartType.builder(id("test_thing_aim_console"), 8, 4, 8).item(aimItem)
                .with(PartModules.SNEAK_PICKUP).with(PartModules.SLOTS, slots(aimA, aimB)).build());
        SlotSpec bay = new SlotSpec();
        bay.id = "bay";
        bay.kind = SlotKind.BAY;
        bay.width = 12;
        bay.height = 12;
        bay.depth = 12;
        bay.capacity = 0;
        SlotSpec rack = new SlotSpec();
        rack.id = "rack";
        rack.kind = SlotKind.BAY;
        rack.width = 12;
        rack.height = 8;
        rack.depth = 12;
        rack.capacity = 0;
        rack.unitHeight = 2;
        LOCKER = PartTypes.register(PartType.builder(id("test_thing_locker"), 12, 12, 12).item(lockerItem)
                .with(PartModules.SLOTS, slots(bay, rack)).build());
        CARD = PartTypes.register(PartType.builder(id("test_thing_card"), 1, 1, 2).item(cardItem)
                .with(PartModules.SLOTS, slots(socket("inner", card))).build());
        SERVER_2U = PartTypes.register(PartType.builder(id("test_thing_server_2u"), 6, 3, 6).item(serverItem)
                .with(PartModules.RACK_UNITS, new RackUnits(2)).build());
        Supplier<Item> filledItem = items.register("test_thing_filled", () -> new PartItem(() -> FILLED, new Item.Properties()));
        SlotSpec fillSlot = socket("inner", card);
        fillSlot.fill = card;
        FILLED = PartTypes.register(PartType.builder(id("test_thing_filled"), 4, 4, 4).item(filledItem).with(PartModules.SLOTS, slots(fillSlot)).build());
        SlotSpec tilt = socket("tilt", card);
        tilt.x = 2;
        tilt.y = 3;
        tilt.z = 4;
        tilt.pitch = 90;
        PITCHED = PartTypes.register(PartType.builder(id("test_thing_pitched"), 4, 4, 4).with(PartModules.SLOTS, slots(tilt)).build());
        Supplier<Item> portMountItem = items.register("test_port_mount", () -> new PartItem(() -> PORT_MOUNT, new Item.Properties()));
        Supplier<Item> portCanisterItem = items.register("test_port_canister", () -> new PartItem(() -> PORT_CANISTER, new Item.Properties()));
        PORT_MOUNT = PartTypes.register(PartType.builder(id("test_port_mount"), 16, 2, 16).item(portMountItem)
                .with(PartModules.PORTS, Ports.of(PortSpec.mount("seat", "empiric:test_gas", 8, 2, 8, 0, "empiric:test_port_canister"), PortSpec.of("feed", "empiric:test_gas", 8, 1, 0, 180, 0))).build());
        PORT_CANISTER = PartTypes.register(PartType.builder(id("test_port_canister"), 4, 8, 4).item(portCanisterItem)
                .with(PartModules.PORTS, Ports.of(PortSpec.of("valve", "empiric:test_gas", 2, 8, 2, 0, 90))).build());
        BLOCK_MOUNT = PartTypes.register(PartType.builder(id("test_block_mount"), 16, 16, 16)
                .with(PartModules.PORTS, Ports.of(PortSpec.mount("seat", "empiric:test_gas", 8, 16, 8, 0, "empiric:test_port_canister"))).build());
        items.register("test_thing_block", () -> new BlockItem(EmpiricTestBlocks.THING_BLOCK.get(), new Item.Properties()));
        BlockThings.register(EmpiricTestBlocks.THING_BLOCK, BLOCK_MOUNT);
        Supplier<Item> testConsoleItem = items.register("test_console", () -> new PartItem(() -> TEST_CONSOLE, new Item.Properties()));
        String valueModule = Empiric.MODID + ":test_thing_value";
        TEST_CONSOLE = PartTypes.register(PartType.builder(id("test_console"), 16, 4, 16).item(testConsoleItem)
                .with(PartModules.CONTROLS, Controls.of(
                        ControlSpec.button("btn", 3, 4, 3, 2, 2, 1).bind(valueModule, "lamp").facing(0, 90),
                        ControlSpec.toggle("sw", 6, 4, 3, 2, 2, 1).bind(valueModule + ".value").range(0, 3).steps(3).facing(0, 90),
                        ControlSpec.dial("dial", 8, 4, 8, 4, 4, 1).bind(valueModule + ".level").range(0, 1).turn(270).facing(0, 90),
                        ControlSpec.slider("fader", 12, 4, 12, 6, 2, 1).bind(valueModule + ".level").range(0, 1).facing(0, 90))).build());
        PartInteractions.register(0, new PartInteraction() {
            @Override
            public InteractionResult useWithoutItem(PartContext context) {
                if (context.piece().type == PLAIN) {
                    interactions++;
                }
                return null;
            }
        });
        PartInteractions.register(5, new PartInteraction() {
            @Override
            public InteractionResult useWithoutItem(PartContext context) {
                if (context.piece().type == PLAIN) {
                    earlyInteractions++;
                }
                return null;
            }
        });
        BodyPoints.register(EntityType.ARMOR_STAND,
                BodyPoints.socket("belt", BodyAnchors.BODY, 0, 14, 0),
                BodyPoints.socket("back", BodyAnchors.BODY, 0, 18, -4),
                BodyPoints.socket("hat", BodyAnchors.HEAD, 0, 4, 0, "empiric:test_thing_card"),
                BodyPoints.socket("hand", "empiric:test_hand", 0, 0, 2),
                BodyPoints.socket("lost", "empiric:no_such_anchor", 0, 2, 6));
        BodyAnchors.register(EntityType.ARMOR_STAND, "empiric:test_hand", (entity, partialTick) -> new Matrix4f().translate(-6, 12, 0));
        ThingDrops.register((level, at, thing) -> {
            if (thing.type() != SERVER_2U) {
                return false;
            }
            LOOSE.add(thing);
            return true;
        });
    }

    /**
     * Things the test dropper took, which stand in for a mod's loose things.
     */
    private static final List<Thing> LOOSE = new ArrayList<>();

    /**
     * An armor stand that carries a thing on its own tumbling point, as a mod's loose entity would.
     */
    private static final class CarrierStand extends ArmorStand implements ThingCarrier {

        private static final SlotSpec LOOSE_POINT = BodyPoints.socket("loose", BodyAnchors.BODY, 0, 0, 0);

        CarrierStand(Level level, double x, double y, double z) {
            super(level, x, y, z);
        }

        @Override
        public Map<String, SlotSpec> carriedPoints() {
            return Map.of(LOOSE_POINT.id, LOOSE_POINT);
        }

        @Override
        public Matrix4f carriedFrame(SlotSpec point, float partialTick) {
            return new Matrix4f().translate(0, 3, 0).rotateX((float) Math.toRadians(90));
        }
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("thing_modules_save_and_load", floored(ThingGameTests::saveAndLoad)),
                test.apply("thing_used_event", floored(ThingGameTests::usedEvent)),
                test.apply("thing_ticked_only_with_trait", floored(ThingGameTests::tickedOnlyWithModule)),
                test.apply("thing_pack_unpack_lossless", floored(ThingGameTests::packUnpack)),
                test.apply("plain_thing_packs_plain_stack", floored(ThingGameTests::plainPacksPlain)),
                test.apply("thing_survives_move", floored(ThingGameTests::survivesMove)),
                test.apply("socket_insert_eject_events", floored(ThingGameTests::socketEvents)),
                test.apply("socket_veto_and_locked", floored(ThingGameTests::vetoAndLocked)),
                test.apply("bay_fit", floored(ThingGameTests::bayFit)),
                test.apply("rack_units", floored(ThingGameTests::rackUnits)),
                test.apply("children_save_load_nested", floored(ThingGameTests::childrenSaveLoad)),
                test.apply("children_pack_unpack", floored(ThingGameTests::childrenPackUnpack)),
                test.apply("no_cycles", floored(ThingGameTests::noCycles)),
                test.apply("entity_root_put_take", floored(ThingGameTests::entityRootPutTake)),
                test.apply("entity_root_save_load", floored(ThingGameTests::entityRootSaveLoad)),
                test.apply("entity_restore_keeps_ids", floored(ThingGameTests::entityRestoreKeepsIds)),
                test.apply("grid_to_slot_to_entity_and_back", floored(ThingGameTests::gridSlotEntityAndBack)),
                test.apply("entity_destroyed_drops_things", floored(ThingGameTests::entityDestroyedDropsThings)),
                test.apply("held_thing_lives_and_writes_back", floored(ThingGameTests::heldThings)),
                test.apply("body_points_checked", floored(ThingGameTests::bodyPointsChecked)),
                test.apply("body_point_frame_turns_with_body", floored(ThingGameTests::bodyPointFrame)),
                test.apply("body_point_aim_and_use", floored(ThingGameTests::bodyPointAimAndUse)),
                test.apply("move_keeps_the_same_thing", floored(ThingGameTests::moveKeepsThing)),
                test.apply("move_refused_leaves_it", floored(ThingGameTests::moveRefused)),
                test.apply("carrier_entity_places_its_own_points", floored(ThingGameTests::carrierPoints)),
                test.apply("dropper_takes_dropped_things", floored(ThingGameTests::dropperTakes)),
                test.apply("update_tag_has_no_module_bytes", floored(ThingGameTests::updateTagHasNoModuleBytes)),
                test.apply("aim_picks_socket_over_body", floored(ThingGameTests::aimPicksSocket)),
                test.apply("use_empty_slot_inserts_held_part", floored(ThingGameTests::useEmptySlotInserts)),
                test.apply("use_child_empty_hand_takes_it", floored(ThingGameTests::useChildTakesIt)),
                test.apply("slot_used_event_can_cancel", floored(ThingGameTests::slotUsedCanCancel)),
                test.apply("ports_mount_and_place", floored(ThingGameTests::portsMountAndPlace)),
                test.apply("ports_moved_events", floored(ThingGameTests::portsMovedEvents)),
                test.apply("block_thing_lifecycle", floored(ThingGameTests::blockThingLifecycle)),
                test.apply("drag_finds_slot_and_grid", floored(ThingGameTests::dragFindsSlotAndGrid)),
                test.apply("block_thing_lift_place", floored(ThingGameTests::blockThingLiftPlace)),
                test.apply("block_thing_moves", floored(ThingGameTests::blockThingMoves)),
                test.apply("slot_move_syncs_after_shape", floored(ThingGameTests::slotMoveSyncsAfterShape)),
                test.apply("block_thing_docks", floored(ThingGameTests::blockThingDocks)),
                test.apply("controls_value_rules", floored(ThingGameTests::controlsValueRules)),
                test.apply("controls_apply_events", floored(ThingGameTests::controlsApplyEvents)),
                test.apply("slot_pitch_turns_child", floored(ThingGameTests::slotPitchTurnsChild)),
                test.apply("slot_fill_new_thing", floored(ThingGameTests::slotFillNewThing)),
                test.apply("hitboxes_from_data", floored(ThingGameTests::hitboxesFromData)),
                test.apply("hitboxes_round_trip", floored(ThingGameTests::hitboxesRoundTrip)),
                test.apply("hold_grip_and_frame", floored(ThingGameTests::holdGripAndFrame)),
                test.apply("hold_and_points_from_data", floored(ThingGameTests::holdAndPointsFromData)),
                test.apply("part_points_directions", floored(ThingGameTests::partPointsDirections)),
                test.apply("block_thing_from_data", floored(ThingGameTests::blockThingFromData)),
                test.apply("body_points_from_prototypes", floored(ThingGameTests::bodyPointsFromPrototypes)),
                test.apply("hidden_point_not_aimed", floored(ThingGameTests::hiddenPointNotAimed)),
                test.apply("socket_attachments", floored(ThingGameTests::socketAttachments)),
                test.apply("stack_socket_shows_top", floored(ThingGameTests::stackSocketShowsTop)),
                test.apply("held_attachment_matches_hold", floored(ThingGameTests::heldAttachmentMatchesHold)),
                test.apply("reach_finds_foregrip", floored(ThingGameTests::reachFindsForegrip)));
    }

    private static SlotSpec socket(String id, String accepts) {
        SlotSpec spec = new SlotSpec();
        spec.id = id;
        spec.accepts.add(accepts);
        return spec;
    }

    private static Slots slots(SlotSpec... specs) {
        Slots slots = new Slots();
        slots.slots.addAll(List.of(specs));
        return slots;
    }

    private static Thing detached(PartType type, int value) {
        Thing thing = new Thing(UUID.randomUUID(), type, type.newStack());
        EmpiricTestModules.THING_VALUE.attach(thing).value = value;
        return thing;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Empiric.MODID, path);
    }

    private static Consumer<GameTestHelper> floored(Consumer<GameTestHelper> test) {
        return helper -> {
            for (int x = 0; x < 4; x++) {
                for (int z = 0; z < 4; z++) {
                    helper.getLevel().setBlock(helper.absolutePos(new BlockPos(x, 0, z)), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
            test.accept(helper);
        };
    }

    private static BlockPos host(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(1, 1, 1));
    }

    private static Piece place(GameTestHelper helper, PartType type, int x, int z) {
        Piece piece = Parts.place(helper.getLevel(), new Spot(host(helper), x, 0, z), type, type.newStack());
        helper.assertTrue(piece != null, type.id() + " wasn't placed at " + x + "," + z);
        return piece;
    }

    private static Piece find(ServerLevel level, BlockPos host, UUID id) {
        for (Piece piece : Workspace.of(OctLevel.get(level), host).pieces()) {
            if (piece.id.equals(id)) {
                return piece;
            }
        }
        return null;
    }

    private static void saveAndLoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece piece = place(helper, PLAIN, 0, 0);
        Thing thing = piece.thing;
        UUID id = thing.id();
        helper.assertTrue(thing.isLive() && Things.find(level, id) == thing, "a placed thing should be live and findable by its id");
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(thing);
        module.value = 42;
        PartOctEntity original = Parts.entity(OctLevel.get(level), host, piece.anchor());
        BlockState state = OctLevel.get(level).getOctState(host, piece.anchor());
        CompoundTag tag = new CompoundTag();
        original.saveAdditional(tag, level.registryAccess());
        CompoundTag saved = tag.getList("pieces", 10).getCompound(0).getCompound("thing");
        helper.assertTrue(saved.contains("modules"), "a thing with modules should save them, got " + saved);
        PartOctEntity copy = new PartOctEntity(host, piece.anchor(), state);
        copy.loadAdditional(tag, level.registryAccess());
        helper.assertTrue(!copy.pieces().get(0).id.equals(id), "a copy loaded while the original is live should get a fresh id");
        original.unload();
        helper.assertTrue(!thing.isLive() && Things.find(level, id) == null, "an unloaded thing shouldn't be live");
        PartOctEntity loaded = new PartOctEntity(host, piece.anchor(), state);
        loaded.loadAdditional(tag, level.registryAccess());
        Thing restored = loaded.pieces().get(0).thing;
        helper.assertTrue(restored.id().equals(id), "the thing should keep its id when its old copy is not live");
        helper.assertTrue(restored.pending() != null && !restored.hasModules(), "the saved modules should wait until the thing goes live");
        loaded.setOwner((xyz.volcanobay.empiric.oct.FullOctBlockEntity) level.getBlockEntity(host));
        loaded.onLoad();
        EmpiricTestModules.ThingValue back = EmpiricTestModules.THING_VALUE.get(restored);
        helper.assertTrue(back != null && back.value == 42, "the module and its value should come back, got " + (back == null ? "nothing" : back.value));
        loaded.unload();
        helper.assertTrue(Things.find(level, id) == null, "an unloaded thing should leave the index");
        helper.succeed();
    }

    private static void usedEvent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        OctLevel oct = OctLevel.get(level);
        BlockPos host = host(helper);
        Piece piece = place(helper, PLAIN, 4, 4);
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(piece.thing);
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        int anchor = piece.anchor();
        BlockState state = oct.getOctState(host, anchor);
        Vec3 centre = Vec3.atLowerCornerOf(host).add((piece.x + piece.width() / 2.0) / 16, (piece.y + piece.height() / 2.0) / 16, (piece.z + piece.depth() / 2.0) / 16);
        BlockHitResult hit = new BlockHitResult(centre, net.minecraft.core.Direction.UP, host, false);
        int before = interactions;
        int early = earlyInteractions;
        ((PartOctBlock) state.getBlock()).useWithoutItem(state, oct, host, anchor, player, hit);
        helper.assertTrue(module.used == 1, "the thing's module should see the use, got " + module.used);
        helper.assertTrue(interactions == before + 1, "an uncancelled use should reach the part interactions");
        module.cancelUse = true;
        InteractionResult result = ((PartOctBlock) state.getBlock()).useWithoutItem(state, oct, host, anchor, player, hit);
        helper.assertTrue(module.used == 2, "the module should see the second use, got " + module.used);
        helper.assertTrue(interactions == before + 1, "a cancelled use shouldn't reach the part interactions");
        helper.assertTrue(earlyInteractions == early + 2, "an interaction above priority 0 should run before the modules, even when they cancel");
        helper.assertTrue(result.consumesAction(), "a cancelled use should count as handled, got " + result);
        helper.assertTrue(player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty(), "the use shouldn't have changed the hand");
        helper.succeed();
    }

    private static void tickedOnlyWithModule(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        OctLevel oct = OctLevel.get(level);
        BlockPos host = host(helper);
        Piece ticking = place(helper, TICKING, 0, 0);
        Piece plain = place(helper, PLAIN, 8, 8);
        EmpiricTestModules.ThingValue tickingModule = EmpiricTestModules.THING_VALUE.attach(ticking.thing);
        EmpiricTestModules.ThingValue plainModule = EmpiricTestModules.THING_VALUE.attach(plain.thing);
        Parts.entity(oct, host, ticking.anchor()).tick();
        Parts.entity(oct, host, plain.anchor()).tick();
        helper.assertTrue(tickingModule.ticked >= 1, "a thing of a ticking type should be ticked, got " + tickingModule.ticked);
        helper.assertTrue(plainModule.ticked == 0, "a thing of a plain type shouldn't be ticked, got " + plainModule.ticked);
        helper.succeed();
    }

    private static void packUnpack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Piece piece = place(helper, PLAIN, 0, 0);
        UUID id = piece.thing.id();
        EmpiricTestModules.THING_VALUE.attach(piece.thing).value = 7;
        ItemStack stack = Things.pack(piece.thing);
        helper.assertTrue(stack.has(EmpiricDataComponents.THING.get()), "a thing with modules should pack its state into the stack");
        helper.assertTrue(stack.is(PLAIN.item()) && stack.getCount() == 1, "the stack should be the part's item, got " + stack);
        helper.assertTrue(Things.find(level, id) == null && !piece.thing.isLive(), "a packed thing should be gone from the world");
        Thing detached = Things.unpack(stack, Side.SERVER);
        helper.assertTrue(detached.id().equals(id) && !detached.isLive() && detached.pending() != null, "unpacking should keep the id and wait to go live");
        Piece placed = place(helper, PLAIN, 8, 0);
        helper.assertTrue(placed.thing.id() != null, "a plain piece should have an id");
        Piece restored = Parts.place(level, new Spot(host(helper), 0, 0, 8), PLAIN, stack.copyWithCount(1));
        helper.assertTrue(restored != null && restored.thing.id().equals(id), "placing the stack should bring the thing back with its id");
        EmpiricTestModules.ThingValue value = EmpiricTestModules.THING_VALUE.get(restored.thing);
        helper.assertTrue(value != null && value.value == 7, "the packed value should come back");
        Thing copy = Things.unpack(stack, Side.SERVER);
        helper.assertTrue(!copy.id().equals(id), "unpacking a stack whose thing is live should give a fresh id");
        Piece second = Parts.place(level, new Spot(host(helper), 8, 8, 8), PLAIN, stack.copyWithCount(1));
        helper.assertTrue(second != null && !second.thing.id().equals(id), "a duplicated stack should place a thing with a fresh id");
        EmpiricTestModules.ThingValue copied = EmpiricTestModules.THING_VALUE.get(second.thing);
        helper.assertTrue(copied != null && copied.value == 7 && copied != value, "the copy should have its own module with the same value");
        helper.succeed();
    }

    private static void plainPacksPlain(GameTestHelper helper) {
        Piece first = place(helper, PLAIN, 0, 0);
        Piece second = place(helper, PLAIN, 8, 8);
        ItemStack a = Parts.remove(helper.getLevel(), host(helper), first.id);
        ItemStack b = Things.pack(second.thing);
        helper.assertTrue(!a.has(EmpiricDataComponents.THING.get()) && !b.has(EmpiricDataComponents.THING.get()), "a plain thing shouldn't carry a thing component");
        helper.assertTrue(ItemStack.isSameItemSameComponents(a, b), "two plain stacks should stack together");
        helper.assertTrue(a.is(PLAIN.item()) && a.getCount() == 1, "a plain thing should pack to its item, got " + a);
        helper.succeed();
    }

    private static void survivesMove(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece piece = place(helper, PLAIN, 0, 0);
        Thing thing = piece.thing;
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(thing);
        module.value = 5;
        helper.assertTrue(Parts.move(level, host, piece, 2), "the piece should move up");
        Piece moved = find(level, host, thing.id());
        helper.assertTrue(moved != null && moved.y == 2, "the piece should be at its new height");
        helper.assertTrue(moved.thing == thing, "a moved piece should keep its thing");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(thing) == module && module.value == 5, "the module should survive the move");
        helper.assertTrue(thing.isLive() && Things.find(level, thing.id()) == thing, "the thing should be live again after the move");
        helper.succeed();
    }

    private static void socketEvents(GameTestHelper helper) {
        Piece console = place(helper, CONSOLE, 0, 0);
        EmpiricTestModules.ThingValue consoleModule = EmpiricTestModules.THING_VALUE.attach(console.thing);
        Thing card = detached(CARD, 1);
        helper.assertTrue(Things.insert(console.thing, card, "card_a", Pose.IDENTITY), "a card should go into card_a");
        helper.assertTrue(consoleModule.added == 1, "the console should see the card added, got " + consoleModule.added);
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(card).parentChanged == 1, "the card should see its parent change");
        helper.assertTrue(card.isLive() && Things.find(helper.getLevel(), card.id()) == card, "a card in a live console should be live");
        helper.assertTrue(!Things.insert(console.thing, detached(CARD, 2), "card_a", Pose.IDENTITY), "a second card shouldn't fit card_a");
        helper.assertTrue(!Things.insert(console.thing, detached(PLAIN, 0), "card_b", Pose.IDENTITY), "a wrong type shouldn't be accepted");
        helper.assertTrue(Things.remove(card, Things.RemoveReason.PLAYER), "a player should take the card out of card_a");
        helper.assertTrue(consoleModule.removed == 1, "the console should see the card removed, got " + consoleModule.removed);
        helper.assertTrue(card.parent() == null && !card.isLive() && console.thing.children().isEmpty(), "the card should come back detached");
        helper.succeed();
    }

    private static void vetoAndLocked(GameTestHelper helper) {
        Piece console = place(helper, CONSOLE, 0, 0);
        EmpiricTestModules.ThingValue consoleModule = EmpiricTestModules.THING_VALUE.attach(console.thing);
        consoleModule.cancelInsert = true;
        helper.assertTrue(!Things.insert(console.thing, detached(CARD, 1), "card_a", Pose.IDENTITY), "a cancelled insert should be refused");
        consoleModule.cancelInsert = false;
        Thing card = detached(CARD, 1);
        helper.assertTrue(Things.insert(console.thing, card, "card_b", Pose.IDENTITY), "a card should go into card_b");
        helper.assertTrue(!Things.remove(card, Things.RemoveReason.PLAYER), "a locked slot should refuse a player");
        helper.assertTrue(!Things.remove(card, Things.RemoveReason.SYSTEM), "a locked slot should refuse a system");
        helper.assertTrue(card.parent() == console.thing, "the card should still be in the slot");
        helper.assertTrue(Things.remove(card, Things.RemoveReason.FORCED), "a forced removal should work");
        helper.succeed();
    }

    private static void bayFit(GameTestHelper helper) {
        Piece locker = place(helper, LOCKER, 0, 0);
        helper.assertTrue(Things.insert(locker.thing, detached(SERVER_2U, 0), "bay", Pose.of(0, 0, 0, 0)), "the first box should fit");
        helper.assertTrue(Things.insert(locker.thing, detached(SERVER_2U, 0), "bay", Pose.of(6, 0, 0, 0)), "a box beside it should fit");
        helper.assertTrue(!Things.insert(locker.thing, detached(SERVER_2U, 0), "bay", Pose.of(3, 0, 3, 0)), "an overlapping box should be refused");
        helper.assertTrue(!Things.insert(locker.thing, detached(SERVER_2U, 0), "bay", Pose.of(8, 0, 8, 0)), "a box sticking out should be refused");
        helper.assertTrue(locker.thing.children("bay").size() == 2, "two boxes should be in the bay");
        helper.succeed();
    }

    private static void rackUnits(GameTestHelper helper) {
        Piece locker = place(helper, LOCKER, 0, 0);
        helper.assertTrue(Things.insert(locker.thing, detached(SERVER_2U, 0), "rack", Pose.of(0, 0, 0, 0)), "a 2U at unit 0 should fit");
        helper.assertTrue(!Things.insert(locker.thing, detached(CARD, 0), "rack", Pose.of(0, 2, 0, 0)), "a 1U at unit 1 should be refused");
        helper.assertTrue(Things.insert(locker.thing, detached(CARD, 0), "rack", Pose.of(0, 4, 0, 0)), "a 1U at unit 2 should fit");
        helper.assertTrue(!Things.insert(locker.thing, detached(SERVER_2U, 0), "rack", Pose.of(0, 6, 0, 0)), "a 2U at unit 3 should be out of range");
        helper.succeed();
    }

    private static void childrenSaveLoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece console = place(helper, CONSOLE, 0, 0);
        EmpiricTestModules.THING_VALUE.attach(console.thing).value = 1;
        Thing card = detached(CARD, 2);
        Thing inner = detached(CARD, 3);
        helper.assertTrue(Things.insert(console.thing, card, "card_a", Pose.of(1, 2, 3, 90)), "the card should go in");
        helper.assertTrue(Things.insert(card, inner, "inner", Pose.of(0, 1, 0, 0)), "the inner card should go into the card");
        UUID id = console.thing.id();
        PartOctEntity original = Parts.entity(OctLevel.get(level), host, console.anchor());
        BlockState state = OctLevel.get(level).getOctState(host, console.anchor());
        CompoundTag tag = new CompoundTag();
        original.saveAdditional(tag, level.registryAccess());
        original.unload();
        PartOctEntity loaded = new PartOctEntity(host, console.anchor(), state);
        loaded.loadAdditional(tag, level.registryAccess());
        Thing restored = loaded.pieces().get(0).thing;
        helper.assertTrue(restored.id().equals(id) && restored.children().size() == 1, "the console should load with its card");
        Thing restoredCard = restored.children().get(0);
        helper.assertTrue(restoredCard.id().equals(card.id()) && "card_a".equals(restoredCard.slot()), "the card should keep its id and slot");
        helper.assertTrue(restoredCard.pose().position().equals(1, 2, 3), "the card should keep its position, got " + restoredCard.pose().position());
        helper.assertTrue(Math.abs(restoredCard.pose().rotation().y() - card.pose().rotation().y()) < 1.0E-5f, "the card should keep its turn");
        Thing restoredInner = restoredCard.children().get(0);
        helper.assertTrue(restoredInner.id().equals(inner.id()) && "inner".equals(restoredInner.slot()), "the inner card should keep its id and slot");
        loaded.setOwner((xyz.volcanobay.empiric.oct.FullOctBlockEntity) level.getBlockEntity(host));
        loaded.onLoad();
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(restored).value == 1, "the console value should come back");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(restoredCard).value == 2, "the card value should come back");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(restoredInner).value == 3, "the inner card value should come back");
        helper.assertTrue(restoredInner.isLive() && Things.find(level, inner.id()) == restoredInner, "the inner card should be live");
        loaded.loadAdditional(tag, level.registryAccess());
        Thing again = loaded.pieces().get(0).thing;
        helper.assertTrue(again == restored && again.children().get(0) == restoredCard && restoredCard.children().get(0) == restoredInner,
                "a reload should keep the same thing objects");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(restoredInner).value == 3, "a reload should keep the modules");
        loaded.unload();
        helper.succeed();
    }

    private static void childrenPackUnpack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Piece console = place(helper, CONSOLE, 0, 0);
        Thing card = detached(CARD, 9);
        helper.assertTrue(Things.insert(console.thing, card, "card_a", Pose.IDENTITY), "the card should go in");
        UUID cardId = card.id();
        ItemStack stack = Things.pack(console.thing);
        helper.assertTrue(stack.has(EmpiricDataComponents.THING.get()), "a console with a card should pack its state");
        helper.assertTrue(Things.find(level, cardId) == null, "a packed card should be gone from the world");
        Thing unpacked = Things.unpack(stack, Side.SERVER);
        helper.assertTrue(unpacked.children().size() == 1 && unpacked.children().get(0).id().equals(cardId), "unpacking should bring the card back");
        helper.assertTrue(unpacked.children().get(0).pending() != null, "the card's module should wait to go live");
        Piece placed = Parts.place(level, new Spot(host(helper), 8, 8, 8), CONSOLE, stack.copyWithCount(1));
        helper.assertTrue(placed != null && placed.thing.children().size() == 1, "placing the stack should restore the tree");
        Thing back = placed.thing.children().get(0);
        helper.assertTrue(back.isLive() && Things.find(level, cardId) == back, "the card should be live and findable");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(back) != null && EmpiricTestModules.THING_VALUE.get(back).value == 9, "the card's value should come back");
        helper.succeed();
    }

    private static void noCycles(GameTestHelper helper) {
        Thing outer = detached(CARD, 1);
        Thing inner = detached(CARD, 2);
        helper.assertTrue(Things.insert(outer, inner, "inner", Pose.IDENTITY), "the inner card should go into the outer one");
        helper.assertTrue(!Things.insert(inner, outer, "inner", Pose.IDENTITY), "a thing can't go into its own child");
        helper.assertTrue(!Things.insert(outer, outer, "inner", Pose.IDENTITY), "a thing can't go into itself");
        helper.succeed();
    }

    private static void bodyPointsChecked(GameTestHelper helper) {
        ArmorStand stand = stand(helper);
        EntityThingRoot root = EntityThings.of(stand);
        helper.assertTrue(!root.put("nowhere", detached(CARD, 1)), "a slot that is no body point should refuse");
        helper.assertTrue(!root.put("hat", detached(CONSOLE, 1)), "the hat should take only cards");
        Thing card = detached(CARD, 2);
        helper.assertTrue(root.put("hat", card), "the hat should take a card");
        helper.assertTrue(!root.put("hat", detached(CARD, 3)), "a taken point should refuse");
        helper.assertTrue(root.take("hat") == card && root.get("hat") == null, "the card should come off the hat");
        helper.succeed();
    }

    private static void bodyPointFrame(GameTestHelper helper) {
        ArmorStand stand = stand(helper);
        stand.setYRot(90);
        stand.yBodyRot = 90;
        stand.yBodyRotO = 90;
        SlotSpec back = BodyPoints.get(stand, "back");
        helper.assertTrue(back != null, "the stand should have a back point");
        Vector3f at = BodyPoints.frame(stand, back, 1).transformPosition(new Vector3f());
        helper.assertTrue(near(at, 4, 18, 0), "the back of a stand facing west should be east of it, got " + at);
        Vector3f hand = BodyPoints.frame(stand, BodyPoints.get(stand, "hand"), 1).transformPosition(new Vector3f());
        helper.assertTrue(near(hand, -6, 12, 2), "a point on a registered anchor should use its frame, got " + hand);
        Vector3f lost = BodyPoints.frame(stand, BodyPoints.get(stand, "lost"), 1).transformPosition(new Vector3f());
        helper.assertTrue(near(lost, -6, 2, 0), "a point on an unknown anchor should turn with the body, got " + lost);
        helper.succeed();
    }

    private static boolean near(Vector3f at, float x, float y, float z) {
        return Math.abs(at.x - x) < 1.0E-3 && Math.abs(at.y - y) < 1.0E-3 && Math.abs(at.z - z) < 1.0E-3;
    }

    private static void bodyPointAimAndUse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArmorStand stand = stand(helper);
        Vec3 belt = stand.position().add(0, 14 / 16.0, 0);
        Player player = playerAbove(helper, GameType.SURVIVAL, belt);
        ThingTarget empty = ThingAim.pick(level, player.getEyePosition(), belt.add(0, -0.5, 0));
        helper.assertTrue(empty != null && empty.entity() == stand && "belt".equals(empty.slot()) && empty.owner() == null && empty.thing() == null, "a ray at the belt should find the empty point, got " + empty);
        ItemStack stack = CARD.newStack();
        stack.setCount(2);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(ThingUse.use(player, InteractionHand.MAIN_HAND, stack), "using the belt with a card should be handled");
        Thing card = EntityThings.of(stand).get("belt");
        helper.assertTrue(card != null && card.type() == CARD && stack.getCount() == 1, "the card should be on the belt and the stack one smaller");
        ThingTarget aimed = ThingAim.pick(level, player.getEyePosition(), belt.add(0, -0.5, 0));
        helper.assertTrue(aimed != null && aimed.thing() == card && aimed.owner() == null, "a ray at the belt should find the card, got " + aimed);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(ThingUse.use(player, InteractionHand.MAIN_HAND, ItemStack.EMPTY), "taking the card off should be handled");
        helper.assertTrue(EntityThings.of(stand).get("belt") == null && held(player, CARD.newStack().getItem()) == 1, "the card should be in the player's inventory");
        helper.succeed();
    }

    private static void hiddenPointNotAimed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArmorStand stand = stand(helper);
        Vec3 belt = stand.position().add(0, 14 / 16.0, 0);
        Player player = playerAbove(helper, GameType.SURVIVAL, belt);
        SlotSpec point = BodyPoints.get(stand, "belt");
        helper.assertTrue(point != null, "the stand should have a belt point");
        point.hidden = true;
        try {
            helper.assertTrue(ThingAim.pick(level, player.getEyePosition(), belt.add(0, -0.5, 0)) == null, "a ray at a hidden empty point should find nothing");
            Thing card = new Thing(UUID.randomUUID(), CARD, CARD.newStack());
            helper.assertTrue(EntityThings.of(stand).put("belt", card), "code should still hold a thing in a hidden point");
            helper.assertTrue(ThingAim.pick(level, player.getEyePosition(), belt.add(0, -0.5, 0)) == null, "a ray at a thing in a hidden point should find nothing");
        } finally {
            point.hidden = false;
        }
        ThingTarget shown = ThingAim.pick(level, player.getEyePosition(), belt.add(0, -0.5, 0));
        helper.assertTrue(shown != null && shown.thing() != null, "the held thing should be aimable again once the point shows");
        helper.succeed();
    }

    private static void moveKeepsThing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece console = place(helper, CONSOLE, 0, 0);
        Thing card = detached(CARD, 7);
        UUID id = card.id();
        helper.assertTrue(Things.insert(console.thing, card, "card_a", Pose.IDENTITY), "the card should go into card_a");
        helper.assertTrue(Things.move(card, new ThingPlace.InSlot(console.thing, "card_b", Pose.IDENTITY), Things.RemoveReason.PLAYER), "the card should move to card_b");
        helper.assertTrue(card.parent() == console.thing && "card_b".equals(card.slot()) && console.thing.children("card_a").isEmpty(), "the card should be in card_b only");
        helper.assertTrue(!Things.move(card, new ThingPlace.InSlot(console.thing, "card_a", Pose.IDENTITY), Things.RemoveReason.PLAYER), "a player shouldn't move a card out of a locked slot");
        ArmorStand stand = stand(helper);
        helper.assertTrue(Things.move(card, new ThingPlace.OnBody(stand, "belt", Pose.IDENTITY), Things.RemoveReason.FORCED), "a forced move should take the card to the belt");
        helper.assertTrue(card.parent() == null && EntityThings.of(stand).get("belt") == card && console.thing.children().isEmpty(), "the card should be on the belt");
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.assertTrue(Things.move(card, new ThingPlace.InHand(player, InteractionHand.MAIN_HAND), Things.RemoveReason.PLAYER), "the card should move into the hand");
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        helper.assertTrue(HeldThings.get(player, InteractionHand.MAIN_HAND) == card && held.getCount() == 1 && EntityThings.of(stand).get("belt") == null, "the hand should hold the card itself");
        CompoundTag tag = held.get(EmpiricDataComponents.THING.get());
        helper.assertTrue(tag != null && id.equals(tag.getUUID("id")), "the stack in the hand should carry the card's id");
        helper.assertTrue(Things.move(card, new ThingPlace.InGrid(level, new Spot(host, 10, 0, 10)), Things.RemoveReason.PLAYER), "the card should move into the grid");
        Piece placed = find(level, host, id);
        helper.assertTrue(placed != null && placed.thing == card && player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty(), "the grid should hold the card itself and the hand be empty");
        helper.assertTrue(Things.move(card, new ThingPlace.InSlot(console.thing, "card_a", Pose.IDENTITY), Things.RemoveReason.PLAYER), "the card should move from the grid into card_a");
        helper.assertTrue(card.parent() == console.thing && find(level, host, id) == null, "the card should be back in card_a and out of the grid");
        helper.assertTrue(card.isLive() && liveCount(id) == 1 && EmpiricTestModules.THING_VALUE.get(card).value == 7, "the card should be live once with its module through every move");
        helper.succeed();
    }

    private static void moveRefused(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece console = place(helper, CONSOLE, 0, 0);
        Thing card = detached(CARD, 3);
        helper.assertTrue(Things.insert(console.thing, card, "card_a", Pose.IDENTITY), "the card should go into card_a");
        helper.assertTrue(!Things.move(console.thing, new ThingPlace.InSlot(card, "inner", Pose.IDENTITY), Things.RemoveReason.PLAYER), "the console shouldn't go inside its own card");
        ArmorStand stand = stand(helper);
        helper.assertTrue(!Things.move(console.thing, new ThingPlace.OnBody(stand, "hat", Pose.IDENTITY), Things.RemoveReason.PLAYER), "the hat shouldn't take a console");
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        helper.assertTrue(!Things.move(card, new ThingPlace.InHand(player, InteractionHand.MAIN_HAND), Things.RemoveReason.PLAYER), "a full hand shouldn't take the card");
        Piece other = place(helper, CONSOLE, 8, 0);
        helper.assertTrue(!Things.move(card, new ThingPlace.InGrid(level, new Spot(host, 9, 0, 1)), Things.RemoveReason.PLAYER), "the card shouldn't go into a spot another part fills");
        helper.assertTrue(card.parent() == console.thing && "card_a".equals(card.slot()) && card.isLive(), "the card should still be in card_a");
        Piece still = find(level, host, console.id);
        helper.assertTrue(still != null && still.thing == console.thing && other != null, "the console should still be in the grid");
        helper.succeed();
    }

    private static void carrierPoints(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2)));
        CarrierStand carrier = new CarrierStand(level, at.x, at.y, at.z);
        level.addFreshEntity(carrier);
        helper.assertTrue(BodyPoints.get(carrier, "loose") != null && BodyPoints.get(carrier, "belt") != null, "the carrier should have its own point and the stand's");
        Thing card = detached(CARD, 4);
        helper.assertTrue(EntityThings.of(carrier).put("loose", card), "the carrier should take the card on its own point");
        Vector3f top = EntityThings.of(carrier).toEntity(card, 1).transformPosition(new Vector3f(0.5f, 1, 1));
        helper.assertTrue(Math.abs(top.y - 3) < 1.0E-3 && Math.abs(Math.abs(top.z) - 1) < 1.0E-3, "the card should be turned by the carrier's frame, got " + top);
        ThingTarget aimed = ThingAim.pick(level, carrier.position().add(0, 1, 0.5 / 16), carrier.position().add(0, -0.5, 0.5 / 16));
        helper.assertTrue(aimed != null && aimed.entity() == carrier && (aimed.thing() == card || aimed.owner() == card), "a ray down through the carrier should find the card or its slot, got " + aimed);
        carrier.discard();
        helper.succeed();
    }

    private static void dropperTakes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArmorStand stand = stand(helper);
        Thing server = detached(SERVER_2U, 6);
        Thing card = detached(CARD, 2);
        helper.assertTrue(EntityThings.of(stand).put("belt", server) && EntityThings.of(stand).put("back", card), "both things should go on the stand");
        LOOSE.clear();
        stand.discard();
        helper.assertTrue(LOOSE.size() == 1 && LOOSE.get(0) == server && server.root() == null && !server.isLive(), "the dropper should get the server itself, out of the world");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(server).value == 6, "the dropped server should keep its module");
        boolean cardDropped = false;
        boolean serverDropped = false;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(stand.blockPosition()).inflate(4))) {
            cardDropped |= item.getItem().is(CARD.newStack().getItem());
            serverDropped |= item.getItem().is(SERVER_2U.newStack().getItem());
        }
        helper.assertTrue(cardDropped && !serverDropped, "only the card should drop as an item");
        LOOSE.clear();
        helper.succeed();
    }

    private static void portsMountAndPlace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece mount = place(helper, PORT_MOUNT, 0, 0);
        helper.assertTrue(ThingSlots.get(PORT_MOUNT, "seat") != null, "a mount port should be a slot");
        helper.assertTrue(ThingSlots.get(PORT_MOUNT, "feed") == null, "a plain port should not be a slot");
        helper.assertTrue(ThingPorts.all(PORT_MOUNT).size() == 2 && ThingPorts.get(PORT_CANISTER, "valve") != null, "the ports should be listed");
        Thing canister = detached(PORT_CANISTER, 1);
        helper.assertTrue(Things.insert(mount.thing, canister, "seat", Pose.IDENTITY), "the canister should go on the seat");
        helper.assertTrue(canister.parent() == mount.thing && "seat".equals(canister.slot()), "the canister should be a child in seat");
        Matrix4d world = ThingPorts.toWorld(canister, "valve");
        helper.assertTrue(world != null, "a canister in the world should have a world frame for its valve");
        Vector3d origin = world.transformPosition(new Vector3d());
        Vec3 expected = pixel(host, mount, 10, 10, 10);
        helper.assertTrue(Math.abs(origin.x - expected.x) < 1.0E-6 && Math.abs(origin.y - expected.y) < 1.0E-6 && Math.abs(origin.z - expected.z) < 1.0E-6, "the valve should be at " + expected + ", got " + origin);
        Vector3f pixels = canister.toRootPixels().mul(ThingPorts.frame(ThingPorts.get(PORT_CANISTER, "valve"))).transformPosition(new Vector3f());
        helper.assertTrue(Math.abs(pixels.x - 10) < 1.0E-3 && Math.abs(pixels.y - 10) < 1.0E-3 && Math.abs(pixels.z - 10) < 1.0E-3, "the valve should be at 10,10,10 in the block's pixels, got " + pixels);
        Vector3d up = world.transformDirection(new Vector3d(0, 0, 1)).normalize();
        helper.assertTrue(Math.abs(up.x) < 1.0E-3 && Math.abs(up.y - 1) < 1.0E-3 && Math.abs(up.z) < 1.0E-3, "the valve should point up, got " + up);
        PortTarget target = ThingAim.pickPort(level, expected.add(0, 0.5, 0), expected.add(0, -0.25, 0));
        helper.assertTrue(target != null && target.thing() == canister && "valve".equals(target.port().id), "a ray down onto the valve should pick it, got " + target);
        helper.assertTrue(!Things.canInsert(mount.thing, detached(PORT_CANISTER, 2), "feed", Pose.IDENTITY), "a plain port should not take a thing");
        helper.succeed();
    }

    private static void portsMovedEvents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece mount = place(helper, PORT_MOUNT, 0, 0);
        Thing canister = detached(PORT_CANISTER, 1);
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.get(canister);
        helper.assertTrue(Things.insert(mount.thing, canister, "seat", Pose.IDENTITY), "the canister should go on the seat");
        module.portCauses.clear();
        helper.assertTrue(Things.move(canister, new ThingPlace.InGrid(level, new Spot(host, 20, 0, 20)), Things.RemoveReason.PLAYER), "the canister should move into the grid");
        helper.assertTrue(module.portCauses.equals(List.of(ThingEvents.PortsMoved.Cause.MOVED)), "a move should raise one MOVED, got " + module.portCauses);
        module.portCauses.clear();
        helper.assertTrue(!Parts.remove(level, host, canister.id()).isEmpty(), "the canister should pack");
        helper.assertTrue(module.portCauses.equals(List.of(ThingEvents.PortsMoved.Cause.PACKED)), "packing should raise only PACKED, got " + module.portCauses);
        Piece other = place(helper, PORT_CANISTER, 24, 24);
        EmpiricTestModules.ThingValue otherModule = EmpiricTestModules.THING_VALUE.attach(other.thing);
        ThingSystem.destroy(other.thing);
        helper.assertTrue(otherModule.portCauses.equals(List.of(ThingEvents.PortsMoved.Cause.DESTROYED)), "destroying should raise DESTROYED, got " + otherModule.portCauses);
        helper.succeed();
    }

    private static double step(ControlSpec spec, double current, ControlPhase phase, float atX, float atY, float dx, float dy, float scroll) {
        return ThingControls.next(spec, current, phase, new Vector2f(atX, atY), new Vector2f(dx, dy), scroll);
    }

    private static boolean near(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-4;
    }

    private static void controlsValueRules(GameTestHelper helper) {
        ControlSpec button = ControlSpec.button("b", 0, 0, 0, 2, 2, 1).range(0, 2);
        helper.assertTrue(step(button, 0, ControlPhase.PRESS, 0, 0, 0, 0, 0) == 2, "a button press should go to max");
        helper.assertTrue(step(button, 2, ControlPhase.RELEASE, 0, 0, 0, 0, 0) == 0, "a button release should go to min");
        helper.assertTrue(step(button, 1, ControlPhase.HOVER, 0, 0, 0, 0, 0) == 1, "a hover should not move a button");
        ControlSpec toggle = ControlSpec.toggle("t", 0, 0, 0, 2, 2, 1);
        helper.assertTrue(step(toggle, 0, ControlPhase.PRESS, 0, 0, 0, 0, 0) == 1, "a toggle press should go to max");
        helper.assertTrue(step(toggle, 1, ControlPhase.PRESS, 0, 0, 0, 0, 0) == 0, "a second toggle press should go back to min");
        ControlSpec cycle = ControlSpec.toggle("c", 0, 0, 0, 2, 2, 1).range(0, 3).steps(3);
        double value = 0;
        for (double want : List.of(1.0, 2.0, 3.0, 0.0)) {
            value = step(cycle, value, ControlPhase.PRESS, 0, 0, 0, 0, 0);
            helper.assertTrue(value == want, "the switch should cycle to " + want + ", got " + value);
        }
        helper.assertTrue(step(cycle, 1, ControlPhase.SCROLL, 0, 0, 0, 0, 1) == 2, "scrolling up should add a step");
        helper.assertTrue(step(cycle, 0, ControlPhase.SCROLL, 0, 0, 0, 0, -1) == 0, "scrolling down at min should stay at min");
        ControlSpec dial = ControlSpec.dial("d", 0, 0, 0, 4, 4, 1).range(0, 1).turn(270);
        helper.assertTrue(near(step(dial, 0, ControlPhase.DRAG, 4, 0, 4, -4, 0), 1 / 3.0), "a clockwise quarter turn should add a third");
        helper.assertTrue(near(step(dial, 0.5, ControlPhase.DRAG, 0, 4, -4, 4, 0), 0.5 - 1 / 3.0), "a counter-clockwise quarter turn should lower it");
        helper.assertTrue(step(dial, 0.5, ControlPhase.DRAG, 0.1f, 0, 0.05f, 0, 0) == 0.5, "a drag inside the dead zone should do nothing");
        helper.assertTrue(near(step(dial, 0.5, ControlPhase.SCROLL, 0, 0, 0, 0, 1), 0.55), "a dial scroll should move a twentieth");
        ControlSpec slider = ControlSpec.slider("s", 0, 0, 0, 8, 2, 1).range(0, 1);
        helper.assertTrue(near(step(slider, 0, ControlPhase.DRAG, 0, 0, 4, 0, 0), 0.5), "dragging half the width should move half the range");
        helper.assertTrue(step(slider, 0.8, ControlPhase.DRAG, 0, 0, 4, 0, 0) == 1, "a slider should stop at max");
        helper.assertTrue(near(step(slider.travel(16), 0, ControlPhase.DRAG, 0, 0, 4, 0, 0), 0.25), "travel should replace the width");
        ControlSpec snapped = ControlSpec.slider("n", 0, 0, 0, 8, 2, 1).range(0, 1).steps(4);
        helper.assertTrue(near(step(snapped, 0, ControlPhase.DRAG, 0, 0, 3, 0, 0), 0.5), "a drag should snap to the nearest step");
        helper.succeed();
    }

    private static void controlsApplyEvents(GameTestHelper helper) {
        Piece piece = place(helper, TEST_CONSOLE, 0, 0);
        Thing thing = piece.thing;
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(thing);
        ServerPlayer player = TestPlayers.mock(helper);
        Vector2f none = new Vector2f();
        Vector2f dialAt = new Vector2f(4, 0);
        Vector2f dialMoved = new Vector2f(4, -4);
        helper.assertTrue(ThingControls.apply(player, thing, "btn", ControlPhase.PRESS, none, none, 0) && module.lamp, "a press should light the lamp");
        helper.assertTrue(ThingControls.apply(player, thing, "btn", ControlPhase.RELEASE, none, none, 0) && !module.lamp, "a release should put it out");
        ThingControls.apply(player, thing, "sw", ControlPhase.PRESS, none, none, 0);
        ThingControls.apply(player, thing, "sw", ControlPhase.PRESS, none, none, 0);
        helper.assertTrue(module.value == 2, "two presses should reach 2, got " + module.value);
        helper.assertTrue(ThingControls.apply(player, thing, "dial", ControlPhase.DRAG, dialAt, dialMoved, 0), "a dial drag should change the level");
        helper.assertTrue(near(module.level, 1 / 3.0), "the level should be a third, got " + module.level);
        Double read = ThingControls.value(thing, ThingControls.get(TEST_CONSOLE, "dial"));
        helper.assertTrue(read != null && near(read, module.level), "value should read the bound field, got " + read);
        module.cancelPointed = true;
        int pointed = module.pointed;
        helper.assertTrue(!ThingControls.apply(player, thing, "dial", ControlPhase.DRAG, dialAt, dialMoved, 0), "a cancelled pointer should change nothing");
        helper.assertTrue(near(module.level, 1 / 3.0) && module.pointed == pointed + 1, "the level should stay and the event should be counted");
        module.cancelPointed = false;
        module.changeTo = 5;
        ThingControls.apply(player, thing, "dial", ControlPhase.DRAG, dialAt, dialMoved, 0);
        helper.assertTrue(module.level == 1, "a handler's out of range value should be clamped, got " + module.level);
        module.changeTo = Double.NaN;
        module.level = 0.5;
        module.cancelChange = true;
        helper.assertTrue(!ThingControls.apply(player, thing, "dial", ControlPhase.DRAG, dialAt, dialMoved, 0) && module.level == 0.5, "a cancelled change should keep the old value");
        module.cancelChange = false;
        Matrix4d world = ThingControls.toWorld(thing, "dial");
        Vector3d centre = world.transformPosition(new Vector3d());
        Vector2f hit = ThingControls.pointAt(thing, "dial", new Vec3(centre.x, centre.y + 1, centre.z), new Vec3(centre.x, centre.y, centre.z));
        helper.assertTrue(hit != null && Math.abs(hit.x) < 1.0E-3 && Math.abs(hit.y) < 1.0E-3, "a line straight down onto the dial should hit its middle, got " + hit);
        CompoundTag tag = new CompoundTag();
        tag.putUUID("thing", thing.id());
        tag.putString("control", "btn");
        tag.putByte("phase", (byte) ControlPhase.PRESS.ordinal());
        Vec3 anchor = Vec3.atCenterOf(thing.root().anchor());
        player.setPos(anchor.x + 50, anchor.y, anchor.z);
        ThingControls.handle(player, tag);
        helper.assertTrue(!module.lamp, "a player 50 blocks away should not reach the control");
        player.setPos(anchor.x, anchor.y, anchor.z);
        ThingControls.handle(player, tag);
        helper.assertTrue(module.lamp, "a player beside the thing should reach the control");
        helper.succeed();
    }

    private static void dragFindsSlotAndGrid(GameTestHelper helper) {
        BlockPos host = host(helper);
        Piece mount = place(helper, PORT_MOUNT, 0, 0);
        Piece canister = place(helper, PORT_CANISTER, 20, 4);
        Player player = TestPlayers.mock(helper);
        Vec3 seat = Vec3.atLowerCornerOf(host).add(0.5, 0, 0.5);
        ThingDrag.Target onSeat = ThingDrag.find(player, canister.thing, seat.add(0, 1.5, 0), seat.add(0, -0.5, 0), 0);
        helper.assertTrue(onSeat != null && onSeat.fits() && onSeat.place() instanceof ThingPlace.InSlot slot && slot.parent() == mount.thing && "seat".equals(slot.slot()),
                "a drag over the mount should land on its seat: " + onSeat);
        Vec3 floor = Vec3.atLowerCornerOf(helper.absolutePos(new BlockPos(3, 0, 3))).add(0.5, 0, 0.5);
        ThingDrag.Target onFloor = ThingDrag.find(player, canister.thing, floor.add(0, 2, 0), floor.add(0, 0.5, 0), 0);
        helper.assertTrue(onFloor != null && onFloor.fits() && onFloor.place() instanceof ThingPlace.InGrid, "a drag over bare floor should land in the grid: " + onFloor);
        helper.assertTrue(Things.move(canister.thing, onSeat.place(), Things.RemoveReason.PLAYER) && canister.thing.parent() == mount.thing, "letting go over the seat should put it there");
        helper.succeed();
    }

    private static void blockThingLifecycle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlock(pos, EmpiricTestBlocks.THING_BLOCK.get().defaultBlockState(), 3);
        Thing block = BlockThings.find(level, pos);
        helper.assertTrue(block != null && block.type() == BLOCK_MOUNT && block.isLive(), "the placed block isn't a live thing: " + block);
        helper.assertTrue(Things.find(level, block.id()) == block && block.root() == BlockThings.root(level, pos), "the block's thing isn't indexed under its root");
        Thing canister = detached(PORT_CANISTER, 4);
        helper.assertTrue(Things.insert(block, canister, "seat", Pose.IDENTITY) && canister.isLive(), "the canister should go on the block's mount");
        Matrix4d seat = ThingPorts.toWorld(canister, "valve");
        helper.assertTrue(seat != null && Math.abs(seat.m31() - (pos.getY() + 1 + 0.5)) < 1.0E-4, "the canister should stand on the block's top: " + seat);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(!block.isLive() && !canister.isLive() && BlockThings.find(level, pos) == null, "breaking the block should end its things");
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1));
        helper.assertTrue(drops.size() == 1 && drops.getFirst().getItem().getItem() == PORT_CANISTER.newStack().getItem(), "the canister should drop as its item, got " + drops);
        helper.succeed();
    }

    private static void blockThingLiftPlace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos to = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlock(from, EmpiricTestBlocks.THING_BLOCK.get().defaultBlockState(), 3);
        Thing block = BlockThings.find(level, from);
        helper.assertTrue(block != null, "the placed block isn't a thing");
        EmpiricTestModules.THING_VALUE.attach(block).value = 6;
        Thing canister = detached(PORT_CANISTER, 4);
        helper.assertTrue(Things.insert(block, canister, "seat", Pose.IDENTITY), "the canister should go on the seat");
        ServerPlayer player = TestPlayers.mock(helper);
        helper.assertTrue(BlockThings.liftInto(player, InteractionHand.MAIN_HAND, from), "the block should lift into an empty hand");
        helper.assertTrue(level.getBlockState(from).isAir(), "the lifted block is still there");
        helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(from).inflate(2)).isEmpty(), "lifting dropped items");
        Thing held = HeldThings.get(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(held != null && held.id().equals(block.id()), "the hand doesn't hold the block's thing: " + held);
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(held).value == 6, "the held thing lost its module state");
        helper.assertTrue(held.children().size() == 1 && held.children().getFirst().id().equals(canister.id()), "the held thing lost its canister");
        helper.assertTrue(BlockThings.placeFrom(player, InteractionHand.MAIN_HAND, to), "the held thing should place as a block");
        Thing placed = BlockThings.find(level, to);
        helper.assertTrue(placed != null && placed.id().equals(block.id()) && placed.isLive(), "the placed block has another thing: " + placed);
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(placed).value == 6, "the placed thing lost its module state");
        helper.assertTrue(placed.children().size() == 1 && placed.children().getFirst().id().equals(canister.id()), "the placed thing lost its canister");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "the hand should be empty after placing");
        helper.succeed();
    }

    // A held thing moved into a block's slot keeps its id, and the client builds a new copy of it from the block's new
    // shape. The full sync of its modules, with what ParentChanged set, must reach the client after that shape and in
    // the same tick, or it lands on the client's old held copy
    private static void slotMoveSyncsAfterShape(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(pos, EmpiricTestBlocks.THING_BLOCK.get().defaultBlockState(), 3);
        Thing block = BlockThings.find(level, pos);
        ServerPlayer player = TestPlayers.mock(helper);
        player.setPos(Vec3.atCenterOf(pos));
        level.getChunkSource().move(player);
        List<CustomPacketPayload> sent = TestPlayers.capture(player);
        Thing canister = detached(PORT_CANISTER, 0);
        EmpiricTestModules.THING_VALUE.get(canister).lampInBlock = true;
        helper.assertTrue(HeldThings.adopt(player, InteractionHand.MAIN_HAND, canister), "the canister should go into the hand");
        helper.runAfterDelay(1, () -> {
            sent.clear();
            helper.assertTrue(Things.move(canister, new ThingPlace.InSlot(block, "seat", Pose.IDENTITY), Things.RemoveReason.PLAYER), "the canister should move into the block's seat");
            helper.assertTrue(EmpiricTestModules.THING_VALUE.get(canister).lamp, "ParentChanged should have lit the canister");
            helper.runAfterDelay(1, () -> {
                ModuleSystem modules = EmpiricCore.modules();
                int shape = -1;
                int full = -1;
                for (int i = 0; i < sent.size(); i++) {
                    if (!(sent.get(i) instanceof ModuleSyncS2CPacket packet)) {
                        continue;
                    }
                    DataBuffer data = EmpiricBuffers.buffer(packet.data());
                    ModuleSystem.Target target = modules.readTarget(data, Side.SERVER, modules.specs().context(Encoding.PACKED));
                    if (target.type() == BlockThingRoot.TYPE) {
                        shape = i;
                    } else if (target.attachment() == canister && target.type() == EmpiricTestModules.THING_VALUE && data.takeBoolean()) {
                        full = i;
                    }
                }
                helper.assertTrue(shape >= 0, "the viewer didn't get the block's new shape");
                helper.assertTrue(full > shape, "the canister's full sync should follow the shape in the same tick, shape at " + shape + ", full at " + full);
                helper.succeed();
            });
        });
    }

    private static void blockThingMoves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos other = helper.absolutePos(new BlockPos(3, 2, 3));
        BlockPos stone = helper.absolutePos(new BlockPos(1, 2, 3));
        level.setBlock(from, EmpiricTestBlocks.THING_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
        Thing block = BlockThings.find(level, from);
        helper.assertTrue(block != null, "the placed block isn't a thing");
        helper.assertTrue(Things.where(block) instanceof ThingPlace.AsBlock where && where.pos().equals(from), "the block thing isn't as a block at its position: " + Things.where(block));
        ServerPlayer player = TestPlayers.mock(helper);
        helper.assertTrue(Things.move(block, new ThingPlace.InHand(player, InteractionHand.MAIN_HAND), Things.RemoveReason.PLAYER), "the block thing should move to the hand");
        helper.assertTrue(level.getBlockState(from).isAir(), "the moved block is still there");
        helper.assertTrue(HeldThings.get(player, InteractionHand.MAIN_HAND) == block, "the hand doesn't hold the block's thing");
        helper.assertTrue(Things.move(block, new ThingPlace.AsBlock(level, other), Things.RemoveReason.PLAYER), "the held thing should move to a block");
        helper.assertTrue(level.getBlockState(other).is(EmpiricTestBlocks.THING_BLOCK.get()), "the block isn't there");
        helper.assertTrue(BlockThings.find(level, other) == block, "the block has another thing object");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "the hand should be empty after placing");
        helper.assertTrue(!Things.move(block, new ThingPlace.AsBlock(level, stone), Things.RemoveReason.PLAYER), "a block shouldn't move into stone");
        helper.assertTrue(Things.where(block) instanceof ThingPlace.AsBlock still && still.pos().equals(other) && BlockThings.find(level, other) == block, "the refused move changed where the thing is");
        helper.assertTrue(level.getBlockState(stone).is(Blocks.STONE), "the stone changed");
        EmpiricTestModules.THING_VALUE.attach(block).value = 7;
        helper.assertTrue(BlockThings.liftInto(player, InteractionHand.MAIN_HAND, other), "the block thing should lift into the hand again");
        BlockHitResult top = new BlockHitResult(Vec3.atCenterOf(stone).add(0, 0.5, 0), Direction.UP, stone, false);
        InteractionResult used = player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, top));
        BlockPos above = stone.above();
        helper.assertTrue(used.consumesAction() && BlockThings.find(level, above) == block, "using the held block's item should place that thing, not a new one: " + used);
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(block) != null && EmpiricTestModules.THING_VALUE.get(block).value == 7, "the placed thing lost its module");
        helper.assertTrue(player.getMainHandItem().isEmpty() && HeldThings.get(player, InteractionHand.MAIN_HAND) == null, "the hand still holds the placed thing");
        helper.succeed();
    }

    private static void blockThingDocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos posA = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos posB = posA.east();
        level.setBlock(posA, EmpiricTestBlocks.THING_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(posB, EmpiricTestBlocks.THING_BLOCK.get().defaultBlockState(), 3);
        Thing a = BlockThings.find(level, posA);
        Thing b = BlockThings.find(level, posB);
        helper.assertTrue(a != null && b != null, "the blocks aren't things");
        EmpiricTestModules.ThingValue moduleA = EmpiricTestModules.THING_VALUE.attach(a);
        EmpiricTestModules.ThingValue moduleB = EmpiricTestModules.THING_VALUE.attach(b);
        helper.assertTrue(ThingDocks.dock(a, "seat", b), "the second block should dock at the seat");
        helper.assertTrue(b.id().equals(ThingDocks.docked(a, "seat")) && ThingDocks.dockedThing(a, "seat") == b, "the mount doesn't know what is docked");
        helper.assertTrue(new ThingDocks.Link(a.id(), "seat").equals(ThingDocks.dockedTo(b)) && ThingDocks.dockedTo(a) == null, "the docked thing doesn't know its mount");
        helper.assertTrue(moduleA.dockChanges.size() == 1 && moduleA.dockChanges.getFirst().asMount() && moduleA.dockChanges.getFirst().docked(), "the mount wasn't told");
        helper.assertTrue(moduleB.dockChanges.size() == 1 && !moduleB.dockChanges.getFirst().asMount() && moduleB.dockChanges.getFirst().other().equals(a.id()), "the docked thing wasn't told");
        helper.assertTrue(!ThingDocks.dock(a, "seat", b) && !ThingDocks.dock(a, "nowhere", b), "a second dock or a missing port should be refused");
        Thing copy = detached(BLOCK_MOUNT, 0);
        Things.load(Things.save(a, level.registryAccess()), copy, Side.SERVER, level.registryAccess());
        helper.assertTrue(b.id().equals(ThingDocks.docked(copy, "seat")), "the dock didn't survive saving");
        level.setBlock(posB, Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(ThingDocks.docked(a, "seat") == null, "breaking the docked block should clear the dock");
        helper.assertTrue(moduleA.dockChanges.size() == 2 && !moduleA.dockChanges.getLast().docked(), "the mount wasn't told about the undock");
        helper.succeed();
    }

    private static ArmorStand stand(GameTestHelper helper) {
        return helper.spawn(EntityType.ARMOR_STAND, new BlockPos(2, 1, 2));
    }

    private static int liveCount(UUID id) {
        int count = 0;
        for (Thing thing : ThingSystem.loaded(Side.SERVER)) {
            if (thing.id().equals(id)) {
                count++;
            }
        }
        return count;
    }

    private static void entityRootPutTake(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArmorStand stand = stand(helper);
        EntityThingRoot root = EntityThings.of(stand);
        Thing card = detached(CARD, 3);
        helper.assertTrue(root.put("belt", card), "a card should go into belt");
        helper.assertTrue(card.isLive() && Things.find(level, card.id()) == card, "a card on a loaded entity should be live");
        helper.assertTrue(root.get("belt") == card && root.all().size() == 1, "the root should hold the card");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(card).entered == 1, "the module should see EnteredRoot");
        helper.assertTrue(!root.put("belt", detached(CARD, 4)), "a taken slot should refuse another thing");
        Thing taken = root.take("belt");
        helper.assertTrue(taken == card && !card.isLive() && card.root() == null, "take should give the card back detached");
        helper.assertTrue(Things.find(level, card.id()) == null, "a taken card should leave the index");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(card) != null && EmpiricTestModules.THING_VALUE.get(card).value == 3, "the module should be kept");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(card).left == 1, "the module should see LeftRoot");
        helper.assertTrue(root.take("belt") == null, "an empty slot should give nothing");
        helper.succeed();
    }

    private static void entityRootSaveLoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArmorStand stand = stand(helper);
        Thing console = detached(CONSOLE, 1);
        Thing card = detached(CARD, 2);
        helper.assertTrue(Things.insert(console, card, "card_a", Pose.of(1, 2, 3, 0)), "the card should go into the console");
        helper.assertTrue(EntityThings.of(stand).put("back", console), "the console should go on the entity");
        CompoundTag tag = stand.saveWithoutId(new CompoundTag());
        helper.assertTrue(tag.contains("empiric:things"), "the entity should save its things");
        ArmorStand copy = new ArmorStand(level, stand.getX(), stand.getY(), stand.getZ());
        copy.load(tag);
        copy.setUUID(UUID.randomUUID());
        level.addFreshEntity(copy);
        EntityThingRoot root = EntityThings.find(copy);
        helper.assertTrue(root != null && root.all().size() == 1, "the copy should hold one thing");
        Thing loaded = root.get("back");
        helper.assertTrue(loaded != null && loaded.type() == CONSOLE && loaded.children().size() == 1, "the copy should hold the console with its card");
        Thing loadedCard = loaded.children().get(0);
        helper.assertTrue(loadedCard.type() == CARD && "card_a".equals(loadedCard.slot()), "the card should keep its slot");
        helper.assertTrue(loaded.isLive() && loadedCard.isLive(), "the things should be live on the loaded entity");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(loaded).value == 1, "the console value should come back");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(loadedCard).value == 2, "the card value should come back");
        helper.succeed();
    }

    private static void entityRestoreKeepsIds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArmorStand stand = stand(helper);
        Thing card = detached(CARD, 5);
        UUID id = card.id();
        helper.assertTrue(EntityThings.of(stand).put("belt", card), "the card should go on the entity");
        ArmorStand copy = new ArmorStand(level, stand.getX(), stand.getY(), stand.getZ());
        copy.restoreFrom(stand);
        stand.remove(Entity.RemovalReason.CHANGED_DIMENSION);
        level.addFreshEntity(copy);
        EntityThingRoot root = EntityThings.find(copy);
        Thing moved = root == null ? null : root.get("belt");
        helper.assertTrue(moved != null && moved.id().equals(id), "a restored copy, as after a dimension change, should keep the thing's id, got " + (moved == null ? null : moved.id()));
        helper.assertTrue(moved.isLive() && liveCount(id) == 1, "the restored thing should be live once");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(moved).value == 5, "the restored thing should keep its module value");
        helper.succeed();
    }

    private static void gridSlotEntityAndBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece piece = place(helper, CARD, 10, 10);
        EmpiricTestModules.THING_VALUE.attach(piece.thing).value = 7;
        UUID id = piece.id;
        helper.assertTrue(liveCount(id) == 1, "the placed card should be in the index once");
        Thing card = Parts.detach(level, host, id);
        helper.assertTrue(card != null && card == piece.thing && card.id().equals(id), "detach should return the same thing");
        helper.assertTrue(!card.isLive() && card.root() == null && find(level, host, id) == null && liveCount(id) == 0, "a detached card should be out of the world");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(card).value == 7, "the module should survive detach");
        Piece console = place(helper, CONSOLE, 0, 0);
        helper.assertTrue(Things.insert(console.thing, card, "card_a", Pose.IDENTITY), "the card should go into the console");
        helper.assertTrue(card.isLive() && liveCount(id) == 1 && EmpiricTestModules.THING_VALUE.get(card).value == 7, "the card in the socket should be live once");
        helper.assertTrue(Things.remove(card, Things.RemoveReason.PLAYER), "the card should come out of the socket");
        helper.assertTrue(liveCount(id) == 0, "a removed card should be out of the index");
        ArmorStand stand = stand(helper);
        EntityThingRoot root = EntityThings.of(stand);
        helper.assertTrue(root.put("belt", card), "the card should go on the entity");
        helper.assertTrue(card.isLive() && liveCount(id) == 1 && EmpiricTestModules.THING_VALUE.get(card).value == 7, "the card on the entity should be live once");
        Thing taken = root.take("belt");
        helper.assertTrue(taken == card && liveCount(id) == 0, "the card should come off the entity");
        Piece back = Parts.attach(level, new Spot(host, 10, 0, 10), card);
        helper.assertTrue(back != null && back.thing == card && back.id.equals(id), "the card should go back into the grid with its id");
        helper.assertTrue(card.isLive() && liveCount(id) == 1 && Things.find(level, id) == card, "the card in the grid should be live once");
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(card).value == 7, "the module value should still be 7");
        helper.assertTrue(Parts.attach(level, new Spot(host, 12, 0, 12), card) == null, "a live thing can't be attached again");
        helper.succeed();
    }

    private static void swapHands(Player player) {
        ItemStack main = player.getMainHandItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, player.getOffhandItem());
        player.setItemInHand(InteractionHand.OFF_HAND, main);
        HeldThings.refresh(player);
    }

    private static void heldThings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        Thing packed = detached(PLAIN, 7);
        UUID id = packed.id();
        ItemStack stack = Things.pack(packed);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        HeldThings.refresh(player);
        Thing held = HeldThings.get(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(held != null && held.id().equals(id) && held.isLive() && Things.find(level, id) == held, "a held part should be live with its stack's id");
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.get(held);
        helper.assertTrue(module != null && module.value == 7 && module.entered == 1, "the held thing's module should load from the stack and see EnteredRoot");
        HeldThings.refresh(player);
        helper.assertTrue(HeldThings.get(player, InteractionHand.MAIN_HAND) == held, "the same stack should keep the same live thing");
        module.value = 9;
        ItemStack copy = stack.copy();
        player.setItemInHand(InteractionHand.OFF_HAND, copy);
        HeldThings.refresh(player);
        Thing other = HeldThings.get(player, InteractionHand.OFF_HAND);
        helper.assertTrue(other != null && !other.id().equals(id), "a copy held next to the original should get a fresh id, got " + (other == null ? "nothing" : other.id()));
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(other) != null && EmpiricTestModules.THING_VALUE.get(other).value == 9, "a copy should carry the state the held thing had when it was copied");
        swapHands(player);
        helper.assertTrue(HeldThings.get(player, InteractionHand.OFF_HAND) == held && HeldThings.get(player, InteractionHand.MAIN_HAND) == other && held.isLive(), "swapping hands should keep both live things");
        helper.assertTrue(held.root() instanceof HandRoot hand && hand.hand() == InteractionHand.OFF_HAND && module.value == 9 && module.left == 1 && module.entered == 2, "the swapped thing should move to the off hand root, seeing LeftRoot and EnteredRoot once");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        HeldThings.refresh(player);
        swapHands(player);
        helper.assertTrue(HeldThings.get(player, InteractionHand.OFF_HAND) == other && HeldThings.get(player, InteractionHand.MAIN_HAND) == null, "swapping into an empty hand should keep the live thing");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        HeldThings.refresh(player);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        HeldThings.refresh(player);
        held = HeldThings.get(player, InteractionHand.MAIN_HAND);
        module = EmpiricTestModules.THING_VALUE.get(held);
        helper.assertTrue(held != null && held.id().equals(id) && module != null && module.value == 9, "the stack should come back with its state after leaving the hand");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        HeldThings.refresh(player);
        helper.assertTrue(!held.isLive() && Things.find(level, id) == null && module.left == 1, "a thing whose stack left the hand should go dormant and see LeftRoot");
        Thing back = Things.unpack(stack, Side.SERVER);
        helper.assertTrue(back.id().equals(id), "the stack should still name the thing, got " + back.id());
        ArmorStand stand = stand(helper);
        EntityThings.of(stand).put("belt", back);
        EmpiricTestModules.ThingValue restored = EmpiricTestModules.THING_VALUE.get(back);
        helper.assertTrue(restored != null && restored.value == 9, "the stack should have the state written back when it left the hand, got " + (restored == null ? "nothing" : restored.value));
        helper.succeed();
    }

    private static void entityDestroyedDropsThings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArmorStand stand = stand(helper);
        Thing card = detached(CARD, 5);
        UUID id = card.id();
        helper.assertTrue(EntityThings.of(stand).put("belt", card), "the card should go on the entity");
        stand.discard();
        helper.assertTrue(Things.find(level, id) == null, "the card should be gone from the index");
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, new AABB(stand.blockPosition()).inflate(4));
        boolean dropped = false;
        for (ItemEntity item : items) {
            dropped |= item.getItem().has(EmpiricDataComponents.THING.get());
        }
        helper.assertTrue(dropped, "a stack carrying the card should drop");
        helper.succeed();
    }

    private static boolean hasKey(Tag tag, String key) {
        if (tag instanceof CompoundTag compound) {
            if (compound.contains(key)) {
                return true;
            }
            for (String name : compound.getAllKeys()) {
                if (hasKey(compound.get(name), key)) {
                    return true;
                }
            }
        } else if (tag instanceof ListTag list) {
            for (Tag entry : list) {
                if (hasKey(entry, key)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Vec3 pixel(BlockPos host, Piece piece, double x, double y, double z) {
        return Vec3.atLowerCornerOf(host).add((piece.x + x) / 16, (piece.y + y) / 16, (piece.z + z) / 16);
    }

    private static Player playerAbove(GameTestHelper helper, GameType type, Vec3 target) {
        Player player = helper.makeMockPlayer(type);
        player.moveTo(target.x, target.y + 1 - player.getEyeHeight(), target.z, 0, 90);
        return player;
    }

    private static boolean useEmpty(GameTestHelper helper, Piece piece, Player player, Vec3 target) {
        OctLevel oct = OctLevel.get(helper.getLevel());
        BlockPos host = host(helper);
        BlockState state = oct.getOctState(host, piece.anchor());
        BlockHitResult hit = new BlockHitResult(target, Direction.UP, host, false);
        return ((PartOctBlock) state.getBlock()).useWithoutItem(state, oct, host, piece.anchor(), player, hit).consumesAction();
    }

    private static boolean useHeld(GameTestHelper helper, Piece piece, Player player, ItemStack stack, Vec3 target) {
        OctLevel oct = OctLevel.get(helper.getLevel());
        BlockPos host = host(helper);
        BlockState state = oct.getOctState(host, piece.anchor());
        BlockHitResult hit = new BlockHitResult(target, Direction.UP, host, false);
        return ((PartOctBlock) state.getBlock()).useItemOn(stack, state, oct, host, piece.anchor(), player, InteractionHand.MAIN_HAND, hit).consumesAction();
    }

    private static int held(Player player, Item item) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static void updateTagHasNoModuleBytes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Piece console = place(helper, CONSOLE, 4, 4);
        EmpiricTestModules.THING_VALUE.attach(console.thing).value = 5;
        Thing card = detached(CARD, 3);
        helper.assertTrue(Things.insert(console.thing, card, "card_a", Pose.IDENTITY), "the card should go in");
        FullOctBlockEntity entity = FullOctBlockEntity.get(level, host(helper)).orElseThrow();
        CompoundTag update = entity.getUpdateTag(level.registryAccess());
        CompoundTag save = entity.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(hasKey(update, "children"), "an update tag should keep the structure");
        helper.assertTrue(!hasKey(update, "modules"), "an update tag shouldn't carry module bytes");
        helper.assertTrue(hasKey(save, "modules"), "a save tag should carry module bytes");
        helper.succeed();
    }

    private static void aimPicksSocket(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece console = place(helper, AIM_CONSOLE, 4, 4);
        Vec3 above = pixel(host, console, 2.5, 5 + 16, 2.5);
        Vec3 below = pixel(host, console, 2.5, 2, 2.5);
        ThingTarget slot = ThingAim.pick(level, above, below);
        helper.assertTrue(slot != null && slot.thing() == null && "card_a".equals(slot.slot()) && slot.owner() == console.thing, "a ray at the socket should find the empty slot, got " + slot);
        Thing card = detached(CARD, 1);
        helper.assertTrue(Things.insert(console.thing, card, "card_a", Pose.IDENTITY), "the card should go in");
        ThingTarget child = ThingAim.pick(level, above, below);
        helper.assertTrue(child != null && child.thing() == card, "a ray at the socket should find the card, got " + child);
        Vec3 sideFrom = pixel(host, console, -4, 2, 4);
        Vec3 sideTo = pixel(host, console, 12, 2, 4);
        helper.assertTrue(ThingAim.pick(level, sideFrom, sideTo) == null, "a ray at the side of the body should find nothing");
        helper.succeed();
    }

    private static void useEmptySlotInserts(GameTestHelper helper) {
        BlockPos host = host(helper);
        Piece console = place(helper, AIM_CONSOLE, 4, 4);
        Vec3 target = pixel(host, console, 2.5, 5, 2.5);
        Player player = playerAbove(helper, GameType.SURVIVAL, target);
        ItemStack stack = CARD.newStack();
        stack.setCount(2);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(useHeld(helper, console, player, stack, target), "using the socket with a card should be handled");
        List<Thing> children = console.thing.children("card_a");
        helper.assertTrue(children.size() == 1 && children.get(0).type() == CARD, "the card should be in card_a");
        helper.assertTrue(stack.getCount() == 1, "the stack should shrink by one, got " + stack.getCount());
        helper.succeed();
    }

    private static void useChildTakesIt(GameTestHelper helper) {
        BlockPos host = host(helper);
        Piece console = place(helper, AIM_CONSOLE, 4, 4);
        Item cardItem = CARD.newStack().getItem();
        Thing free = detached(CARD, 1);
        Thing locked = detached(CARD, 2);
        helper.assertTrue(Things.insert(console.thing, free, "card_a", Pose.IDENTITY), "the first card should go in");
        helper.assertTrue(Things.insert(console.thing, locked, "card_b", Pose.IDENTITY), "the second card should go in");
        Player player = playerAbove(helper, GameType.SURVIVAL, pixel(host, console, 6.5, 5, 2.5));
        helper.assertTrue(useEmpty(helper, console, player, pixel(host, console, 6.5, 5, 2.5)), "a use on a locked card should be handled with a message");
        helper.assertTrue(locked.parent() == console.thing && held(player, cardItem) == 0, "the locked card should stay");
        player = playerAbove(helper, GameType.SURVIVAL, pixel(host, console, 2.5, 5, 2.5));
        helper.assertTrue(useEmpty(helper, console, player, pixel(host, console, 2.5, 5, 2.5)), "taking a card should be handled");
        helper.assertTrue(console.thing.children("card_a").isEmpty(), "the card should be out of card_a");
        helper.assertTrue(held(player, cardItem) == 1, "the player should hold the card, got " + held(player, cardItem));
        helper.succeed();
    }

    private static void slotUsedCanCancel(GameTestHelper helper) {
        BlockPos host = host(helper);
        Piece console = place(helper, AIM_CONSOLE, 4, 4);
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(console.thing);
        module.cancelSlotUse = true;
        Vec3 target = pixel(host, console, 2.5, 5, 2.5);
        Player player = playerAbove(helper, GameType.SURVIVAL, target);
        ItemStack stack = CARD.newStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(useHeld(helper, console, player, stack, target), "a cancelled slot use counts as handled");
        helper.assertTrue(module.slotUsed == 1, "the module should see the slot use, got " + module.slotUsed);
        helper.assertTrue(console.thing.children().isEmpty() && stack.getCount() == 1, "a cancelled slot use shouldn't insert");
        module.cancelSlotUse = false;
        helper.assertTrue(useHeld(helper, console, player, stack, target), "an uncancelled slot use should be handled");
        helper.assertTrue(module.slotUsed == 2 && console.thing.children().size() == 1, "the card should go in now");
        helper.succeed();
    }

    private static void slotPitchTurnsChild(GameTestHelper helper) {
        Thing parent = new Thing(UUID.randomUUID(), PITCHED, PITCHED.newStack());
        Thing child = new Thing(UUID.randomUUID(), CARD, CARD.newStack());
        helper.assertTrue(Things.insert(parent, child, "tilt", Pose.IDENTITY), "the card should go in the tilted socket");
        Matrix4f frame = child.toRootPixels();
        Vector3f origin = frame.transformPosition(new Vector3f());
        helper.assertTrue(Math.abs(origin.x - 2) < 1.0E-4 && Math.abs(origin.y - 3) < 1.0E-4 && Math.abs(origin.z - 4) < 1.0E-4, "the card should sit at 2,3,4, got " + origin);
        Vector3f up = frame.transformDirection(new Vector3f(0, 1, 0));
        helper.assertTrue(Math.abs(up.x) < 1.0E-4 && Math.abs(up.y) < 1.0E-4 && Math.abs(up.z + 1) < 1.0E-4, "the card's +y should lie along the parent's -z, got " + up);
        Vector3f forward = frame.transformDirection(new Vector3f(0, 0, 1));
        helper.assertTrue(Math.abs(forward.y - 1) < 1.0E-4, "the card's +z should point up, got " + forward);
        helper.succeed();
    }

    private static void socketAttachments(GameTestHelper helper) {
        PartType plain = PartType.builder(id("test_attach_plain"), 2, 2, 2).build();
        PartType magazine = PartType.builder(id("test_attach_magazine"), 4, 6, 8)
                .with(PartModules.ATTACHMENTS, Attachments.of(PointSpec.of("stanag", 2, 3, 4).aimed(30, 0, 0))).build();
        PartType other = PartType.builder(id("test_attach_other"), 2, 2, 2).build();
        SlotSpec spec = SlotSpec.socket("mag", 8, 6, 10, "stanag", plain.id().toString());
        spec.yaw = 90;
        Matrix4f frame = Thing.slotFrame(spec, Pose.IDENTITY, magazine);
        Vector3f landed = frame.transformPosition(new Vector3f(2, 3, 4));
        helper.assertTrue(landed.distance(8, 6, 10) < 1.0E-4, "the attachment should land on the socket, got " + landed);
        Vector3f attachmentZ = ThingAttachments.frame(ThingAttachments.get(magazine, "stanag")).transformDirection(new Vector3f(0, 0, 1));
        Vector3f aimed = frame.transformDirection(attachmentZ);
        Vector3f socketZ = Thing.slotFrame(spec, Pose.IDENTITY).transformDirection(new Vector3f(0, 0, 1));
        helper.assertTrue(aimed.distance(socketZ) < 1.0E-4, "the attachment's +z should follow the socket's, got " + aimed + " not " + socketZ);
        Matrix4f keeps = Thing.slotFrame(spec, Pose.IDENTITY, plain);
        helper.assertTrue(keeps.equals(Thing.slotFrame(spec, Pose.IDENTITY), 1.0E-6f), "a part matched by id should keep the socket's own frame");
        helper.assertTrue(ThingAttachments.matching(spec, plain) == null && ThingAttachments.matching(spec, magazine) != null, "only the magazine should match by an attachment");
        helper.assertTrue(ThingAttachments.accepts(spec, magazine, magazine.newStack()), "the socket should accept an attachment id");
        helper.assertTrue(ThingAttachments.accepts(spec, plain, plain.newStack()), "the socket should accept a part id");
        helper.assertTrue(!ThingAttachments.accepts(spec, other, other.newStack()), "the socket shouldn't accept a part with neither");
        helper.succeed();
    }

    private static void stackSocketShowsTop(GameTestHelper helper) {
        String card = Empiric.MODID + ":test_thing_card";
        SlotSpec stackSocket = socket("stack", card);
        stackSocket.capacity = 3;
        stackSocket.stack = true;
        SlotSpec stackBay = socket("bay", card);
        stackBay.kind = SlotKind.BAY;
        stackBay.width = 12;
        stackBay.height = 12;
        stackBay.depth = 12;
        stackBay.capacity = 3;
        stackBay.stack = true;
        PartType holder = PartType.builder(id("test_stack_holder"), 12, 12, 12).with(PartModules.SLOTS, slots(stackSocket, stackBay)).build();
        for (String slot : List.of("stack", "bay")) {
            Thing parent = new Thing(UUID.randomUUID(), holder, holder.newStack());
            List<Thing> cards = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                Thing child = new Thing(UUID.randomUUID(), CARD, CARD.newStack());
                helper.assertTrue(Things.insert(parent, child, slot, Pose.IDENTITY), "card " + i + " should go in " + slot);
                cards.add(child);
            }
            helper.assertTrue(ThingSlots.buried(cards.get(0)) && ThingSlots.buried(cards.get(1)) && !ThingSlots.buried(cards.get(2)), "only the last card should show in " + slot);
            helper.assertTrue(!Things.insert(parent, new Thing(UUID.randomUUID(), CARD, CARD.newStack()), slot, Pose.IDENTITY), "a fourth card shouldn't go in " + slot);
            helper.assertTrue(parent.children(slot).size() == 3, slot + " should hold three cards");
        }
        helper.succeed();
    }

    private static void slotFillNewThing(GameTestHelper helper) {
        Thing thing = Things.unpack(FILLED.newStack(), Side.SERVER);
        Thing inner = thing.children("inner").isEmpty() ? null : thing.children("inner").getFirst();
        helper.assertTrue(inner != null && inner.type() == CARD && inner.parent() == thing, "a new thing should start with a card in its filled socket, got " + thing.children());
        ItemStack stack = FILLED.newStack();
        Things.snapshot(thing, stack);
        Thing again = Things.unpack(stack, Side.SERVER);
        helper.assertTrue(again.children().size() == 1 && again.children().getFirst().id().equals(inner.id()), "a thing from a stack that carries its state shouldn't be filled again, got " + again.children());
        helper.succeed();
    }

    private static void hitboxesFromData(GameTestHelper helper) {
        PartType type = PartTypes.get(id("test_data_hitbox"));
        helper.assertTrue(type != null && PartModules.HITBOXES.get(type) != null, "the data part should have hitboxes");
        Piece piece = place(helper, type, 0, 0);
        List<OrientedBox> boxes = piece.hitBoxes();
        helper.assertTrue(boxes.size() == 1 && !boxes.getFirst().isAligned(), "the yawed hitbox should be an oriented box, got " + boxes);
        Vec3 corner = boxes.getFirst().toBlock(0, 0, 0);
        Vector3f expected = piece.toBlockMatrix().transformPosition(3, 0, 5, new Vector3f());
        helper.assertTrue(Math.abs(corner.x - expected.x) < 1.0E-3 && Math.abs(corner.y - expected.y) < 1.0E-3 && Math.abs(corner.z - expected.z) < 1.0E-3, "the turned corner should be at " + expected + ", got " + corner);
        helper.succeed();
    }

    private static PartType holdType(HoldSpec hold) {
        return PartType.builder(id("test_hold_probe"), 16, 8, 12).with(PartModules.HOLD, hold).build();
    }

    private static void holdGripAndFrame(GameTestHelper helper) {
        PartType plain = PartType.builder(id("test_hold_plain"), 16, 8, 12).build();
        helper.assertTrue(near(HoldSpec.defaultGrip(plain), 8, 4, 2), "the default grip should be the middle with z a sixth of the depth, got " + HoldSpec.defaultGrip(plain));
        helper.assertTrue(near(HoldSpec.of(plain).grip(plain), 8, 4, 2), "a part with no hold should use the default grip");
        PartType held = holdType(new HoldSpec());
        Vector3f grip = HoldSpec.defaultGrip(held);
        Matrix4f hand = new Matrix4f().translate(3, 4, 5);
        Vector3f at = HoldSpec.toHand(hand, held, new Vector3f()).transformPosition(grip, new Vector3f());
        helper.assertTrue(near(at, 3, 4, 5), "the grip should land on the hand point, got " + at);
        Vector3f offset = HoldSpec.toHand(new Matrix4f(), held, new Vector3f(1, 2, 3)).transformPosition(grip, new Vector3f());
        helper.assertTrue(near(offset, 1, 2, 3), "the grip should land on the fist offset, got " + offset);
        Vector3f forward = HoldSpec.toHand(new Matrix4f(), held, new Vector3f()).transformDirection(new Vector3f(0, 0, 1));
        helper.assertTrue(near(forward, 0, 0, 1), "a zero rotation should keep +z forward, got " + forward);
        HoldSpec turned = new HoldSpec();
        turned.yaw = 90;
        Vector3f yawed = HoldSpec.toHand(new Matrix4f(), holdType(turned), new Vector3f()).transformDirection(new Vector3f(0, 0, 1));
        helper.assertTrue(near(yawed, 1, 0, 0), "a yaw of 90 should turn +z to +x, got " + yawed);
        turned.yaw = 0;
        turned.pitch = 90;
        Vector3f pitched = HoldSpec.toHand(new Matrix4f(), holdType(turned), new Vector3f()).transformDirection(new Vector3f(0, 0, 1));
        helper.assertTrue(near(pitched, 0, 1, 0), "a pitch of 90 should tilt +z up, got " + pitched);
        HoldSpec gripped = new HoldSpec();
        gripped.grip = new Vector3f(2, 2, 2);
        gripped.yaw = 90;
        Vector3f fist = HoldSpec.toHand(new Matrix4f(), holdType(gripped), new Vector3f()).transformPosition(new Vector3f(2, 2, 2), new Vector3f());
        helper.assertTrue(near(fist, 0, 0, 0), "a set grip should stay on the fist when the part turns, got " + fist);
        helper.succeed();
    }

    private static void holdAndPointsFromData(GameTestHelper helper) {
        JsonObject types = JsonParser.parseString("{\"empiric:hold\":{\"grip\":[1,2,3],\"yaw\":90,\"foregrip\":[4,5,6]},"
                + "\"empiric:points\":{\"points\":[{\"id\":\"light\",\"x\":8,\"y\":4,\"z\":12},{\"id\":\"aimed\",\"x\":1,\"y\":1,\"z\":1,\"yaw\":90}]}}").getAsJsonObject();
        List<String> problems = new ArrayList<>();
        PartType type = PartType.builder(id("test_hold_data"), 16, 8, 12).types(JsonNodes.toNode(types), problems).build();
        helper.assertTrue(problems.isEmpty(), "the type modules should read without problems, got " + problems);
        HoldSpec hold = HoldSpec.of(type);
        helper.assertTrue(near(hold.grip(type), 1, 2, 3) && near(hold.foregrip(), 4, 5, 6) && hold.yaw == 90 && hold.pitch == 0 && hold.roll == 0, "the hold should read back, got " + hold.grip + " " + hold.yaw);
        helper.assertTrue(PartPoints.points(type).size() == 2 && PartPoints.point(type, "aimed") != null && PartPoints.point(type, "aimed").yaw == 90, "the points should read back");
        helper.assertTrue(PartPoints.point(type, "light").yaw == null, "a point with no yaw should keep none");
        helper.succeed();
    }

    private static void partPointsDirections(GameTestHelper helper) {
        PointSpec light = PointSpec.of("light", 8, 4, 12);
        PointSpec top = PointSpec.of("top", 8, 8, 6);
        PointSpec aimed = PointSpec.of("aimed", 2, 2, 2).aimed(90, 0, 0);
        PartType type = PartType.builder(id("test_points"), 16, 8, 12).with(PartModules.POINTS, Points.of(light, top, aimed)).build();
        helper.assertTrue(PartPoints.point(type, "top") == top && PartPoints.point(type, "none") == null, "points should be found by id");
        helper.assertTrue(near(PartPoints.direction(type, light), 0, 0, 1), "a point behind the front should point out from the middle, got " + PartPoints.direction(type, light));
        helper.assertTrue(near(PartPoints.direction(type, top), 0, 1, 0), "a point above the middle should point up, got " + PartPoints.direction(type, top));
        helper.assertTrue(near(PartPoints.direction(type, aimed), 1, 0, 0), "an explicit yaw of 90 should point +x, got " + PartPoints.direction(type, aimed));
        helper.assertTrue(near(PartPoints.frame(type, aimed).transformPosition(new Vector3f()), 2, 2, 2), "the frame should map its origin to the point");
        AABB plane = PartPoints.shape(PointSpec.of("panel", 8, 8, 0).shaped(PointKind.PLANE, 6, 4, 9));
        helper.assertTrue(plane.getXsize() == 6 && plane.getYsize() == 4 && plane.getZsize() == 0 && plane.minX == -3, "a plane should be centred, flat in z and ignore its depth, got " + plane);
        helper.assertTrue(PartPoints.shape(light).getSize() == 0, "a bare point should have no shape");
        helper.succeed();
    }

    private static void hitboxesRoundTrip(GameTestHelper helper) {
        Hitboxes made = Hitboxes.of(Hitbox.tilted(new AABB(0, -1, 0, 4, 0, 3), 2, 1, 20));
        Hitboxes read = PartModules.HITBOXES.get(TypeAttachment.read(JsonNodes.toNode(writeHitboxes(made)), new ArrayList<>()));
        helper.assertTrue(read != null && read.boxes().size() == 1, "the written hitboxes should read back");
        Matrix4fc before = made.boxes().getFirst().transform();
        Matrix4fc after = read.boxes().getFirst().transform();
        Vector3f a = before.transformPosition(1, 2, 3, new Vector3f());
        Vector3f b = after.transformPosition(1, 2, 3, new Vector3f());
        helper.assertTrue(a.distance(b) < 1.0E-3 && made.boxes().getFirst().box().equals(read.boxes().getFirst().box()), "the tilted box should survive a round trip, " + a + " against " + b);
        helper.succeed();
    }

    private static JsonObject writeHitboxes(Hitboxes hitboxes) {
        JsonObject types = new JsonObject();
        TreeDataBuffer buffer = TreeDataBuffer.writer();
        EmpiricCore.specs().objectSpec(Hitboxes.class).write(buffer, hitboxes, EmpiricCore.specs().context(Encoding.KEYED));
        types.add("empiric:hitboxes", JsonNodes.toJson(buffer.result()));
        return types;
    }

    private static void blockThingFromData(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceLocation id = id("test_data_thing_block");
        BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, BuiltInRegistries.BLOCK.get(id).defaultBlockState(), 3);
        Thing block = BlockThings.find(level, pos);
        helper.assertTrue(block != null && block.type() == PartTypes.get(id), "the data block should be a block thing, got " + block);
        helper.assertTrue(ThingSlots.get(block.type(), "seat") != null && block.type().width() == 16, "the block's type should have the seat slot");
        Thing card = new Thing(UUID.randomUUID(), CARD, CARD.newStack());
        helper.assertTrue(Things.insert(block, card, "seat", Pose.IDENTITY), "a card should go in the block's seat");
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        helper.succeed();
    }

    private static void bodyPointsFromPrototypes(GameTestHelper helper) {
        Map<String, DataNode> sources = new TreeMap<>(Prototypes.TYPE.sources());
        Map<String, DataNode> changed = new TreeMap<>(sources);
        changed.put("empiric:test_body_points", JsonNodes.toNode(JsonParser.parseString("""
                {"entities": ["minecraft:pig"], "modules": {"empiric:slots": {"slots": [{"id": "saddle", "anchor": "body", "x": 0, "y": 10, "z": 0}]}}}""")));
        DataNode entity = sources.get("empiric:test_data_entity").copy();
        DataNode entityModules = entity.get("modules") != null && entity.get("modules").isObject() ? entity.get("modules") : DataNode.object();
        entityModules.put("empiric:slots", JsonNodes.toNode(JsonParser.parseString("""
                {"slots": [{"id": "pouch", "kind": "socket", "y": 4}]}""")));
        entityModules.put("empiric:ports", JsonNodes.toNode(JsonParser.parseString("""
                {"ports": [{"id": "p"}]}""")));
        entity.put("modules", entityModules);
        changed.put("empiric:test_data_entity", entity);
        try {
            Prototypes.TYPE.load(changed);
            Pig pig = EntityType.PIG.create(helper.getLevel());
            Map<String, SlotSpec> points = BodyPoints.all(pig);
            helper.assertTrue(points.containsKey("saddle") && points.get("saddle").y == 10, "the pig should get the prototype's point, got " + points.keySet());
            Entity data = BuiltInRegistries.ENTITY_TYPE.get(id("test_data_entity")).create(helper.getLevel());
            Map<String, SlotSpec> own = BodyPoints.all(data);
            helper.assertTrue(own.containsKey("pouch") && BodyAnchors.BODY.equals(own.get("pouch").anchor) && own.get("pouch").y == 4, "the data entity should get its slots as points, got " + own.keySet());
        } finally {
            Prototypes.TYPE.load(sources);
        }
        helper.assertTrue(!BodyPoints.all(EntityType.PIG.create(helper.getLevel())).containsKey("saddle"), "the point should go with the prototype");
        helper.succeed();
    }

    private static boolean matrixNear(Matrix4f actual, Matrix4f expected) {
        float[] a = actual.get(new float[16]);
        float[] b = expected.get(new float[16]);
        for (int i = 0; i < 16; i++) {
            if (Math.abs(a[i] - b[i]) > 1.0E-4) {
                return false;
            }
        }
        return true;
    }

    private static void heldAttachmentMatchesHold(GameTestHelper helper) {
        Vector3f held = Frames.angles(Frames.rotate(new Matrix4f(), 40, 25, -15).invert());
        DataNode modules = JsonNodes.toNode(JsonParser.parseString("""
                {"empiric:attachments": {"attachments": [{"id": "%s", "x": 3, "y": 2, "z": 1, "yaw": %s, "pitch": %s, "roll": %s},
                {"id": "%s", "x": 4, "y": 5, "z": 6}]}}""".formatted(ThingAttachments.HELD, held.x, held.y, held.z, ThingAttachments.FOREGRIP)));
        List<String> problems = new ArrayList<>();
        PartType attached = PartType.builder(id("test_held_attached"), 16, 8, 12).types(modules, problems).build();
        helper.assertTrue(problems.isEmpty(), "the attachments should read, got " + problems);
        HoldSpec hold = new HoldSpec();
        hold.grip = new Vector3f(3, 2, 1);
        hold.yaw = 40;
        hold.pitch = 25;
        hold.roll = -15;
        Matrix4f hand = new Matrix4f().translate(1, 2, 3).rotateY(0.7f).rotateX(0.2f);
        helper.assertTrue(matrixNear(ThingAttachments.toHand(hand, attached), hold.frame(hand, holdType(hold), new Vector3f())), "the held attachment should place the part like the hold");
        helper.assertTrue(matrixNear(ThingAttachments.toHand(hand, holdType(hold)), hold.frame(hand, holdType(hold), new Vector3f())), "the hold type module should still place the part");
        PointSpec foregrip = ThingAttachments.get(attached, ThingAttachments.FOREGRIP);
        helper.assertTrue(foregrip != null && foregrip.x == 4 && foregrip.y == 5 && foregrip.z == 6, "the foregrip should read");
        Random random = new Random(7);
        for (int i = 0; i < 50; i++) {
            float yaw = random.nextFloat() * 340 - 170;
            float pitch = random.nextFloat() * 160 - 80;
            float roll = random.nextFloat() * 340 - 170;
            Matrix4f turn = Frames.rotate(new Matrix4f(), yaw, pitch, roll);
            Vector3f angles = Frames.angles(turn);
            helper.assertTrue(matrixNear(Frames.rotate(new Matrix4f(), angles.x, angles.y, angles.z), turn), "the angles " + yaw + " " + pitch + " " + roll + " should round trip, got " + angles);
        }
        helper.succeed();
    }

    private static void reachFindsForegrip(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.mock(helper);
        Thing held = detached(PLAIN, 0);
        helper.assertTrue(HeldThings.adopt(player, InteractionHand.MAIN_HAND, held), "the thing should go into the hand");
        Matrix4d target = ThingReach.target(player, ThingAttachments.FOREGRIP, 0);
        helper.assertTrue(target != null, "the foregrip should be found");
        BlockPos anchor = player.blockPosition();
        Matrix4f local = held.toRootPixels().mul(ThingAttachments.frame(ThingAttachments.get(PLAIN, ThingAttachments.FOREGRIP)));
        Matrix4d expected = new Matrix4d().translation(anchor.getX(), anchor.getY(), anchor.getZ()).scale(1 / 16.0).mul(new Matrix4d(local));
        Vector3d at = target.transformPosition(new Vector3d());
        helper.assertTrue(at.distance(expected.transformPosition(new Vector3d())) < 1.0E-4, "the foregrip should be where the attachment is, got " + at);
        helper.assertTrue(ThingReach.target(player, "no_such_attachment", 0) == null, "an unknown attachment should not be found");
        SlotSpec off = SlotSpec.socket("off", 0, 0, 0);
        helper.assertTrue(ThingReach.target(player, off, 0) == null, "a slot with no reach should not reach");
        off.reach = ThingAttachments.FOREGRIP;
        helper.assertTrue(ThingReach.target(player, off, 0) != null, "an empty slot should reach for the foregrip");
        helper.succeed();
    }
}
