package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A fixture mounted flat on any face, along an edge of the face or across its middle, running either way across the face. The
 * block model is the fixture on a floor along its left edge, from x 0 to {@code width}, with its length along z. The other
 * five layouts use models named after it with {@code _center}, {@code _right}, {@code _left_turned}, {@code _center_turned}
 * and {@code _right_turned}, each a parent of the block model with the root transform {@link #local} gives.
 */
public class EdgeMountModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final EnumProperty<EdgeAlign> ALIGN = EnumProperty.create("align", EdgeAlign.class);
    public static final BooleanProperty TURNED = BooleanProperty.create("turned");

    /**
     * How wide the fixture is in pixels, across the face.
     */
    @Data
    public float width = 6;
    /**
     * How far the fixture stands out from the face in pixels.
     */
    @Data
    public float height = 2;

    private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(FACING, ALIGN, TURNED);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(FACING, Direction.UP).setValue(ALIGN, EdgeAlign.CENTER).setValue(TURNED, false);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        Direction facing = context.getClickedFace();
        BlockPos pos = context.getClickedPos();
        Vec3 click = context.getClickLocation();
        Vector3f local = FacingFrames.frame(facing).invert().transformPosition((float) (click.x - pos.getX()) * 16, (float) (click.y - pos.getY()) * 16, (float) (click.z - pos.getZ()) * 16, new Vector3f());
        boolean turned = Math.abs(local.z - 8) > Math.abs(local.x - 8);
        BlockState placed = state.setValue(FACING, facing).setValue(TURNED, turned);
        EdgeAlign nearest = EdgeAlign.CENTER;
        float best = Float.MAX_VALUE;
        for (EdgeAlign align : EdgeAlign.values()) {
            Vector3f middle = local(align, turned).transformPosition(width / 2, 0, 8, new Vector3f());
            float distance = middle.distanceSquared(local.x, 0, local.z);
            if (distance < best) {
                best = distance;
                nearest = align;
            }
        }
        return placed.setValue(ALIGN, nearest);
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return shapes.computeIfAbsent(state, this::box);
    }

    @Override
    public Matrix4f thingFrame(BlockState state, Matrix4f frame) {
        return frame(state);
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        for (Direction facing : Direction.values()) {
            for (EdgeAlign align : EdgeAlign.values()) {
                for (boolean turned : new boolean[]{false, true}) {
                    String key = "align=" + align.getSerializedName() + ",facing=" + facing.getSerializedName() + ",turned=" + turned;
                    variants.add(key, BlockModelHooks.variant(model + suffix(align, turned), FacingFrames.xDegrees(facing), FacingFrames.yDegrees(facing), false));
                }
            }
        }
        JsonObject blockstate = new JsonObject();
        blockstate.add("variants", variants);
        return blockstate;
    }

    public Matrix4f frame(BlockState state) {
        return FacingFrames.frame(state.getValue(FACING)).mul(local(state.getValue(ALIGN), state.getValue(TURNED)));
    }

    /**
     * The model of a layout, after the block model's id. The left edge, not turned, is the block model itself.
     */
    public static String suffix(EdgeAlign align, boolean turned) {
        if (align == EdgeAlign.LEFT && !turned) {
            return "";
        }
        return "_" + align.getSerializedName() + (turned ? "_turned" : "");
    }

    /**
     * Where a layout puts the floor fixture of the block model, in pixels, before the facing turns it onto its face.
     */
    public Matrix4f local(EdgeAlign align, boolean turned) {
        Matrix4f local = new Matrix4f();
        if (turned) {
            local.translate(8, 0, 8).rotateY((float) Math.toRadians(90)).translate(-8, 0, -8);
        }
        float shift = switch (align) {
            case LEFT -> 0;
            case CENTER -> (16 - width) / 2;
            case RIGHT -> 16 - width;
        };
        return local.translate(shift, 0, 0);
    }

    private VoxelShape box(BlockState state) {
        return FacingFrames.turnedBox(frame(state), 0, 0, 0, width, height, 16);
    }
}
