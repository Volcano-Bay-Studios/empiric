package xyz.volcanobay.empiric.api.part;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.system.HeldThings;

import java.util.function.Supplier;

/**
 * The item a part is placed from. In creative it still leaves the hand unless placed while sneaking, so the inventory
 * stays tidy.
 */
public class PartItem extends Item {

    private final Supplier<PartType> type;

    public PartItem(Supplier<PartType> type, Properties properties) {
        super(properties);
        this.type = type;
    }

    public PartType type() {
        return type.get();
    }

    /**
     * @return Whether to draw where it would go while the player aims with it. The hit is the block aimed at
     */
    public boolean showsPlacement(Level level, Player player, BlockHitResult hit) {
        return PartModules.HANDHELD.get(type()) == null;
    }

    /**
     * @return Where the player's aim counts as hitting when placing.
     */
    public BlockHitResult placementHit(Level level, Player player, BlockHitResult hit) {
        return hit;
    }

    /**
     * @return Degrees to turn the part past the quarter turn of the way the player faces.
     */
    public float placementTurn(Player player, ItemStack stack) {
        return 0;
    }

    /**
     * Must return PASS, not FAIL, when it can't place, so the item's own use still runs.
     */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        PartType part = type();
        BlockHitResult hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(), context.getClickedPos(), context.isInside());
        if (player != null) {
            hit = placementHit(level, player, hit);
        }
        Direction facing = player != null ? player.getDirection() : Direction.NORTH;
        Placement.Result result = Placement.find(level, part, hit, facing, player != null ? placementTurn(player, stack) : 0);
        if (!result.ok()) {
            String key = result.failure() == null ? null : result.failure().key();
            if (player != null && !level.isClientSide && key != null) {
                player.displayClientMessage(Component.translatable(key), true);
            }
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            if (player != null && usedHeld(player, context.getHand(), stack)) {
                return InteractionResult.SUCCESS;
            }
            HeldThings.handOver(stack);
            if (Parts.place(level, result.spot(), part, stack.copyWithCount(1)) == null) {
                return InteractionResult.PASS;
            }
            level.playSound(null, result.spot().host(), part.cell().defaultBlockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6f, 1.0f);
        } else {
            Placement.clientPlaced.placed(result.spot(), part, stack.copyWithCount(1));
        }
        consume(player, context.getHand(), stack);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Gives the use to the modules of the thing held in the hand, on the server. A use on a block only reaches them when
     * the part could be placed there, so the client, which then uses the item in the air instead, doesn't cause a second.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && usedHeld(player, hand, stack)) {
            return InteractionResultHolder.success(stack);
        }
        return super.use(level, player, hand);
    }

    private static boolean usedHeld(Player player, InteractionHand hand, ItemStack stack) {
        Thing held = HeldThings.get(player, hand);
        if (held == null || !held.hasModules()) {
            return false;
        }
        return EmpiricEvents.raise(held, new ThingEvents.Used(held, player, hand, stack)).isCancelled();
    }

    protected static void consume(@Nullable Player player, InteractionHand hand, ItemStack stack) {
        if (player == null || !player.isCreative()) {
            stack.shrink(1);
        } else if (!player.isShiftKeyDown()) {
            player.setItemInHand(hand, stack.getCount() > 1 ? stack.copyWithCount(stack.getCount() - 1) : ItemStack.EMPTY);
        }
    }
}
