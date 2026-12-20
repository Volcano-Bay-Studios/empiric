package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.thing.HandRoot;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps a live thing for the part stack in each player's hands. The stack is the saved copy and the live thing is the
 * real one while it is held. The thing's state is written back into the stack just before the stack is copied, when
 * it leaves the hand and when the player is saved, so no copy of the stack can carry stale state out.
 */
public final class HeldThings {

    private static final class Held {
        final ItemStack owner;
        final Thing thing;
        final HandRoot root;

        Held(ItemStack owner, Thing thing, HandRoot root) {
            this.owner = owner;
            this.thing = thing;
            this.root = root;
        }
    }

    private static final List<Map<Player, Held[]>> HELD = List.of(new IdentityHashMap<>(), new IdentityHashMap<>());
    private static final Map<ItemStack, Held> OWNERS = new IdentityHashMap<>();
    private static volatile @Nullable Thread serverThread;
    private static boolean writing;

    private HeldThings() {
    }

    /**
     * @return The live thing held in the hand, or null
     */
    public static @Nullable Thing get(Player player, InteractionHand hand) {
        Held[] slots = HELD.get(side(player).ordinal()).get(player);
        Held held = slots == null ? null : slots[hand.ordinal()];
        return held == null ? null : held.thing;
    }

    /**
     * Brings one player's held things in line with their hands now, without ticking them, as after code changed what
     * the player holds. Other players' held things are left alone.
     */
    public static void refresh(Player player) {
        Side side = side(player);
        update(player, InteractionHand.MAIN_HAND, side, false);
        update(player, InteractionHand.OFF_HAND, side, false);
    }

    /**
     * Brings every player's held things in line with their hands, and ticks them on the server. {@code players} has to
     * be all the side's players, because the held things of any player missing from it end. Use {@link #refresh} for
     * one player.
     */
    public static void tick(Side side, Iterable<? extends Player> players) {
        if (side == Side.SERVER) {
            serverThread = Thread.currentThread();
        }
        Map<Player, Held[]> map = HELD.get(side.ordinal());
        Set<Player> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Player player : players) {
            seen.add(player);
            update(player, InteractionHand.MAIN_HAND, side, true);
            update(player, InteractionHand.OFF_HAND, side, true);
        }
        Iterator<Map.Entry<Player, Held[]>> entries = map.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<Player, Held[]> entry = entries.next();
            if (seen.contains(entry.getKey()) && !entry.getKey().isRemoved()) {
                continue;
            }
            Held[] slots = entry.getValue();
            entries.remove();
            for (Held held : slots) {
                if (held != null) {
                    end(held, side);
                }
            }
        }
    }

    private static void update(Player player, InteractionHand hand, Side side, boolean tick) {
        Held[] slots = HELD.get(side.ordinal()).computeIfAbsent(player, key -> new Held[2]);
        int index = hand.ordinal();
        ItemStack stack = player.getItemInHand(hand);
        crossOver(player, slots, side);
        Held held = slots[index];
        if (held != null && held.owner == stack && !stack.isEmpty() && sameId(held, stack)) {
            if (side == Side.SERVER && tick) {
                ThingSystem.tick(held.thing);
            }
            return;
        }
        if (held != null && takesOver(player, held, stack, side)) {
            Held moved = new Held(stack, held.thing, held.root);
            slots[index] = moved;
            retarget(held, moved, side);
            if (side == Side.SERVER && tick) {
                ThingSystem.tick(held.thing);
            }
            return;
        }
        if (held != null) {
            slots[index] = null;
            end(held, side);
        }
        if (stack.isEmpty() || !(stack.getItem() instanceof PartItem)) {
            return;
        }
        if (side == Side.CLIENT && carriedId(stack) != null && ThingSystem.find(side, carriedId(stack)) != null) {
            return;
        }
        slots[index] = start(player, hand, stack, side);
    }

    /**
     * Moves held things that changed hands, as when the hands swap stacks, to their new hand with the same thing and
     * modules, instead of ending one and unpacking another from the stack.
     */
    private static void crossOver(Player player, Held[] slots, Side side) {
        Held main = slots[0];
        Held off = slots[1];
        if (main == null && off == null) {
            return;
        }
        ItemStack mainStack = player.getItemInHand(InteractionHand.MAIN_HAND);
        ItemStack offStack = player.getItemInHand(InteractionHand.OFF_HAND);
        boolean toOff = main != null && moved(main, offStack, mainStack, side);
        boolean toMain = off != null && moved(off, mainStack, offStack, side);
        if (!toOff && !toMain) {
            return;
        }
        slots[0] = toMain ? rehand(player, off, InteractionHand.MAIN_HAND, mainStack, side) : toOff ? null : main;
        slots[1] = toOff ? rehand(player, main, InteractionHand.OFF_HAND, offStack, side) : toMain ? null : off;
        if (toOff && !toMain && off != null) {
            end(off, side);
        }
        if (toMain && !toOff && main != null) {
            end(main, side);
        }
    }

    // On the server the same stack object moves between the hands. A client gets new stacks from slot updates, so the
    // carried id is all it can go by
    private static boolean moved(Held held, ItemStack target, ItemStack source, Side side) {
        if (target.isEmpty()) {
            return false;
        }
        if (side == Side.SERVER) {
            return target == held.owner;
        }
        return carries(held, target) && !carries(held, source);
    }

    private static Held rehand(Player player, Held held, InteractionHand hand, ItemStack stack, Side side) {
        HandRoot root = new HandRoot(player, hand);
        Held moved = new Held(stack, held.thing, root);
        held.thing.setRoot(root);
        retarget(held, moved, side);
        if (side == Side.SERVER && held.thing.hasModules()) {
            EmpiricEvents.raise(held.thing, new ThingEvents.LeftRoot(held.thing, held.root, held.root.slot()));
            EmpiricEvents.raise(held.thing, new ThingEvents.EnteredRoot(held.thing, root, root.slot()));
        }
        return moved;
    }

    private static void retarget(Held from, Held to, Side side) {
        if (side == Side.SERVER) {
            OWNERS.remove(from.owner);
            OWNERS.put(to.owner, to);
        }
    }

    private static boolean carries(Held held, ItemStack stack) {
        UUID carried = carriedId(stack);
        return !stack.isEmpty() && stack.getItem() == held.owner.getItem() && carried != null && carried.equals(held.thing.id());
    }

    /**
     * Whether a new stack in the hand is the same thing as the held one, as when a slot update replaces the stack with
     * an equal one. On the server the old stack must have left the inventory, or the new one is a copy.
     */
    private static boolean takesOver(Player player, Held held, ItemStack stack, Side side) {
        if (!carries(held, stack)) {
            return false;
        }
        return side == Side.CLIENT || held.owner.isEmpty() || !holds(player, held.owner);
    }

    private static boolean holds(Player player, ItemStack stack) {
        Inventory inventory = player.getInventory();
        for (List<ItemStack> list : List.of(inventory.items, inventory.armor, inventory.offhand)) {
            for (ItemStack other : list) {
                if (other == stack) {
                    return true;
                }
            }
        }
        return player.containerMenu.getCarried() == stack;
    }

    private static boolean sameId(Held held, ItemStack stack) {
        UUID carried = carriedId(stack);
        return carried == null || carried.equals(held.thing.id());
    }

    private static @Nullable UUID carriedId(ItemStack stack) {
        CompoundTag tag = stack.get(EmpiricDataComponents.THING.get());
        return tag != null && tag.hasUUID("id") ? tag.getUUID("id") : null;
    }

    private static Held start(Player player, InteractionHand hand, ItemStack stack, Side side) {
        UUID carried = carriedId(stack);
        Thing thing = Things.unpack(stack, side);
        HandRoot root = new HandRoot(player, hand);
        ThingSystem.goLive(thing, root);
        Held held = new Held(stack, thing, root);
        if (side == Side.SERVER) {
            OWNERS.put(stack, held);
            if (thing.hasModules()) {
                EmpiricEvents.raise(thing, new ThingEvents.EnteredRoot(thing, root, root.slot()));
            }
            if (carried != null && !carried.equals(thing.id()) || thing.hasModules() || !thing.children().isEmpty()) {
                write(held);
            }
        }
        return held;
    }

    private static void end(Held held, Side side) {
        if (side == Side.SERVER) {
            write(held);
            OWNERS.remove(held.owner);
            if (held.thing.hasModules()) {
                EmpiricEvents.raise(held.thing, new ThingEvents.LeftRoot(held.thing, held.root, held.root.slot()));
            }
        }
        ThingSystem.goDormant(held.thing);
    }

    private static void write(Held held) {
        if (writing || held.owner.isEmpty()) {
            return;
        }
        writing = true;
        try {
            Things.snapshot(held.thing, held.owner);
        } finally {
            writing = false;
        }
    }

    /**
     * Takes the live thing out of the hand, emptying the hand, for a move. Its modules stay and nothing is written into
     * the stack, which is gone. Only a stack of one can be taken.
     *
     * @return The thing, or null if the hand holds no part stack of one
     */
    public static @Nullable Thing release(Player player, InteractionHand hand) {
        Side side = side(player);
        update(player, hand, side, false);
        Held[] slots = HELD.get(side.ordinal()).get(player);
        Held held = slots == null ? null : slots[hand.ordinal()];
        if (held == null || held.owner != player.getItemInHand(hand) || held.owner.getCount() != 1) {
            return null;
        }
        slots[hand.ordinal()] = null;
        if (side == Side.SERVER) {
            OWNERS.remove(held.owner);
            if (held.thing.hasModules()) {
                EmpiricEvents.raise(held.thing, new ThingEvents.LeftRoot(held.thing, held.root, held.root.slot()));
            }
        }
        ThingSystem.release(held.thing);
        held.thing.setRoot(null);
        player.setItemInHand(hand, ItemStack.EMPTY);
        return held.thing;
    }

    /**
     * Puts a thing that is not in the world into an empty hand as its live held thing, with a stack of its item made
     * for it. It keeps its id and modules.
     *
     * @return Whether it was put in, which it isn't if the hand is full, the thing is in the world or has no item
     */
    public static boolean adopt(Player player, InteractionHand hand, Thing thing) {
        if (!player.getItemInHand(hand).isEmpty() || thing.stack().isEmpty() || thing.parent() != null || thing.root() != null || thing.isLive()) {
            return false;
        }
        Side side = side(player);
        update(player, hand, side, false);
        ItemStack stack = thing.stack().copyWithCount(Math.max(1, thing.count()));
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", thing.id());
        stack.set(EmpiricDataComponents.THING.get(), tag);
        player.setItemInHand(hand, stack);
        HandRoot root = new HandRoot(player, hand);
        ThingSystem.goLive(thing, root);
        Held held = new Held(stack, thing, root);
        HELD.get(side.ordinal()).computeIfAbsent(player, key -> new Held[2])[hand.ordinal()] = held;
        if (side == Side.SERVER) {
            OWNERS.put(stack, held);
            if (thing.hasModules()) {
                EmpiricEvents.raise(thing, new ThingEvents.EnteredRoot(thing, root, root.slot()));
            }
            write(held);
        }
        return true;
    }

    /**
     * Writes the state of the thing held in the hand into its stack now.
     */
    public static void checkpoint(Player player, InteractionHand hand) {
        Held[] slots = HELD.get(Side.SERVER.ordinal()).get(player);
        Held held = slots == null ? null : slots[hand.ordinal()];
        if (held != null) {
            write(held);
        }
    }

    /**
     * Writes the state of both of the player's held things into their stacks, before the player is saved.
     */
    public static void checkpoint(Player player) {
        if (player.level().isClientSide) {
            return;
        }
        checkpoint(player, InteractionHand.MAIN_HAND);
        checkpoint(player, InteractionHand.OFF_HAND);
    }

    // A vanilla place of a held block thing's item places that thing, so it keeps its modules and children. The server
    // places it and the client only reports the use. Null means the hand holds no thing of this block.
    public static @Nullable InteractionResult placeAsBlock(BlockPlaceContext context, Block block) {
        Player player = context.getPlayer();
        if (player == null) {
            return null;
        }
        Thing thing = get(player, context.getHand());
        if (thing == null || BlockThings.blockOf(thing.type()) != block) {
            return null;
        }
        Level level = context.getLevel();
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockPos pos = context.getClickedPos();
        if (!context.canPlace() || !BlockThings.placeFrom(player, context.getHand(), pos)) {
            return InteractionResult.FAIL;
        }
        BlockState state = level.getBlockState(pos);
        SoundType sound = state.getSoundType();
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0f) / 2.0f, sound.getPitch() * 0.8f);
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(player, state));
        return InteractionResult.CONSUME;
    }

    /**
     * Called before a stack is copied. If it is the stack of a held thing, it gets the thing's state first, so the copy
     * carries it.
     */
    public static void beforeCopy(ItemStack stack) {
        if (OWNERS.isEmpty() || Thread.currentThread() != serverThread) {
            return;
        }
        Held held = OWNERS.get(stack);
        if (held != null) {
            write(held);
        }
    }

    /**
     * Lets go of the held thing whose stack this is, with its state written into the stack, so the thing can be
     * unpacked from it somewhere else with the same id. The part left in the hand, if any, gets a new thing next tick.
     */
    public static void handOver(ItemStack stack) {
        if (Thread.currentThread() != serverThread) {
            return;
        }
        Held held = OWNERS.get(stack);
        if (held == null) {
            return;
        }
        Held[] slots = HELD.get(Side.SERVER.ordinal()).get(held.root.player());
        if (slots != null && slots[held.root.hand().ordinal()] == held) {
            slots[held.root.hand().ordinal()] = null;
        }
        end(held, Side.SERVER);
    }

    public static void clear(Side side) {
        HELD.get(side.ordinal()).clear();
        if (side == Side.SERVER) {
            OWNERS.clear();
            serverThread = null;
        }
    }

    /**
     * @return The things held by every player on the side
     */
    public static List<Thing> all(Side side) {
        List<Thing> things = new ArrayList<>();
        for (Held[] slots : HELD.get(side.ordinal()).values()) {
            for (Held held : slots) {
                if (held != null) {
                    things.add(held.thing);
                }
            }
        }
        return things;
    }

    private static Side side(Player player) {
        return player.level().isClientSide ? Side.CLIENT : Side.SERVER;
    }
}
