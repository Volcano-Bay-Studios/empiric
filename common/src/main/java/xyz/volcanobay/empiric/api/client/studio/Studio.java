package xyz.volcanobay.empiric.api.client.studio;

import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Widget;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Everything Empiric Studio can be extended with. Editors, field editors, preview contributors, completions, toolbar
 * buttons, menu entries, panels and file icons are all registered here, by Empiric's own features the same way as by any
 * other mod. Register on the client during mod setup, before Studio first opens.
 */
public final class Studio {

    private static final Map<String, StudioEditor> EDITORS = new HashMap<>();
    private static final Map<String, Map<String, DataNode>> TEMPLATES = new HashMap<>();
    private static final List<FieldEntry> FIELDS = new ArrayList<>();
    private static final List<PreviewContributor> PREVIEWS = new ArrayList<>();
    private static final Map<String, CompletionSource> COMPLETIONS = new HashMap<>();
    private static final List<CompletionSource> COMPLETION_FALLBACKS = new ArrayList<>();
    private static final List<ToolbarAction> TOOLBAR = new ArrayList<>();
    private static final Map<String, List<MenuContribution>> MENUS = new HashMap<>();
    private static final List<PanelEntry> PANELS = new ArrayList<>();
    private static final Map<String, String> FILE_ICONS = new LinkedHashMap<>();

    private Studio() {
    }

    /**
     * A panel that can be docked in the Studio window.
     *
     * @param id            the dock id, which saved layouts refer to, so keep it stable
     * @param title         the title on the panel's tab
     * @param factory       makes the panel's content once per Studio window
     * @param openByDefault whether the default layout shows it
     */
    public record PanelEntry(String id, String title, Function<StudioContext, Widget> factory, boolean openByDefault) {
    }

    private record FieldEntry(String typeId, List<String> pattern, FieldEditor editor) {
    }

    /**
     * Uses this editor for files of the data type with this id, such as {@code empiric:prototypes}, in place of the form
     * built from the type's schema. A later registration for the same type replaces an earlier one.
     */
    public static void editor(String typeId, StudioEditor editor) {
        EDITORS.put(typeId, editor);
    }

    /**
     * The editor registered for the data type, or null when its files get the schema form.
     */
    public static StudioEditor editorFor(String typeId) {
        return EDITORS.get(typeId);
    }

    /**
     * Offers {@code content} as a starting point when making a new file of the data type. The content is copied, and
     * templates are listed in the order they were registered.
     */
    public static void template(String typeId, String name, DataNode content) {
        TEMPLATES.computeIfAbsent(typeId, id -> new LinkedHashMap<>()).put(name, content.copy());
    }

    /**
     * The templates for the data type by name, in registration order. Never null.
     */
    public static Map<String, DataNode> templates(String typeId) {
        return Collections.unmodifiableMap(TEMPLATES.getOrDefault(typeId, Map.of()));
    }

    /**
     * Shows the fields of a data type at paths matching {@code pathPattern} with this editor, in any Studio form for the
     * type. The pattern is a dotted path, such as {@code modules.empiric:behavior}, where {@code *} matches any one
     * segment. Fields a dedicated editor shows its own way come first. When more than one pattern matches, the first one
     * registered wins.
     */
    public static void field(String typeId, String pathPattern, FieldEditor editor) {
        FIELDS.add(new FieldEntry(typeId, List.of(pathPattern.split("\\.", -1)), editor));
    }

    /**
     * The field editor for the path in a file of the data type, or null for the form's usual one.
     */
    public static FieldEditor fieldEditor(String typeId, List<String> path) {
        for (FieldEntry entry : FIELDS) {
            if (entry.typeId().equals(typeId) && matches(entry.pattern(), path)) {
                return entry.editor();
            }
        }
        return null;
    }

    private static boolean matches(List<String> pattern, List<String> path) {
        if (pattern.size() != path.size()) {
            return false;
        }
        for (int i = 0; i < pattern.size(); i++) {
            String segment = pattern.get(i);
            if (!segment.equals("*") && !segment.equals(path.get(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Adds what the contributor shows to the Preview panel. Contributors run in registration order, which decides the
     * order of outlines and which one wins a click when two overlap.
     */
    public static void preview(PreviewContributor contributor) {
        PREVIEWS.add(contributor);
    }

    /**
     * Every preview contributor, in registration order.
     */
    public static List<PreviewContributor> previews() {
        return Collections.unmodifiableList(PREVIEWS);
    }

    /**
     * Suggests values for text fields whose schema has this format, such as {@code field_ref}. The fallbacks are not
     * tried for the format, even when the source returns null. A later registration for the same format replaces an
     * earlier one.
     */
    public static void completion(String format, CompletionSource source) {
        COMPLETIONS.put(format, source);
    }

    /**
     * The source registered for the format, or null.
     */
    public static CompletionSource completionSource(String format) {
        return COMPLETIONS.get(format);
    }

    /**
     * Tries this source for text fields whose format has no registered source, for example to guess from the field's
     * name. Fallbacks are tried in registration order and the first one that returns a completer wins.
     */
    public static void completionFallback(CompletionSource source) {
        COMPLETION_FALLBACKS.add(source);
    }

    /**
     * The fallback completion sources, in registration order.
     */
    public static List<CompletionSource> completionFallbacks() {
        return Collections.unmodifiableList(COMPLETION_FALLBACKS);
    }

    /**
     * Adds a button or other widget to the toolbar of every open file. Actions appear in registration order, before
     * Delete or Override.
     */
    public static void toolbar(ToolbarAction action) {
        TOOLBAR.add(action);
    }

    /**
     * Every toolbar action, in registration order.
     */
    public static List<ToolbarAction> toolbarActions() {
        return Collections.unmodifiableList(TOOLBAR);
    }

    /**
     * Adds entries to a menu of the menu bar, such as {@code Tools}. They come before the menu's own entries, in
     * registration order.
     */
    public static void menu(String menuName, MenuContribution contribution) {
        MENUS.computeIfAbsent(menuName, name -> new ArrayList<>()).add(contribution);
    }

    /**
     * The contributions to the menu, in registration order. Never null.
     */
    public static List<MenuContribution> menuContributions(String menuName) {
        return Collections.unmodifiableList(MENUS.getOrDefault(menuName, List.of()));
    }

    /**
     * Adds a dockable panel to every Studio window. See {@link PanelEntry} for the arguments.
     */
    public static void panel(String id, String title, Function<StudioContext, Widget> factory, boolean openByDefault) {
        PANELS.add(new PanelEntry(id, title, factory, openByDefault));
    }

    /**
     * Every registered panel, in registration order.
     */
    public static List<PanelEntry> panels() {
        return Collections.unmodifiableList(PANELS);
    }

    /**
     * Shows files in categories starting with {@code categoryPrefix}, such as {@code prototypes}, with this theme icon in
     * the Project tree. The first matching prefix registered wins.
     */
    public static void fileIcon(String categoryPrefix, String icon) {
        FILE_ICONS.putIfAbsent(categoryPrefix, icon);
    }

    /**
     * The icon registered for the category, or null when no prefix matches.
     */
    public static String fileIconFor(String category) {
        for (Map.Entry<String, String> entry : FILE_ICONS.entrySet()) {
            if (category.startsWith(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }
}
