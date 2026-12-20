package xyz.volcanobay.empiric.api.block.module;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.Set;

/**
 * Makes a data block a fence, the way vanilla's fence blocks work. It adds the four side states and
 * {@code waterlogged}, joins to solid faces, gates and other fences of its kind, and counts as a {@link FenceBlock}.
 * Vanilla fences of the same kind join to it too. The prototype's block model is the inventory model of the item.
 * The model ids default to the block model with {@code _post}, {@code _side} and {@code _inventory}.
 */
public class FenceModule extends CrossModule implements BlockModelHooks {

    public FenceModule() {
        super(CrossShapes.make(2.0F, 2.0F, 16.0F, 0.0F, 16.0F), CrossShapes.make(2.0F, 2.0F, 24.0F, 0.0F, 24.0F));
    }

    /**
     * Whether it is a wooden fence. Fences join to others of the same kind, so wooden and nether brick fences don't
     * join each other.
     */
    @Data
    public boolean wooden = true;
    /**
     * The model of the fence post, or the block model with {@code _post} if not set.
     */
    @Data(optional = true)
    public String post;
    /**
     * The model of one arm, or the block model with {@code _side} if not set.
     */
    @Data(optional = true)
    public String side;
    /**
     * The model of the item, or the block model with {@code _inventory} if not set.
     */
    @Data(optional = true)
    public String inventory;

    /**
     * Whether the state is a data fence of this kind.
     */
    public static boolean isDataFence(BlockState state, boolean wooden) {
        FenceModule fence = BuildingModules.FENCE.get(state);
        return fence != null && fence.wooden == wooden && state.hasProperty(BlockStateProperties.NORTH);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(FenceBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.dynamicShape();
    }

    @Override
    boolean connects(BlockState neighbor, boolean sideSolid, Direction face) {
        return connectsTo(neighbor, sideSolid, face);
    }

    /**
     * Whether the fence joins the neighbour on the side that is its {@code direction} face.
     */
    public boolean connectsTo(BlockState state, boolean sideSolid, Direction direction) {
        boolean sameFence = isDataFence(state, wooden) || state.is(BlockTags.FENCES) && state.is(BlockTags.WOODEN_FENCES) == wooden;
        boolean gate = BlockTypes.actsAs(state, FenceGateBlock.class) && FenceGateBlock.connectsToDirection(state, direction);
        return !Block.isExceptionForConnection(state) && sideSolid || sameFence || gate;
    }

    @Override
    public ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide && stack.is(Items.LEAD)) {
            return ItemInteractionResult.SUCCESS;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return level.isClientSide() ? InteractionResult.PASS : LeadItem.bindPlayerMobs(player, level, pos);
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonArray parts = new JsonArray();
        parts.add(BlockModelHooks.part(null, BlockModelHooks.variant(BlockModelHooks.id(post, model, "_post"), 0, 0, false)));
        String sideModel = BlockModelHooks.id(side, model, "_side");
        parts.add(BlockModelHooks.part(BlockModelHooks.when("north", "true"), BlockModelHooks.variant(sideModel, 0, 0, true)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("east", "true"), BlockModelHooks.variant(sideModel, 0, 90, true)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("south", "true"), BlockModelHooks.variant(sideModel, 0, 180, true)));
        parts.add(BlockModelHooks.part(BlockModelHooks.when("west", "true"), BlockModelHooks.variant(sideModel, 0, 270, true)));
        return BlockModelHooks.multipart(parts);
    }

    @Override
    public String itemModel(DataBlock block, String model) {
        return BlockModelHooks.id(inventory, model, "_inventory");
    }
}
