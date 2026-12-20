package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Where Empiric puts a thing it drops into the world, such as a part broken out of the grid, the things of an entity
 * that died, or a thing that couldn't go back after a failed move. By default it is packed into an item entity. A mod
 * can register a dropper to put chosen things into the world loose instead, keeping the same object. Vanilla drops of
 * part items are left alone.
 */
public final class ThingDrops {

    /**
     * Puts a dropped thing into the world its own way.
     */
    @FunctionalInterface
    public interface Dropper {
        /**
         * @param thing Not in the world or another thing, with its modules and children
         * @return Whether it took the thing. If not, the next dropper or the item entity gets it
         */
        boolean drop(Level level, Vec3 at, Thing thing);
    }

    private static final List<Dropper> DROPPERS = new CopyOnWriteArrayList<>();

    private ThingDrops() {
    }

    /**
     * Adds a dropper, asked after the ones added before it.
     */
    public static void register(Dropper dropper) {
        DROPPERS.add(dropper);
    }

    /**
     * Drops a thing that is not in the world. A dropper may take it, or it is packed into an item entity at the point.
     */
    public static void drop(Level level, Vec3 at, Thing thing) {
        if (level.isClientSide) {
            return;
        }
        for (Dropper dropper : DROPPERS) {
            if (dropper.drop(level, at, thing)) {
                return;
            }
        }
        ItemStack stack = Things.pack(thing);
        if (!stack.isEmpty()) {
            Block.popResource(level, BlockPos.containing(at), stack);
        }
    }

    /**
     * Drops a thing that is not in the world as {@link #drop} does, but puts its item entity exactly at the point and
     * moving at the velocity, such as a spent casing thrown out of a gun.
     *
     * @return The item entity it was packed into, or null if a dropper took it, it has no item or this is a client
     */
    public static @Nullable ItemEntity drop(Level level, Vec3 at, Thing thing, Vec3 velocity) {
        if (level.isClientSide) {
            return null;
        }
        for (Dropper dropper : DROPPERS) {
            if (dropper.drop(level, at, thing)) {
                return null;
            }
        }
        ItemStack stack = Things.pack(thing);
        if (stack.isEmpty()) {
            return null;
        }
        ItemEntity entity = new ItemEntity(level, at.x, at.y, at.z, stack, velocity.x, velocity.y, velocity.z);
        entity.setDefaultPickUpDelay();
        level.addFreshEntity(entity);
        return entity;
    }
}
