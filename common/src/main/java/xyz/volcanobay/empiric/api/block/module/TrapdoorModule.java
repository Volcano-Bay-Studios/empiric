package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block a trapdoor, the way vanilla's trapdoor blocks work. It adds the {@code facing}, {@code open},
 * {@code half}, {@code powered} and {@code waterlogged} states, opens by hand and by redstone, and counts as a
 * {@link TrapDoorBlock}, so players climb ladders behind it and redstone wire runs up it. The model ids default to
 * {@code _bottom}, {@code _top} and {@code _open} after the block model, and the item uses the bottom model.
 */
public class TrapdoorModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    @Override
    public String renderType(DataBlock block) {
        return "cutout";
    }

    private static final VoxelShape[] OPEN = FacingFrames.horizontalBoxes(0.0, 0.0, 13.0, 16.0, 16.0, 16.0);
    private static final VoxelShape BOTTOM = Block.box(0.0, 0.0, 0.0, 16.0, 3.0, 16.0);
    private static final VoxelShape TOP = Block.box(0.0, 13.0, 0.0, 16.0, 16.0, 16.0);

    /**
     * Whether a player opens the trapdoor by using it.
     */
    @Data(id = "opens_by_hand")
    public boolean opensByHand = true;
    /**
     * The id of the sound played when the trapdoor opens.
     */
    @Data(id = "open_sound")
    public String openSound = "minecraft:block.wooden_trapdoor.open";
    /**
     * The id of the sound played when the trapdoor closes.
     */
    @Data(id = "close_sound")
    public String closeSound = "minecraft:block.wooden_trapdoor.close";
    /**
     * The model of the closed trapdoor on the bottom, or the block model with {@code _bottom} if not set.
     */
    @Data(optional = true)
    public String bottom;
    /**
     * The model of the closed trapdoor on the top, or the block model with {@code _top} if not set.
     */
    @Data(optional = true)
    public String top;
    /**
     * The model of the open trapdoor, or the block model with {@code _open} if not set.
     */
    @Data(optional = true)
    public String open;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.OPEN, BlockStateProperties.HALF, BlockStateProperties.POWERED,
                BlockStateProperties.WATERLOGGED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(TrapDoorBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noOcclusion().dynamicShape();
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.OPEN, false)
                .setValue(BlockStateProperties.HALF, Half.BOTTOM)
                .setValue(BlockStateProperties.POWERED, false)
                .setValue(BlockStateProperties.WATERLOGGED, false);
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        if (!state.getValue(BlockStateProperties.OPEN)) {
            return state.getValue(BlockStateProperties.HALF) == Half.TOP ? TOP : BOTTOM;
        }
        return OPEN[state.getValue(BlockStateProperties.HORIZONTAL_FACING).get2DDataValue()];
    }

    @Override
    public boolean isPathfindable(BlockState state, PathComputationType type, boolean pathfindable) {
        return switch (type) {
            case LAND, AIR -> state.getValue(BlockStateProperties.OPEN);
            case WATER -> state.getValue(BlockStateProperties.WATERLOGGED);
        };
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!opensByHand) {
            return InteractionResult.PASS;
        }
        BlockState toggled = state.cycle(BlockStateProperties.OPEN);
        level.setBlock(pos, toggled, 2);
        DataBlock.scheduleWater(toggled, level, pos);
        BlockSounds.open(player, level, pos, toggled.getValue(BlockStateProperties.OPEN), openSound, closeSound);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
        if (level.isClientSide) {
            return;
        }
        BlockSounds.power(state, level, pos, level.hasNeighborSignal(pos), openSound, closeSound);
        DataBlock.scheduleWater(state, level, pos);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        Direction direction = context.getClickedFace();
        BlockState placed = state;
        if (!context.replacingClickedOnBlock() && direction.getAxis().isHorizontal()) {
            Half half = context.getClickLocation().y - context.getClickedPos().getY() > 0.5 ? Half.TOP : Half.BOTTOM;
            placed = placed.setValue(BlockStateProperties.HORIZONTAL_FACING, direction).setValue(BlockStateProperties.HALF, half);
        } else {
            placed = placed.setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite())
                    .setValue(BlockStateProperties.HALF, direction == Direction.UP ? Half.BOTTOM : Half.TOP);
        }
        if (context.getLevel().hasNeighborSignal(context.getClickedPos())) {
            placed = placed.setValue(BlockStateProperties.OPEN, true).setValue(BlockStateProperties.POWERED, true);
        }
        return placed;
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        String bottomModel = BlockModelHooks.id(bottom, model, "_bottom");
        String topModel = BlockModelHooks.id(top, model, "_top");
        String openModel = BlockModelHooks.id(open, model, "_open");
        JsonObject variants = new JsonObject();
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            String name = facing.getSerializedName();
            variants.add("facing=" + name + ",half=bottom,open=false", BlockModelHooks.variant(bottomModel, 0, 0, false));
            variants.add("facing=" + name + ",half=top,open=false", BlockModelHooks.variant(topModel, 0, 0, false));
            int bottomY = switch (facing) {
                case SOUTH -> 180;
                case EAST -> 90;
                case WEST -> 270;
                default -> 0;
            };
            int topY = switch (facing) {
                case NORTH -> 180;
                case EAST -> 270;
                case WEST -> 90;
                default -> 0;
            };
            variants.add("facing=" + name + ",half=bottom,open=true", BlockModelHooks.variant(openModel, 0, bottomY, false));
            variants.add("facing=" + name + ",half=top,open=true", BlockModelHooks.variant(openModel, 180, topY, false));
        }
        return BlockModelHooks.variants(variants);
    }

    @Override
    public String itemModel(DataBlock block, String model) {
        return BlockModelHooks.id(bottom, model, "_bottom");
    }
}
