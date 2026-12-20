package xyz.volcanobay.empiric.api.block.module;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block a bed, the way vanilla's beds work. It adds the {@code part}, {@code occupied} and
 * {@code facing} states, places and breaks both halves together, lets players sleep and set their spawn, and explodes
 * where beds don't work, such as the nether. It counts as a {@link BedBlock} for the places in vanilla that check for
 * one. The facing is the way from the foot to the head. The models default to the block model with {@code _foot} or
 * {@code _head} after it, drawn with the head to the north.
 *
 * <p>Vanilla's bounce and halved fall damage on beds are not copied.
 */
public class BedModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    private static final VoxelShape BASE = Block.box(0.0, 3.0, 0.0, 16.0, 9.0, 16.0);
    private static final VoxelShape[] LEGS = FacingFrames.horizontalBoxes(0.0, 0.0, 0.0, 3.0, 3.0, 3.0);
    private static final VoxelShape[] SHAPES = new VoxelShape[4];

    static {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            SHAPES[direction.get2DDataValue()] = Shapes.or(BASE, LEGS[direction.get2DDataValue()], LEGS[direction.getClockWise().get2DDataValue()]);
        }
    }

    @Override
    public String renderType(DataBlock block) {
        return "cutout";
    }

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.BED_PART, BlockStateProperties.OCCUPIED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(BedBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noOcclusion().dynamicShape().pushReaction(PushReaction.DESTROY);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.BED_PART, BedPart.FOOT)
                .setValue(BlockStateProperties.OCCUPIED, false);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        Direction direction = context.getHorizontalDirection();
        BlockPos headPos = context.getClickedPos().relative(direction);
        Level level = context.getLevel();
        if (level.getBlockState(headPos).canBeReplaced(context) && level.getWorldBorder().isWithinBounds(headPos)) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
        }
        return null;
    }

    @Override
    public void placedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide()) {
            return;
        }
        BlockPos headPos = pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        level.setBlock(headPos, state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD), 3);
        level.blockUpdated(pos, Blocks.AIR);
        state.updateNeighbourShapes(level, pos, 3);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        BedPart part = state.getValue(BlockStateProperties.BED_PART);
        if (direction != otherHalf(part, state.getValue(BlockStateProperties.HORIZONTAL_FACING))) {
            return state;
        }
        if (neighbor.is(state.getBlock()) && neighbor.getValue(BlockStateProperties.BED_PART) != part) {
            return state.setValue(BlockStateProperties.OCCUPIED, neighbor.getValue(BlockStateProperties.OCCUPIED));
        }
        return Blocks.AIR.defaultBlockState();
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.isCreative() && state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT) {
            BlockPos headPos = pos.relative(otherHalf(BedPart.FOOT, state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
            BlockState head = level.getBlockState(headPos);
            if (head.is(state.getBlock()) && head.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
                level.setBlock(headPos, Blocks.AIR.defaultBlockState(), 35);
                level.levelEvent(player, 2001, headPos, Block.getId(head));
            }
        }
        return state;
    }

    @Override
    public List<ItemStack> drops(BlockState state, List<ItemStack> drops) {
        if (state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT) {
            return List.of();
        }
        return drops;
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return SHAPES[BedBlock.getConnectedDirection(state).getOpposite().get2DDataValue()];
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.CONSUME;
        }
        Block block = state.getBlock();
        BlockPos headPos = pos;
        BlockState head = state;
        if (state.getValue(BlockStateProperties.BED_PART) != BedPart.HEAD) {
            headPos = pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
            head = level.getBlockState(headPos);
            if (!head.is(block)) {
                return InteractionResult.CONSUME;
            }
        }
        if (!BedBlock.canSetSpawn(level)) {
            level.removeBlock(headPos, false);
            BlockPos footPos = headPos.relative(head.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
            if (level.getBlockState(footPos).is(block)) {
                level.removeBlock(footPos, false);
            }
            Vec3 center = headPos.getCenter();
            level.explode(null, level.damageSources().badRespawnPointExplosion(center), null, center, 5.0F, true, Level.ExplosionInteraction.BLOCK);
            return InteractionResult.SUCCESS;
        }
        if (head.getValue(BlockStateProperties.OCCUPIED)) {
            if (!kickVillagerOutOfBed(level, headPos)) {
                player.displayClientMessage(Component.translatable("block.minecraft.bed.occupied"), true);
            }
            return InteractionResult.SUCCESS;
        }
        player.startSleepInBed(headPos).ifLeft(problem -> {
            if (problem.getMessage() != null) {
                player.displayClientMessage(problem.getMessage(), true);
            }
        });
        return InteractionResult.SUCCESS;
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        for (BedPart part : BedPart.values()) {
            String id = model + (part == BedPart.HEAD ? "_head" : "_foot");
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                int y = switch (facing) {
                    case EAST -> 90;
                    case SOUTH -> 180;
                    case WEST -> 270;
                    default -> 0;
                };
                for (boolean occupied : new boolean[]{false, true}) {
                    String key = "facing=" + facing.getSerializedName() + ",occupied=" + occupied + ",part=" + part.getSerializedName();
                    variants.add(key, BlockModelHooks.variant(id, 0, y, false));
                }
            }
        }
        return BlockModelHooks.variants(variants);
    }

    private static Direction otherHalf(BedPart part, Direction facing) {
        return part == BedPart.FOOT ? facing : facing.getOpposite();
    }

    private static boolean kickVillagerOutOfBed(Level level, BlockPos pos) {
        List<Villager> sleepers = level.getEntitiesOfClass(Villager.class, new AABB(pos), LivingEntity::isSleeping);
        if (sleepers.isEmpty()) {
            return false;
        }
        sleepers.get(0).stopSleeping();
        return true;
    }
}
