package xyz.volcanobay.empiric.api.studio.preview;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.layout.ClassLayout;
import xyz.volcanobay.empiric.core.data.layout.ComponentLayout;
import xyz.volcanobay.empiric.core.data.layout.FieldLayout;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.module.ModuleType;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Finds the {@link Gizmo}s in a prototype, as the items Studio's Preview shows. It looks at the data of each module the
 * prototype gives, down through nested objects and lists a few levels deep. A gizmo the prototype doesn't set is read
 * from the module's defaults, so it can still be shown and edited. The elements of a list are only
 * read from the prototype itself.
 */
public final class GizmoScan {

    private static final int MAX_DEPTH = 3;
    private static final Map<Class<?>, Shape> SHAPES = new ConcurrentHashMap<>();
    private static final Map<ModuleType<?, ?>, DataNode> MODULE_DEFAULTS = new ConcurrentHashMap<>();

    private record Member(String key, String name, Class<?> type, Type generic, @Nullable Gizmo gizmo) {
    }

    private record Shape(List<Member> members, @Nullable Gizmo gizmo) {
    }

    private GizmoScan() {
    }

    /**
     * The items of every gizmo in the prototype.
     *
     * @param prototype the prototype as the game sees it, with its parents applied
     */
    public static List<PreviewItem> scan(DataNode prototype) {
        List<PreviewItem> items = new ArrayList<>();
        scan(prototype, items::add);
        return items;
    }

    /**
     * Gives the items of every gizmo in the prototype to the consumer. Modules that are null in the prototype are
     * removed, so they have none.
     */
    public static void scan(DataNode prototype, Consumer<PreviewItem> out) {
        if (prototype == null || !prototype.isObject()) {
            return;
        }
        DataNode modules = prototype.get("modules");
        if (modules != null && modules.isObject()) {
            for (Map.Entry<String, DataNode> entry : modules.entries().entrySet()) {
                ModuleType<?, ?> type = EmpiricCore.modules().type(entry.getKey());
                if (type == null || !entry.getValue().isObject()) {
                    continue;
                }
                scanMembers(type.spec().layout().type(), entry.getValue(), moduleDefaults(type), List.of("modules", entry.getKey()), entry.getKey(), 0, out);
            }
        }
    }

    private static void scanMembers(Class<?> type, @Nullable DataNode node, @Nullable DataNode defaults, List<String> path, String owner, int depth, Consumer<PreviewItem> out) {
        for (Member member : shape(type).members()) {
            DataNode value = child(node, member.key());
            DataNode fallback = child(defaults, member.key());
            boolean list = Collection.class.isAssignableFrom(member.type());
            Class<?> element = list ? elementOf(member) : member.type();
            Gizmo gizmo = member.gizmo() != null ? member.gizmo() : shape(element).gizmo();
            List<String> at = append(path, member.key());
            if (gizmo != null) {
                GizmoKind kind = GizmoKinds.get(gizmo.value());
                if (kind == null) {
                    continue;
                }
                String label = gizmo.label().isEmpty() ? member.name() : gizmo.label();
                int color = gizmo.color() == 0 ? kind.defaultColor() : opaque(gizmo.color());
                if (list) {
                    for (int i = 0; value != null && value.isArray() && i < value.elements().size(); i++) {
                        emit(kind, append(at, String.valueOf(i)), label + " " + (i + 1) + " (" + owner + ")", value.elements().get(i), color, out);
                    }
                } else {
                    emit(kind, at, label + " (" + owner + ")", merge(value, fallback), color, out);
                }
            } else if (depth < MAX_DEPTH) {
                if (list) {
                    for (int i = 0; value != null && value.isArray() && i < value.elements().size(); i++) {
                        scanMembers(element, value.elements().get(i), null, append(at, String.valueOf(i)), owner, depth + 1, out);
                    }
                } else {
                    scanMembers(element, value, fallback, at, owner, depth + 1, out);
                }
            }
        }
    }

    private static void emit(GizmoKind kind, List<String> path, String name, @Nullable DataNode value, int color, Consumer<PreviewItem> out) {
        PreviewItem item = kind.item(path, name, value, color);
        if (item != null) {
            out.accept(item);
        }
    }

    private static @Nullable DataNode child(@Nullable DataNode node, String key) {
        DataNode child = node != null && node.isObject() ? node.get(key) : null;
        return child == null || child.isNull() ? null : child;
    }

    private static @Nullable DataNode merge(@Nullable DataNode value, @Nullable DataNode fallback) {
        if (value == null) {
            return fallback;
        }
        if (fallback == null || !value.isObject() || !fallback.isObject()) {
            return value;
        }
        DataNode merged = value.copy();
        for (Map.Entry<String, DataNode> entry : fallback.entries().entrySet()) {
            if (merged.get(entry.getKey()) == null) {
                merged.put(entry.getKey(), entry.getValue());
            }
        }
        return merged;
    }

    private static List<String> append(List<String> path, String key) {
        List<String> at = new ArrayList<>(path);
        at.add(key);
        return at;
    }

    private static int opaque(int color) {
        return (color >>> 24) == 0 ? color | 0xFF000000 : color;
    }

    private static Class<?> elementOf(Member member) {
        if (member.generic() instanceof ParameterizedType parameterized && parameterized.getActualTypeArguments().length == 1 && parameterized.getActualTypeArguments()[0] instanceof Class<?> element) {
            return element;
        }
        return Object.class;
    }

    private static Shape shape(Class<?> type) {
        return SHAPES.computeIfAbsent(type, GizmoScan::findShape);
    }

    private static Shape findShape(Class<?> type) {
        ClassLayout layout;
        try {
            layout = EmpiricCore.specs().layout(type);
        } catch (RuntimeException e) {
            return new Shape(List.of(), null);
        }
        List<Member> found = new ArrayList<>();
        for (FieldLayout field : layout.fields()) {
            found.add(new Member(field.id(), field.name(), field.type(), field.genericType(), field.annotation(Gizmo.class)));
        }
        for (ComponentLayout component : layout.components()) {
            found.add(new Member(component.id(), component.name(), component.type(), component.genericType(), component.annotation(Gizmo.class)));
        }
        return new Shape(List.copyOf(found), layout.annotation(Gizmo.class));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static @Nullable DataNode moduleDefaults(ModuleType<?, ?> type) {
        DataNode defaults = MODULE_DEFAULTS.computeIfAbsent(type, key -> {
            try {
                return ((ModuleType) key).toNode(key.newDetached(), EmpiricCore.specs().context(Encoding.KEYED));
            } catch (RuntimeException e) {
                return DataNode.NULL;
            }
        });
        return defaults.isNull() ? null : defaults;
    }
}
