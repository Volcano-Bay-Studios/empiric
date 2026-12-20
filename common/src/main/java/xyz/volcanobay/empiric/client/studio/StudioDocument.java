package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.core.data.schema.SchemaDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataInheritance;
import xyz.volcanobay.empiric.core.ui.widget.DataTreeEditor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * One file open in Studio: what the server has, what is being edited, and the undo history. Edits in quick succession
 * to the same place count as one step.
 */
public final class StudioDocument {

    private static final long MERGE_MILLIS = 800;
    private static final int HISTORY = 200;

    private final String pack;
    private final String path;
    private final String category;
    private final String id;
    private final Deque<DataNode> undo = new ArrayDeque<>();
    private final Deque<DataNode> redo = new ArrayDeque<>();
    String type = "";
    boolean writable;
    boolean inheritable;
    boolean checked;
    boolean binary;
    boolean exists;
    String winner = "";
    String invalidText;
    DataNode saved;
    DataNode content = DataNode.object();
    DataNode inherited;
    SchemaDocument schema;
    List<String> problems = List.of();
    List<String> saveProblems = List.of();
    long version;
    long checkedVersion;
    long seenVersion;
    String lastParents = "";
    private long lastEdit;
    private boolean gesture;
    private Deque<DataNode> redoAtStart;
    private List<String> lastPath;

    StudioDocument(String pack, String path, String category, String id) {
        this.pack = pack;
        this.path = path;
        this.category = category;
        this.id = id;
    }

    public String pack() {
        return pack;
    }

    public String path() {
        return path;
    }

    public String category() {
        return category;
    }

    public String id() {
        return id;
    }

    /**
     * The empiric data type of the file, or empty for vanilla data and assets.
     */
    public String type() {
        return type;
    }

    public boolean writable() {
        return writable;
    }

    public DataNode content() {
        return content;
    }

    /**
     * What the file's parents give it, or null when its type has no inheritance.
     */
    public DataNode inherited() {
        return inherited;
    }

    public SchemaDocument schema() {
        return schema;
    }

    /**
     * The content with what the parents give it merged in, as the game will see it. Entries the file removes from its
     * parents are gone at the top of each object it merges into, but a removal deeper in an entry only the file has stays
     * as a JSON null. Don't change the result, it may be the content itself.
     */
    public DataNode effective() {
        if (inherited == null || !inherited.isObject() || !content.isObject()) {
            return content;
        }
        DataNode merged = inherited.copy();
        DataInheritance.merge(merged, content);
        return merged;
    }

    /**
     * The value at the path in {@link #effective()}, or null when there is none.
     */
    public DataNode effective(List<String> at) {
        return DataNode.at(effective(), at);
    }

    /**
     * Whether the parents give the file a value at the path, so removing it has to write a JSON null over it.
     */
    public boolean isInherited(List<String> at) {
        DataNode found = inherited == null ? null : DataNode.at(inherited, at);
        return found != null && !found.isNull();
    }

    /**
     * Removes the value at the path. When the parents give it one, a JSON null is written so it stays removed.
     */
    public void remove(List<String> at) {
        set(at, isInherited(at) ? DataNode.NULL : null);
    }

    /**
     * Makes the value at the path the file's own and returns it, ready to be changed and set back. An inherited value is
     * copied in, and when the containing value is a list the parents give, the whole list is copied in first, since list
     * entries can't be overridden one by one. With an object {@code seed}, keys the value lacks are filled from the seed,
     * and a value that isn't an object is replaced. With nothing at the path the seed is used.
     *
     * @param seed the value to start from, or null
     * @return the value now set at the path, or null when there is none and no seed
     */
    public DataNode ownCopy(List<String> at, DataNode seed) {
        if (at.size() > 1) {
            List<String> parent = at.subList(0, at.size() - 1);
            DataNode inheritedParent = effective(parent);
            if (DataNode.at(content, parent) == null && inheritedParent != null && inheritedParent.isArray()) {
                set(parent, inheritedParent.copy());
            }
        }
        boolean objectSeed = seed != null && seed.isObject();
        DataNode own = DataNode.at(content, at);
        if (own == null || objectSeed && !own.isObject()) {
            DataNode inheritedValue = effective(at);
            own = inheritedValue != null && (!objectSeed || inheritedValue.isObject()) ? inheritedValue.copy() : seed == null ? null : seed.copy();
        } else {
            own = own.copy();
        }
        if (own == null) {
            return null;
        }
        if (objectSeed && own.isObject()) {
            for (Map.Entry<String, DataNode> fill : seed.entries().entrySet()) {
                if (own.get(fill.getKey()) == null) {
                    own.put(fill.getKey(), fill.getValue());
                }
            }
        }
        set(at, own);
        return own;
    }

    /**
     * The ids of the file's parents in the order it names them. Empty when it has none.
     */
    public List<String> parents() {
        List<String> names = new ArrayList<>();
        DataNode parent = content.isObject() ? content.get(DataInheritance.PARENT) : null;
        if (parent != null && !parent.isNull()) {
            parent.elementsOrSelf().forEach(each -> names.add(each.asString()));
        }
        return names;
    }

    /**
     * The ids of the modules the file has, its own first and then the ones its parents give it.
     */
    public List<String> modules() {
        List<String> modules = new ArrayList<>();
        for (DataNode source : new DataNode[]{content, inherited}) {
            DataNode own = source != null && source.isObject() ? source.get("modules") : null;
            if (own != null && own.isObject()) {
                for (String id : own.entries().keySet()) {
                    if (!modules.contains(id)) {
                        modules.add(id);
                    }
                }
            }
        }
        return modules;
    }

    public List<String> problems() {
        List<String> all = new ArrayList<>(saveProblems);
        for (String line : problems) {
            if (!all.contains(line)) {
                all.add(line);
            }
        }
        return all;
    }

    /**
     * Problems that name the path, such as {@code modules.empiric:vent.rate: too high} for the path
     * {@code [modules, empiric:vent, rate]}.
     */
    public List<String> problemsAt(List<String> at) {
        if (at.isEmpty()) {
            return List.of();
        }
        String prefix = String.join(".", at) + ": ";
        List<String> found = new ArrayList<>();
        for (String line : problems()) {
            if (line.startsWith(prefix)) {
                found.add(line.substring(prefix.length()));
            }
        }
        return found;
    }

    /**
     * Problems that don't name a field of the schema, shown at the top.
     */
    public List<String> generalProblems() {
        List<String> general = new ArrayList<>();
        for (String line : problems()) {
            int colon = line.indexOf(": ");
            if (colon < 0 || schema == null || line.substring(0, colon).contains(" ")) {
                general.add(line);
            }
        }
        return general;
    }

    public boolean dirty() {
        return invalidText == null && (saved == null || !saved.equals(content));
    }

    public String title() {
        return name() + (dirty() ? " *" : "");
    }

    /**
     * The last part of the id, the name a tab shows.
     */
    public String name() {
        String name = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        int slash = name.lastIndexOf('/');
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    /**
     * Sets the value at a path. Null removes it.
     */
    public void set(List<String> at, DataNode value) {
        replace(DataNode.with(content, at, value), at);
    }

    /**
     * Replaces the whole content, as the JSON view does.
     */
    public void replace(DataNode next, List<String> at) {
        if (next.equals(content)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!gesture && (lastPath == null || !lastPath.equals(at) || now - lastEdit > MERGE_MILLIS)) {
            undo.push(content);
            while (undo.size() > HISTORY) {
                undo.removeLast();
            }
        }
        redo.clear();
        lastEdit = now;
        lastPath = at;
        content = next;
        invalidText = null;
        version++;
    }

    /**
     * Starts an edit made of many changes, such as dragging a handle, so it undoes in one step however long it takes.
     */
    public void beginGesture() {
        if (gesture) {
            return;
        }
        undo.push(content);
        while (undo.size() > HISTORY) {
            undo.removeLast();
        }
        redoAtStart = new ArrayDeque<>(redo);
        gesture = true;
    }

    public void endGesture() {
        endGesture(true);
    }

    /**
     * Ends the gesture. With {@code keep} false the content goes back to how it was when the gesture began, as if it
     * never happened.
     */
    public void endGesture(boolean keep) {
        if (gesture && !undo.isEmpty()) {
            if (!keep) {
                DataNode start = undo.pop();
                if (!start.equals(content)) {
                    content = start;
                    version++;
                }
                redo.clear();
                redo.addAll(redoAtStart);
            } else if (undo.peek().equals(content)) {
                undo.pop();
            }
        }
        gesture = false;
        redoAtStart = null;
        lastPath = null;
    }

    public boolean undo() {
        if (undo.isEmpty()) {
            return false;
        }
        redo.push(content);
        content = undo.pop();
        lastPath = null;
        version++;
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) {
            return false;
        }
        undo.push(content);
        content = redo.pop();
        lastPath = null;
        version++;
        return true;
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    void revert() {
        if (saved != null) {
            replace(saved.copy(), null);
        }
    }

    boolean same(String otherPack, String otherPath) {
        return pack.equals(otherPack) && path.equals(otherPath);
    }
}
