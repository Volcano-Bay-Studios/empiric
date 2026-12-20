package xyz.volcanobay.empiric.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import xyz.volcanobay.empiric.api.ui.UiScreenType;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiRoot;
import xyz.volcanobay.empiric.core.ui.Widget;

/**
 * Hosts a widget tree without slots as a vanilla screen. It closes itself once its module is detached.
 */
public class UiScreenHost extends WidgetScreen {

    private final UiScreenType<?> screenType;
    private final Module<?> module;
    private boolean tracked;
    private boolean controlHeld;

    public UiScreenHost(UiScreenType<?> screenType, Module<?> module, Widget content, boolean tracked) {
        super(Component.literal(screenType.id().toString()), content, module, Double.MAX_VALUE, null);
        this.screenType = screenType;
        this.module = module;
        this.tracked = tracked;
    }

    public UiScreenType<?> screenType() {
        return screenType;
    }

    public Module<?> module() {
        return module;
    }

    public UiRoot root() {
        return root;
    }

    @Override
    public void tick() {
        if (!module.isAttached()) {
            onClose();
            return;
        }
        super.tick();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    protected void renderRoot(GuiCanvas canvas, float partialTick) {
        super.renderRoot(canvas, partialTick);
        PresenceCursors.render(canvas, screenType, module, root);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        root.modifiers(hasShiftDown() ? Keys.SHIFT : 0);
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        controlHeld = Keys.control(modifiers);
        if (super.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (root.focused() == null && minecraft != null && minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return controlHeld || super.charTyped(character, modifiers);
    }

    @Override
    public void removed() {
        super.removed();
        if (tracked) {
            UiClient.closed(screenType, module);
        }
    }

    void closeFromServer() {
        tracked = false;
        onClose();
    }

    /**
     * The server already replaced this screen, so closing it shouldn't report back.
     */
    void untrack() {
        tracked = false;
    }
}
