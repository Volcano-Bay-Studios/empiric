package xyz.volcanobay.empiric.client.editor.sound;

/** What the editor's shared top bar can do to whichever workspace is showing. */
interface EditorActions {

    boolean undo();

    boolean redo();

    boolean save();

    void stop();
}
