package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block a crop, the way vanilla's wheat and carrots work. It adds the {@code age} state, grows it on
 * random ticks when it is bright enough (faster on moist farmland, slower beside other crops of its kind), and lets
 * bone meal grow it. It only survives on its soil and pops off when the soil goes. The block counts as a
 * {@link CropBlock}. Its drops come from its loot table. It is drawn with the model {@code <model>_stage<age>}.
 */
public class CropModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks, BonemealRule, CloneRule {

    @Override
    public String renderType(DataBlock block) {
        return "cutout";
    }

    /**
     * The highest age. It must be one of 1, 2, 3, 4, 5, 7, 15 or 25, which are the ages vanilla has properties for.
     */
    @Data(id = "max_age")
    public int maxAge = 7;
    /**
     * A block id, or a block tag id with a leading {@code #}, that the crop can grow on.
     */
    @Data
    public String soil = "minecraft:farmland";
    /**
     * The item a player gets when picking the crop.
     */
    @Data
    public String seed = "minecraft:wheat_seeds";
    /**
     * The block light the crop needs to grow. It survives with one less.
     */
    @Data(id = "min_light")
    public int minLight = 9;
    /**
     * The height in pixels of the crop at each age, from age 0 up. Without it the crop grows evenly from 2 to 16.
     */
    @Data(optional = true)
    public List<Double> heights;

    private VoxelShape[] shapes;
    private boolean reported;

    public IntegerProperty ageProperty() {
        return switch (maxAge) {
            case 1 -> BlockStateProperties.AGE_1;
            case 2 -> BlockStateProperties.AGE_2;
            case 3 -> BlockStateProperties.AGE_3;
            case 4 -> BlockStateProperties.AGE_4;
            case 5 -> BlockStateProperties.AGE_5;
            case 15 -> BlockStateProperties.AGE_15;
            case 25 -> BlockStateProperties.AGE_25;
            default -> BlockStateProperties.AGE_7;
        };
    }

    public int max() {
        return ageProperty().getPossibleValues().size() - 1;
    }

    public int age(BlockState state) {
        return state.getValue(ageProperty());
    }

    public boolean isMaxAge(BlockState state) {
        return age(state) >= max();
    }

    public BlockState stateForAge(BlockState state, int age) {
        return state.setValue(ageProperty(), Math.min(age, max()));
    }

    @Override
    public List<Property<?>> stateProperties() {
        if (!reported && maxAge != 7 && ageProperty().getPossibleValues().size() - 1 != maxAge) {
            reported = true;
            Empiric.LOGGER.error("The crop type module's max_age {} has no age property in vanilla, so it uses 7. Use one of 1, 2, 3, 4, 5, 7, 15 or 25.", maxAge);
        }
        return List.of(ageProperty());
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(CropBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noCollission().noOcclusion().instabreak().pushReaction(PushReaction.DESTROY);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(ageProperty(), 0);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getRawBrightness(pos, 0) >= minLight - 1 && Soil.matches(soil, level.getBlockState(pos.below()));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return Soil.breakWithoutSupport(state, level, pos);
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        if (shapes == null) {
            int count = max() + 1;
            VoxelShape[] built = new VoxelShape[count];
            for (int i = 0; i < count; i++) {
                double height = heights != null && i < heights.size() ? heights.get(i) : 2.0 + 14.0 * i / (count - 1);
                built[i] = Block.box(0.0, 0.0, 0.0, 16.0, height, 16.0);
            }
            shapes = built;
        }
        return shapes[Math.min(age(state), shapes.length - 1)];
    }

    @Override
    public boolean randomTicks(BlockState state, boolean ticks) {
        return !isMaxAge(state);
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getRawBrightness(pos, 0) < minLight) {
            return;
        }
        int age = age(state);
        if (age >= max()) {
            return;
        }
        float speed = growthSpeed(state.getBlock(), level, pos);
        if (random.nextInt((int) (25.0F / speed) + 1) == 0) {
            level.setBlock(pos, stateForAge(state, age + 1), 2);
        }
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (entity instanceof Ravager && level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            level.destroyBlock(pos, true, entity);
        }
    }

    @Override
    public boolean isBonemealTarget(BlockState state, LevelReader level, BlockPos pos) {
        return !isMaxAge(state);
    }

    @Override
    public void performBonemeal(BlockState state, ServerLevel level, RandomSource random, BlockPos pos) {
        level.setBlock(pos, stateForAge(state, age(state) + Mth.nextInt(level.random, 2, 5)), 2);
    }

    @Nullable
    @Override
    public ItemStack cloneItem(BlockState state, LevelReader level, BlockPos pos) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(seed)));
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        String property = ageProperty().getName();
        for (int i = 0; i <= max(); i++) {
            variants.add(property + "=" + i, BlockModelHooks.variant(model + "_stage" + i, 0, 0, false));
        }
        return BlockModelHooks.variants(variants);
    }

    @Nullable
    @Override
    public String itemModel(DataBlock block, String model) {
        return model + "_stage0";
    }

    private float growthSpeed(Block block, BlockGetter level, BlockPos pos) {
        float speed = 1.0F;
        BlockPos below = pos.below();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                float bonus = 0.0F;
                BlockState ground = level.getBlockState(below.offset(x, 0, z));
                if (Soil.matches(soil, ground)) {
                    bonus = 1.0F;
                    if (ground.hasProperty(FarmBlock.MOISTURE) && ground.getValue(FarmBlock.MOISTURE) > 0) {
                        bonus = 3.0F;
                    }
                }
                if (x != 0 || z != 0) {
                    bonus /= 4.0F;
                }
                speed += bonus;
            }
        }
        BlockPos north = pos.north();
        BlockPos south = pos.south();
        BlockPos west = pos.west();
        BlockPos east = pos.east();
        boolean horizontal = level.getBlockState(west).is(block) || level.getBlockState(east).is(block);
        boolean vertical = level.getBlockState(north).is(block) || level.getBlockState(south).is(block);
        if (horizontal && vertical) {
            return speed / 2.0F;
        }
        boolean diagonal = level.getBlockState(west.north()).is(block) || level.getBlockState(east.north()).is(block)
                || level.getBlockState(east.south()).is(block) || level.getBlockState(west.south()).is(block);
        return diagonal ? speed / 2.0F : speed;
    }
}
