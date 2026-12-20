package xyz.volcanobay.empiric.api.block.module;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block a slab, the way vanilla's slab blocks work. It adds the {@code type} and {@code waterlogged}
 * states, joins into a double slab when another is placed on it, and counts as a {@link SlabBlock}. The model ids
 * default to the prototype's block model for the bottom slab and that model with {@code _top} and {@code _double}.
 */
public class SlabModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks, LiquidRule {

    private static final VoxelShape BOTTOM = Block.box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
    private static final VoxelShape TOP = Block.box(0.0, 8.0, 0.0, 16.0, 16.0, 16.0);

    /**
     * The model of the bottom slab, or the block model if not set.
     */
    @Data(optional = true)
    public String bottom;
    /**
     * The model of the top slab, or the block model with {@code _top} if not set.
     */
    @Data(optional = true)
    public String top;
    /**
     * The model of a double slab, or the block model with {@code _double} if not set.
     */
    @Data(id = "double", optional = true)
    public String doubled;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.SLAB_TYPE, BlockStateProperties.WATERLOGGED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(SlabBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.dynamicShape();
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM).setValue(BlockStateProperties.WATERLOGGED, false);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        BlockState existing = context.getLevel().getBlockState(pos);
        if (existing.is(state.getBlock())) {
            return existing.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE).setValue(BlockStateProperties.WATERLOGGED, false);
        }
        BlockState placed = state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
        Direction direction = context.getClickedFace();
        if (direction != Direction.DOWN && (direction == Direction.UP || !(context.getClickLocation().y - pos.getY() > 0.5))) {
            return placed;
        }
        return placed.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext context, boolean replaceable) {
        ItemStack stack = context.getItemInHand();
        SlabType type = state.getValue(BlockStateProperties.SLAB_TYPE);
        if (type == SlabType.DOUBLE || !stack.is(state.getBlock().asItem())) {
            return false;
        }
        if (!context.replacingClickedOnBlock()) {
            return true;
        }
        boolean upper = context.getClickLocation().y - context.getClickedPos().getY() > 0.5;
        Direction direction = context.getClickedFace();
        if (type == SlabType.BOTTOM) {
            return direction == Direction.UP || upper && direction.getAxis().isHorizontal();
        }
        return direction == Direction.DOWN || !upper && direction.getAxis().isHorizontal();
    }

    @Override
    public boolean allowsLiquid(BlockState state) {
        return state.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE;
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state, boolean use) {
        return state.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE;
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return switch (state.getValue(BlockStateProperties.SLAB_TYPE)) {
            case DOUBLE -> Shapes.block();
            case TOP -> TOP;
            default -> BOTTOM;
        };
    }

    @Override
    public boolean isPathfindable(BlockState state, PathComputationType type, boolean pathfindable) {
        return type == PathComputationType.WATER && state.getFluidState().is(FluidTags.WATER);
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        variants.add("type=bottom", BlockModelHooks.variant(bottom == null ? model : bottom, 0, 0, false));
        variants.add("type=top", BlockModelHooks.variant(BlockModelHooks.id(top, model, "_top"), 0, 0, false));
        variants.add("type=double", BlockModelHooks.variant(BlockModelHooks.id(doubled, model, "_double"), 0, 0, false));
        return BlockModelHooks.variants(variants);
    }
}
