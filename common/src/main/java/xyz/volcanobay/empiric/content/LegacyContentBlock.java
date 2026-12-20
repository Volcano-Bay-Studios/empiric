package xyz.volcanobay.empiric.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.attachment.BlockEntityAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.prototype.Prototype;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.api.registry.BlockItemFactory;
import xyz.volcanobay.empiric.api.registry.NoItem;
import xyz.volcanobay.empiric.core.registry.Ref;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.registry.EmpiricBlockEntities;

// Remove after 0.2.15
public abstract class LegacyContentBlock extends Block implements EntityBlock {

    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);

    protected LegacyContentBlock() {
        super(Properties.of().noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(LIGHT, 0).setValue(BlockStateProperties.FACING, Direction.UP).setValue(BlockStateProperties.LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIGHT, BlockStateProperties.FACING, BlockStateProperties.LIT);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return EmpiricBlockEntities.CONTENT_BLOCK.get().create(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : (BlockEntityTicker<T>) (BlockEntityTicker<LegacyContentBlockEntity>) LegacyContentBlock::convert;
    }

    private static void convert(Level level, BlockPos pos, BlockState state, LegacyContentBlockEntity entity) {
        String id = entity.contentId();
        if (id == null || !(DataHosts.block(id) instanceof DataBlock block)) {
            return;
        }
        BlockState converted = block.defaultBlockState().setValue(DataBlock.LIT, state.getValue(BlockStateProperties.LIT));
        if (block.faces()) {
            converted = converted.setValue(DataBlock.FACING, state.getValue(BlockStateProperties.FACING));
        }
        if (BlockEntityAttachment.of(entity).modules().hasModules()) {
            Empiric.LOGGER.warn("The old content block {} at {} had block entity modules, which are dropped as it becomes a data block", id, pos);
        }
        level.setBlock(pos, converted, Block.UPDATE_ALL);
        Prototype prototype = Prototypes.TYPE.get(id);
        if (prototype != null) {
            Prototypes.apply(BlockAttachment.get(level, pos), prototype);
        }
    }

    @Register("content_block")
    public static class Full extends LegacyContentBlock {

        public static final Ref<Full> REF = Ref.create();

        public Full(Properties ignored) {
            super();
        }

        @BlockItemFactory
        static BlockItem item(Full block) {
            return new BlockItem(block, new Item.Properties());
        }
    }

    @Register("content_block_partial")
    @NoItem
    public static class Partial extends LegacyContentBlock {

        public Partial(Properties ignored) {
            super();
        }
    }
}
