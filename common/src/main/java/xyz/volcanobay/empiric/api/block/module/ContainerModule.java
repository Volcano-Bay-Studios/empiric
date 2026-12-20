package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

/**
 * Gives a data block an inventory the way a chest has one. Using the block opens a chest menu, hoppers can fill and
 * empty it, and the block can drop its items when it breaks. The items live in a {@link ContainerContents} that
 * attaches when the block is placed, so the block needs no block entity.
 */
public class ContainerModule extends Module<TypeAttachment> implements BlockHooks {

    private static final MenuType<?>[] MENUS = {MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3, MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6};

    /**
     * The rows of nine slots, from 1 to 6.
     */
    @Data
    public int rows = 3;
    /**
     * The title of the menu, as a translation key or plain text. The block's name is used when it is empty.
     */
    @Data(optional = true)
    public String title;
    /**
     * Whether a comparator reads how full the container is.
     */
    @Data
    public boolean comparator = true;
    @Data(id = "drops_contents")
    public boolean dropsContents = true;
    /**
     * The id of the sound played when the first player opens the menu, or empty for none.
     */
    @Data(id = "open_sound", optional = true)
    public String openSound;
    /**
     * The id of the sound played when the last player closes the menu, or empty for none.
     */
    @Data(id = "close_sound", optional = true)
    public String closeSound;

    /**
     * The number of slots.
     */
    public int size() {
        return Math.clamp(rows, 1, 6) * 9;
    }

    /**
     * The items of the container block at {@code pos}, or null if the block there has no container type module. The
     * server attaches the module if the block somehow has none.
     */
    @Nullable
    public static ContainerView view(Level level, BlockPos pos) {
        return view(level, pos, level.getBlockState(pos));
    }

    @Nullable
    private static ContainerView view(Level level, BlockPos pos, BlockState state) {
        ContainerModule config = FunctionalModules.CONTAINER.get(state);
        if (config == null) {
            return null;
        }
        ContainerContents module = FunctionalModules.CONTAINER_MODULE.get(level, pos);
        if (module == null && !level.isClientSide() && FunctionalModules.CONTAINER_MODULE.isEnabled()) {
            module = FunctionalModules.CONTAINER_MODULE.attach(level, pos);
        }
        return module == null ? null : new ContainerView(module, config);
    }

    @Override
    public boolean hasAnalogOutput(BlockState state, boolean has) {
        return has || comparator;
    }

    @Override
    public int analogOutput(BlockState state, Level level, BlockPos pos, int output) {
        if (!comparator) {
            return output;
        }
        ContainerView view = view(level, pos, state);
        return view == null ? output : AbstractContainerMenu.getRedstoneSignalFromContainer(view);
    }

    @Nullable
    @Override
    public MenuProvider menuProvider(BlockState state, Level level, BlockPos pos) {
        ContainerView view = view(level, pos, state);
        if (view == null) {
            return null;
        }
        int menuRows = Math.clamp(rows, 1, 6);
        Component name = title == null || title.isEmpty() ? state.getBlock().getName() : Component.translatable(title);
        return new SimpleMenuProvider((id, inventory, player) -> new ChestMenu(MENUS[menuRows - 1], id, inventory, view, menuRows), name);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        MenuProvider provider = menuProvider(state, level, pos);
        if (provider == null) {
            return InteractionResult.PASS;
        }
        player.openMenu(provider);
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!dropsContents || movedByPiston || level.isClientSide() || state.is(newState.getBlock())) {
            return;
        }
        ContainerView view = view(level, pos, state);
        if (view == null) {
            return;
        }
        Containers.dropContents(level, pos, view);
        view.clearContent();
    }
}
