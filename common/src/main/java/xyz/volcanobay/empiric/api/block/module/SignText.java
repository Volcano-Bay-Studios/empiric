package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import xyz.volcanobay.empiric.api.attachment.BlockModule;
import xyz.volcanobay.empiric.api.ui.tooltip.TooltipBehavior;
import xyz.volcanobay.empiric.api.ui.tooltip.TooltipContent;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * The text of a block with the {@link SignModule}, copied from the type module when the module attaches.
 */
public class SignText extends BlockModule implements TooltipBehavior {

    private static final int MAX_LINES = 4;

    @Data
    public List<String> lines = new ArrayList<>();
    @Data
    public String color = "";

    @Override
    protected void onAttach() {
        if (level().isClientSide() || !lines.isEmpty()) {
            return;
        }
        SignModule config = FunctionalModules.SIGN.get(state());
        if (config == null) {
            return;
        }
        lines = new ArrayList<>(config.lines.subList(0, Math.min(MAX_LINES, config.lines.size())));
        color = config.color == null ? "" : config.color;
    }

    @Override
    public void tooltip(TooltipContent content, Player viewer) {
        ChatFormatting formatting = color == null || color.isEmpty() ? null : ChatFormatting.getByName(color);
        String prefix = formatting == null ? "" : formatting.toString();
        for (String line : lines) {
            content.text(prefix + Component.translatable(line).getString());
        }
    }
}
