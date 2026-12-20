package xyz.volcanobay.empiric.api.block.module;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.WeightedPressurePlateBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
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
 * Makes a data block a pressure plate, the way vanilla's pressure plates work. With {@code everything} or {@code mobs}
 * it adds the {@code powered} state and gives full power while something stands on it. With {@code weighted} it adds
 * the {@code power} state and gives more power the more entities stand on it. It powers its neighbours and the block
 * below it, and counts as a {@link PressurePlateBlock} or {@link WeightedPressurePlateBlock}. The model ids default to
 * the block model and {@code _down} after it.
 */
public class PressurePlateModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    private static final VoxelShape PRESSED = Block.box(1.0, 0.0, 1.0, 15.0, 0.5, 15.0);
    private static final VoxelShape UNPRESSED = Block.box(1.0, 0.0, 1.0, 15.0, 1.0, 15.0);
    private static final AABB TOUCH = new AABB(0.0625, 0.0, 0.0625, 0.9375, 0.25, 0.9375);

    /**
     * What presses the plate, one of {@code everything}, {@code mobs} or {@code weighted}.
     */
    @Data
    public String sensitivity = "everything";
    /**
     * For a weighted plate, how many entities give full power.
     */
    @Data(id = "max_weight")
    public int maxWeight = 15;
    /**
     * The id of the sound played when the plate is pressed.
     */
    @Data(id = "on_sound")
    public String onSound = "minecraft:block.stone_pressure_plate.click_on";
    /**
     * The id of the sound played when the plate is released.
     */
    @Data(id = "off_sound")
    public String offSound = "minecraft:block.stone_pressure_plate.click_off";
    @Data(id = "down_model", optional = true)
    public String downModel;

    /**
     * Whether the plate has a {@code power} state from 0 to 15 and not just {@code powered}.
     */
    public boolean weighted() {
        return "weighted".equalsIgnoreCase(sensitivity);
    }

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(weighted() ? BlockStateProperties.POWER : BlockStateProperties.POWERED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(weighted() ? WeightedPressurePlateBlock.class : PressurePlateBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noCollission().noOcclusion().dynamicShape().forceSolidOn().pushReaction(PushReaction.DESTROY);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return weighted() ? state.setValue(BlockStateProperties.POWER, 0) : state.setValue(BlockStateProperties.POWERED, false);
    }

    /**
     * The power the plate gives, from 0 to 15.
     */
    public int power(BlockState state) {
        if (weighted()) {
            return state.getValue(BlockStateProperties.POWER);
        }
        return state.getValue(BlockStateProperties.POWERED) ? 15 : 0;
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return power(state) > 0 ? PRESSED : UNPRESSED;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return Block.canSupportRigidBlock(level, below) || Block.canSupportCenter(level, below, Direction.UP);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int power = power(state);
        if (power > 0) {
            checkPressed(null, level, pos, state, power);
        }
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide()) {
            return;
        }
        int power = power(state);
        if (power == 0) {
            checkPressed(entity, level, pos, state, power);
        }
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!movedByPiston && !state.is(newState.getBlock()) && power(state) > 0) {
            updateNeighbours(level, pos, state);
        }
    }

    @Override
    public boolean isSignalSource(BlockState state, boolean source) {
        return true;
    }

    @Override
    public int signal(BlockState state, BlockGetter level, BlockPos pos, Direction direction, boolean direct, int power) {
        if (direct && direction != Direction.UP) {
            return power;
        }
        return Math.max(power, power(state));
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        String down = BlockModelHooks.id(downModel, model, "_down");
        JsonObject variants = new JsonObject();
        if (weighted()) {
            for (int power = 0; power <= 15; power++) {
                variants.add("power=" + power, BlockModelHooks.variant(power > 0 ? down : model, 0, 0, false));
            }
        } else {
            variants.add("powered=false", BlockModelHooks.variant(model, 0, 0, false));
            variants.add("powered=true", BlockModelHooks.variant(down, 0, 0, false));
        }
        return BlockModelHooks.variants(variants);
    }

    private int strength(Level level, BlockPos pos) {
        AABB box = TOUCH.move(pos);
        if (weighted()) {
            int max = Math.max(1, maxWeight);
            int count = Math.min(count(level, box, Entity.class), max);
            if (count <= 0) {
                return 0;
            }
            return Mth.ceil((float) count / (float) max * 15.0F);
        }
        Class<? extends Entity> type = "mobs".equalsIgnoreCase(sensitivity) ? LivingEntity.class : Entity.class;
        return count(level, box, type) > 0 ? 15 : 0;
    }

    private static int count(Level level, AABB box, Class<? extends Entity> type) {
        return level.getEntitiesOfClass(type, box, EntitySelector.NO_SPECTATORS.and(entity -> !entity.isIgnoringBlockTriggers())).size();
    }

    private BlockState withPower(BlockState state, int power) {
        return weighted() ? state.setValue(BlockStateProperties.POWER, power) : state.setValue(BlockStateProperties.POWERED, power > 0);
    }

    private void checkPressed(@Nullable Entity entity, Level level, BlockPos pos, BlockState state, int current) {
        int strength = strength(level, pos);
        boolean wasPressed = current > 0;
        boolean pressed = strength > 0;
        if (current != strength) {
            BlockState changed = withPower(state, strength);
            level.setBlock(pos, changed, 2);
            updateNeighbours(level, pos, state);
            level.setBlocksDirty(pos, state, changed);
        }
        if (!pressed && wasPressed) {
            BlockSounds.play(null, level, pos, offSound, 1.0F, 1.0F);
            level.gameEvent(entity, GameEvent.BLOCK_DEACTIVATE, pos);
        } else if (pressed && !wasPressed) {
            BlockSounds.play(null, level, pos, onSound, 1.0F, 1.0F);
            level.gameEvent(entity, GameEvent.BLOCK_ACTIVATE, pos);
        }
        if (pressed) {
            level.scheduleTick(pos, state.getBlock(), weighted() ? 10 : 20);
        }
    }

    private static void updateNeighbours(Level level, BlockPos pos, BlockState state) {
        level.updateNeighborsAt(pos, state.getBlock());
        level.updateNeighborsAt(pos.below(), state.getBlock());
    }
}
