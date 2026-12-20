package xyz.volcanobay.empiric.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.ui.UiRoot;
import xyz.volcanobay.empiric.core.ui.Widget;

/**
 * A client-only screen that shows one widget tree, for tools that aren't backed by a module. It draws at a GUI scale of
 * at most two, so dense tools have room. Escape closes popups and focus first, then the screen.
 */
public class WidgetScreen extends Screen {

    private static final double MAX_SCALE = 2;

    private final Widget content;
    private final Module<?> module;
    private final double maxScale;
    private final Runnable onRemoved;
    private final ClientUiHost.Characters characters = new ClientUiHost.Characters();
    protected UiRoot root;
    private float factor = 1;

    /**
     * @param onRemoved runs once when the screen goes away, or null
     */
    public WidgetScreen(Component title, Widget content, Runnable onRemoved) {
        this(title, content, null, MAX_SCALE, onRemoved);
    }

    protected WidgetScreen(Component title, Widget content, Module<?> module, double maxScale, Runnable onRemoved) {
        super(title);
        this.content = content;
        this.module = module;
        this.maxScale = maxScale;
        this.onRemoved = onRemoved;
    }

    public Widget content() {
        return content;
    }

    @Override
    protected void init() {
        if (root == null) {
            root = new UiRoot(content, module, new ClientUiHost(font, this::onClose));
        }
        double guiScale = minecraft == null ? maxScale : minecraft.getWindow().getGuiScale();
        factor = (float) (Math.min(guiScale, maxScale) / guiScale);
        root.resize(Math.round(width / factor), Math.round(height / factor));
    }

    private double scaled(double value) {
        return value / factor;
    }

    @Override
    public void tick() {
        root.tick();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.pose().pushPose();
        graphics.pose().scale(factor, factor, 1);
        GuiCanvas canvas = new GuiCanvas(graphics, root.host().font(), font);
        renderRoot(canvas, partialTick);
        canvas.finish();
        graphics.pose().popPose();
    }

    protected void renderRoot(GuiCanvas canvas, float partialTick) {
        root.render(canvas, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        root.pointerMove(scaled(mouseX), scaled(mouseY));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return root.pointerDown(scaled(mouseX), scaled(mouseY), button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return root.pointerUp(scaled(mouseX), scaled(mouseY), button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return root.pointerDrag(scaled(mouseX), scaled(mouseY), scaled(dragX), scaled(dragY), button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return root.scroll(scaled(mouseX), scaled(mouseY), scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (root.key(keyCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return typed(characters, root, character, modifiers);
    }

    static boolean typed(ClientUiHost.Characters characters, UiRoot root, char character, int modifiers) {
        int codepoint = characters.accept(character);
        return codepoint < 0 || root.character(codepoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        if (root != null) {
            root.dispose();
        }
        if (onRemoved != null) {
            onRemoved.run();
        }
    }
}
