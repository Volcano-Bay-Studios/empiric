package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gives a data block an outline and a collision shape for each of its states, such as an open and a closed lid, or
 * each cell of a multiblock. The first entry of {@code states} whose {@code when} matches the state decides. Boxes are
 * written for the unturned block, in pixels, and turn with the block's facing. A state that no entry matches keeps the
 * shape it had.
 */
public class ShapesModule extends Module<TypeAttachment> implements BlockHooks {

    /**
     * The entries in order. The first one that matches the state is used.
     */
    @Data
    public List<ShapeEntry> states = new ArrayList<>();

    private final Map<BlockState, VoxelShape> outlines = new ConcurrentHashMap<>();
    private final Map<BlockState, VoxelShape> collisions = new ConcurrentHashMap<>();

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        ShapeEntry entry = match(state);
        if (entry == null) {
            return shape;
        }
        return outlines.computeIfAbsent(state, key -> turn(key, entry.shape));
    }

    @Override
    public VoxelShape collisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        ShapeEntry entry = match(state);
        if (entry == null || entry.collision == null) {
            return shape;
        }
        return collisions.computeIfAbsent(state, key -> turn(key, entry.collision));
    }

    private ShapeEntry match(BlockState state) {
        for (ShapeEntry entry : states) {
            if (matches(state, entry.when)) {
                return entry;
            }
        }
        return null;
    }

    private static boolean matches(BlockState state, Map<String, String> when) {
        for (Map.Entry<String, String> condition : when.entrySet()) {
            boolean found = false;
            for (Property<?> property : state.getProperties()) {
                if (property.getName().equals(condition.getKey())) {
                    found = valueName(state, property).equals(condition.getValue());
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static VoxelShape turn(BlockState state, List<Box> boxes) {
        Matrix4f frame = state.getBlock() instanceof DataBlock block ? block.thingFrame(state) : new Matrix4f();
        VoxelShape shape = Shapes.empty();
        for (Box box : boxes) {
            shape = Shapes.or(shape, FacingFrames.turnedBox(frame, box.x1(), box.y1(), box.z1(), box.x2(), box.y2(), box.z2()));
        }
        return shape;
    }

    /**
     * A box in pixels, written as {@code [x1, y1, z1, x2, y2, z2]}, from the corner x1 y1 z1 to the corner x2 y2 z2.
     */
    public record Box(double x1, double y1, double z1, double x2, double y2, double z2) {
    }

    /**
     * The shapes of the states that match.
     */
    @SelfSpec
    public static class ShapeEntry {

        /**
         * Property values the state must have, such as {@code {"open": "true"}}, written as they are in the block
         * state. An empty one matches every state.
         */
        @Data
        public Map<String, String> when = new LinkedHashMap<>();
        /**
         * The outline as a list of boxes in pixels, even for one box.
         */
        @Data
        public List<Box> shape = new ArrayList<>();
        /**
         * The collision shape as a list of boxes. Leave it out to collide with the outline, or give an empty list for
         * no collision.
         */
        @Data(optional = true)
        public List<Box> collision;
    }
}
