package xyz.volcanobay.empiric.debug.module;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import xyz.volcanobay.empiric.api.attachment.BlockModule;
import xyz.volcanobay.empiric.api.behavior.ServerTickBehavior;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.ui.UiBehavior;
import xyz.volcanobay.empiric.api.ui.tooltip.TooltipBehavior;
import xyz.volcanobay.empiric.api.ui.tooltip.TooltipContent;
import xyz.volcanobay.empiric.core.data.Data;

public abstract class DebugModule extends BlockModule implements ServerTickBehavior, UiBehavior, TooltipBehavior {

    @Data(interval = 10)
    public String status = "";

    @Override
    public void serverTick() {
        if (level().isClientSide()) {
            return;
        }
        tick();
    }

    public abstract void tick();

    protected void clamp() {
    }

    @Override
    public void onClientUpdate(ServerPlayer player, String field) {
        clamp();
    }

    @Override
    public String tooltipTitle(Player viewer) {
        return tooltipIcon().getHoverName().getString();
    }

    @Override
    public ItemStack tooltipIcon() {
        return new ItemStack(state().getBlock());
    }

    /**
     * Which way the block faces, up for a block that doesn't.
     */
    protected Direction facing() {
        return state().getOptionalValue(BlockStateProperties.FACING).orElse(Direction.UP);
    }

    @Override
    public void tooltip(TooltipContent content, Player viewer) {
        content.text(() -> status);
    }

    protected static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    protected static Chemical chemical(String id) {
        return id == null || id.isEmpty() ? null : ChemicalRegistry.getChemical(id);
    }
}
