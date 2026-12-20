package xyz.volcanobay.empiric.client.editor.sound;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.client.ui.ClientUiHost;
import xyz.volcanobay.empiric.client.ui.GuiCanvas;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiRoot;

/**
 * Hosts the {@link SoundEditorView}. It draws at a GUI scale of at most two so the panes have room, and doesn't pause
 * the game, because pausing would also pause the audition.
 */
public final class SoundEditorScreen extends Screen {

    private static final double EDITOR_SCALE = 2;
    private static final int KEY_P = 80;

    private final String initial;
    private final ClientUiHost.Characters characters = new ClientUiHost.Characters();
    private SoundEditorEnvironment environment;
    private SoundEditorView view;
    private MusicEditorEnvironment musicEnvironment;
    private MusicEditorView music;
    private UiRoot root;
    private ClientUiHost host;
    private float factor = 1;

    private SoundEditorScreen(String initial) {
        super(Component.literal("Empiric Sounds"));
        this.initial = initial;
    }

    /** Opens the editor on a sound, or on the first loaded sound if the id is empty. */
    public static void open(String id) {
        Minecraft.getInstance().setScreen(new SoundEditorScreen(id));
    }

    @Override
    protected void init() {
        if (root == null) {
            host = new ClientUiHost(font, this::onClose);
            environment = new ClientSoundEditorEnvironment();
            view = new SoundEditorView(environment);
            musicEnvironment = new ClientMusicEditorEnvironment();
            music = new MusicEditorView(musicEnvironment);
            view.dockInto(music.dock());
            music.restoreLayout();
            music.onEditSound(view::requestOpen);
            music.linkSound(view);
            view.onPlay(music::stop);
            root = new UiRoot(music, null, host);
            String first = initial;
            if (first.isEmpty()) {
                first = "empiric:new_sound";
                for (String sound : EmpiricSounds.DEFINITIONS.definitions().keySet()) {
                    first = sound;
                    break;
                }
            }
            view.open(first);
            String firstSong = EmpiricSounds.MUSIC.entries().isEmpty() ? "empiric:song_1" : EmpiricSounds.MUSIC.entries().iterator().next().id();
            music.open(firstSong);
            music.setSoundWorkspace(!initial.isEmpty());
        }
        double guiScale = minecraft == null ? EDITOR_SCALE : minecraft.getWindow().getGuiScale();
        factor = (float) (Math.min(guiScale, EDITOR_SCALE) / guiScale);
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
        GuiCanvas canvas = new GuiCanvas(graphics, host.font(), font);
        root.render(canvas, partialTick);
        canvas.finish();
        graphics.pose().popPose();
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
        root.modifiers((hasShiftDown() ? Keys.SHIFT : 0) | (hasControlDown() ? Keys.CONTROL : 0));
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
        root.modifiers((hasShiftDown() ? Keys.SHIFT : 0) | (hasControlDown() ? Keys.CONTROL : 0));
        return root.scroll(scaled(mouseX), scaled(mouseY), scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == KEY_P && Keys.control(modifiers)) {
            music.openCommands();
            return true;
        }
        if ((music.isSoundWorkspace() ? view.shortcut(keyCode, modifiers) : music.shortcut(keyCode, modifiers)) || root.key(keyCode, modifiers)) {
            return true;
        }
        if (keyCode == Keys.ESCAPE) {
            if (!music.confirmClose()) {
                music.setSoundWorkspace(false);
                music.dock().show("timeline");
            } else if (!view.confirmClose()) {
                music.setSoundWorkspace(true);
                music.dock().show("sound_graph");
            } else {
                onClose();
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (music.keyUp(keyCode)) {
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        int codepoint = characters.accept(character);
        return codepoint < 0 || root.character(codepoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        if (environment != null) {
            environment.stop();
            music.closeInputs();
            musicEnvironment.stop();
            music.saveLayout();
        }
        if (root != null) {
            root.dispose();
        }
    }
}
