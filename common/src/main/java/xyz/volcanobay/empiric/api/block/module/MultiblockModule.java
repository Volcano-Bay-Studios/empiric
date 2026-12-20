package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3i;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Makes a data block take up several block positions, such as a bed or a wardrobe. The block at the origin is the core.
 * The other positions hold the same block with its {@code cell} state set to 1 and up, one for each entry of {@code
 * cells}, and draw nothing of their own. The cells are placed and broken together and only the core drops the item.
 * Things, uses and graphs on the core work from any cell, and the {@code state_shapes} type module can give each cell
 * its own outline with {@code "when": {"cell": "1"}}.
 */
public class MultiblockModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    private static final String CELL = "cell";

    /**
     * The offsets in blocks from the core of each other position, as {@code [x, y, z]}, for the block facing up. They
     * turn with the block's facing. The core itself is at {@code [0, 0, 0]} and is not listed. There must be at
     * least one.
     */
    @Data
    public List<Vector3i> cells = new ArrayList<>();

    /**
     * The position of a cell of the multiblock whose core is at {@code core}.
     *
     * @param coreState the state of the core, which gives the facing
     * @param cell 0 for the core itself, or 1 and up for the entries of {@code cells} in order
     * @return {@code core} when the block has no multiblock type module
     */
    public static BlockPos cellPos(BlockState coreState, BlockPos core, int cell) {
        MultiblockModule multiblock = BuildingModules.MULTIBLOCK.get(coreState);
        if (cell == 0 || multiblock == null) {
            return core;
        }
        return core.offset(multiblock.offset(coreState, cell));
    }

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(IntegerProperty.create(CELL, 0, Math.max(cells.size(), 1)));
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(property(state), 0);
    }

    @Override
    public BlockPos corePos(BlockState state, BlockPos pos) {
        int cell = state.getValue(property(state));
        if (cell == 0) {
            return pos;
        }
        return pos.subtract(offset(state, cell));
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockState core = state.setValue(property(state), 0);
        for (int i = 1; i <= cells.size(); i++) {
            BlockPos pos = context.getClickedPos().offset(offset(core, i));
            if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight() || !level.getBlockState(pos).canBeReplaced(context)) {
                return null;
            }
        }
        return core;
    }

    @Override
    public void placedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (state.getValue(property(state)) != 0) {
            return;
        }
        for (int i = 1; i <= cells.size(); i++) {
            level.setBlock(pos.offset(offset(state, i)), state.setValue(property(state), i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        for (int i = 1; i <= cells.size(); i++) {
            level.blockUpdated(pos.offset(offset(state, i)), state.getBlock());
        }
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (intact(state, level, pos)) {
            return state;
        }
        return Blocks.AIR.defaultBlockState();
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
        if (!level.isClientSide && !intact(state, level, pos)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level.isClientSide || state.getValue(property(state)) == 0) {
            return state;
        }
        BlockPos core = corePos(state, pos);
        BlockState coreState = level.getBlockState(core);
        if (!coreState.is(state.getBlock()) || coreState.getValue(property(coreState)) != 0) {
            return state;
        }
        if (!player.isCreative()) {
            Block.dropResources(coreState, level, core, level.getBlockEntity(core), player, player.getMainHandItem());
        }
        level.setBlock(core, coreState.getFluidState().createLegacyBlock(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        level.levelEvent(player, 2001, core, Block.getId(coreState));
        return state;
    }

    @Override
    public List<ItemStack> drops(BlockState state, List<ItemStack> drops) {
        if (state.getValue(property(state)) != 0) {
            return List.of();
        }
        return drops;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (level.isClientSide || newState.is(state.getBlock()) || state.getValue(property(state)) != 0) {
            return;
        }
        for (int i = 1; i <= cells.size(); i++) {
            BlockPos cellPos = pos.offset(offset(state, i));
            BlockState cellState = level.getBlockState(cellPos);
            if (cellState.is(state.getBlock()) && cellState.getValue(property(cellState)) == i) {
                level.setBlock(cellPos, cellState.getFluidState().createLegacyBlock(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    @Nullable
    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject drawn = null;
        for (BlockHooks hook : BlockTypes.hooks(block)) {
            if (hook != this && hook instanceof BlockModelHooks modelHooks) {
                drawn = modelHooks.blockstate(block, model, modelOff);
                if (drawn != null) {
                    break;
                }
            }
        }
        JsonArray parts = new JsonArray();
        if (drawn == null) {
            addPlain(block, model, modelOff, parts);
        } else if (drawn.has("variants")) {
            for (Map.Entry<String, JsonElement> entry : drawn.getAsJsonObject("variants").entrySet()) {
                parts.add(part(coreWhen(entry.getKey()), entry.getValue()));
            }
        } else {
            for (JsonElement element : drawn.getAsJsonArray("multipart")) {
                JsonObject part = element.getAsJsonObject().deepCopy();
                JsonObject cellWhen = BlockModelHooks.when(CELL, "0");
                if (part.has("when")) {
                    JsonArray all = new JsonArray();
                    all.add(part.get("when"));
                    all.add(cellWhen);
                    JsonObject and = new JsonObject();
                    and.add("AND", all);
                    part.add("when", and);
                } else {
                    part.add("when", cellWhen);
                }
                parts.add(part);
            }
        }
        return BlockModelHooks.multipart(parts);
    }

    private static void addPlain(DataBlock block, String model, String modelOff, JsonArray parts) {
        Direction[] facings = block.faces() ? Direction.values() : new Direction[]{null};
        for (Direction facing : facings) {
            for (boolean lit : new boolean[]{false, true}) {
                String key = (facing == null ? "" : "facing=" + facing.getSerializedName() + ",") + "lit=" + lit;
                int x = facing == null || facing == Direction.UP ? 0 : FacingFrames.xDegrees(facing);
                int y = facing == null ? 0 : FacingFrames.yDegrees(facing);
                parts.add(part(coreWhen(key), BlockModelHooks.variant(lit ? model : modelOff, x, y, false)));
            }
        }
    }

    private static JsonObject part(JsonObject when, JsonElement apply) {
        JsonObject part = new JsonObject();
        part.add("when", when);
        part.add("apply", apply);
        return part;
    }

    private static JsonObject coreWhen(String key) {
        JsonArray all = new JsonArray();
        if (!key.isEmpty()) {
            for (String condition : key.split(",")) {
                String[] pair = condition.split("=", 2);
                all.add(BlockModelHooks.when(pair[0], pair[1]));
            }
        }
        all.add(BlockModelHooks.when(CELL, "0"));
        if (all.size() == 1) {
            return all.get(0).getAsJsonObject();
        }
        JsonObject and = new JsonObject();
        and.add("AND", all);
        return and;
    }

    private boolean intact(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos core = corePos(state, pos);
        if (!level.hasChunkAt(core)) {
            return true;
        }
        BlockState coreState = level.getBlockState(core);
        if (!coreState.is(state.getBlock()) || coreState.getValue(property(coreState)) != 0) {
            return false;
        }
        for (int i = 1; i <= cells.size(); i++) {
            BlockPos cellPos = core.offset(offset(coreState, i));
            if (!level.hasChunkAt(cellPos)) {
                continue;
            }
            BlockState cellState = level.getBlockState(cellPos);
            if (!cellState.is(state.getBlock()) || cellState.getValue(property(cellState)) != i) {
                return false;
            }
        }
        return true;
    }

    private BlockPos offset(BlockState state, int cell) {
        Vector3i raw = cells.get(cell - 1);
        Matrix4f frame = state.getBlock() instanceof DataBlock block ? block.thingFrame(state) : new Matrix4f();
        Vector3f turned = frame.transformDirection(raw.x, raw.y, raw.z, new Vector3f());
        return new BlockPos(Math.round(turned.x), Math.round(turned.y), Math.round(turned.z));
    }

    private static IntegerProperty property(BlockState state) {
        return (IntegerProperty) state.getBlock().getStateDefinition().getProperty(CELL);
    }
}
