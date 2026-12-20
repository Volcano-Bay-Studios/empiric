package xyz.volcanobay.empiric.api.block.module;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.Set;

/**
 * Makes a data block a pane like glass panes and iron bars. It adds the four side states and {@code waterlogged},
 * joins to solid faces, walls and other panes, and counts as an {@link IronBarsBlock}, so vanilla panes join it too.
 * The model ids default to the block model with {@code _post}, {@code _side}, {@code _side_alt}, {@code _noside}
 * and {@code _noside_alt}.
 */
public class PaneModule extends CrossModule implements BlockModelHooks {

    @Override
    public String renderType(DataBlock block) {
        return "cutout";
    }

    private static final VoxelShape[] SHAPES = CrossShapes.make(1.0F, 1.0F, 16.0F, 0.0F, 16.0F);

    public PaneModule() {
        super(SHAPES, SHAPES);
    }

    /**
     * The model of the post, or the block model with {@code _post} if not set.
     */
    @Data(optional = true)
    public String post;
    /**
     * The model of an arm to the north or east, or the block model with {@code _side} if not set.
     */
    @Data(optional = true)
    public String side;
    /**
     * The model of an arm to the south or west, or the block model with {@code _side_alt} if not set.
     */
    @Data(optional = true)
    public String sideAlt;
    /**
     * The model of the end face with no arm to the north or west, or the block model with {@code _noside} if not set.
     */
    @Data(optional = true)
    public String noside;
    /**
     * The model of the end face with no arm to the east or south, or the block model with {@code _noside_alt} if not set.
     */
    @Data(optional = true)
    public String nosideAlt;

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(IronBarsBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noOcclusion().dynamicShape();
    }

    @Override
    boolean connects(BlockState neighbor, boolean sideSolid, Direction face) {
        return attachesTo(neighbor, sideSolid);
    }

    /**
     * Whether the pane joins the neighbour, whose face towards the pane is solid or not as {@code solidSide} says.
     */
    public boolean attachesTo(BlockState state, boolean solidSide) {
        return !Block.isExceptionForConnection(state) && solidSide
                || BlockTypes.actsAs(state, IronBarsBlock.class)
                || state.is(BlockTags.WALLS)
                || BlockTypes.actsAs(state, WallBlock.class);
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        String sideModel = BlockModelHooks.id(side, model, "_side");
        String sideAltModel = BlockModelHooks.id(sideAlt, model, "_side_alt");
        String nosideModel = BlockModelHooks.id(noside, model, "_noside");
        String nosideAltModel = BlockModelHooks.id(nosideAlt, model, "_noside_alt");
        JsonArray parts = new JsonArray();
        parts.add(BlockModelHooks.part(null, BlockModelHooks.variant(BlockModelHooks.id(post, model, "_post"), 0, 0, false)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("north", "true"), BlockModelHooks.variant(sideModel, 0, 0, false)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("east", "true"), BlockModelHooks.variant(sideModel, 0, 90, false)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("south", "true"), BlockModelHooks.variant(sideAltModel, 0, 0, false)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("west", "true"), BlockModelHooks.variant(sideAltModel, 0, 90, false)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("north", "false"), BlockModelHooks.variant(nosideModel, 0, 0, false)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("east", "false"), BlockModelHooks.variant(nosideAltModel, 0, 0, false)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("south", "false"), BlockModelHooks.variant(nosideAltModel, 0, 90, false)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("west", "false"), BlockModelHooks.variant(nosideModel, 0, 270, false)));
        return BlockModelHooks.multipart(parts);
    }
}
