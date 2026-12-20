package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.core.data.schema.JsonCursor;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.ui.widget.Completion;

import java.util.ArrayList;
import java.util.List;

public final class JsonCompletion {

    private static final int MAX_DETAIL = 60;

    private JsonCompletion() {
    }

    /**
     * A completer for the JSON text of a document. It suggests the fields of the object at the cursor and the values the
     * schema allows, and it works while the text is unfinished.
     */
    public static Completion.Completer of(StudioView view, StudioDocument document) {
        return (text, cursor) -> {
            int end = Math.max(0, Math.min(cursor, text.length()));
            JsonCursor.Result at = JsonCursor.at(text, end);
            Schema schema = JsonCursor.schemaAt(document.schema(), at.path(), at.tags());
            if (schema == null) {
                return List.of();
            }
            if (at.key() && schema instanceof Schema.RefOr refOr) {
                schema = document.schema().resolve(refOr.inline());
            }
            int start = Completion.tokenStart(text, end);
            String token = text.substring(start, end);
            boolean quoted = start > 0 && text.charAt(start - 1) == '"';
            List<Completion.Suggestion> found = at.key() ? keys(view, text, end, schema, at.path(), token, quoted) : values(view, text, end, schema, at.path(), quoted);
            boolean closed = quoted && end < text.length() && text.charAt(end) == '"';
            return closed ? withoutClosingQuote(found) : found;
        };
    }

    private static List<Completion.Suggestion> withoutClosingQuote(List<Completion.Suggestion> found) {
        List<Completion.Suggestion> result = new ArrayList<>();
        for (Completion.Suggestion suggestion : found) {
            String insert = suggestion.insert();
            if (insert.endsWith("\": ")) {
                insert = insert.substring(0, insert.length() - 3);
            } else if (insert.endsWith("\"")) {
                insert = insert.substring(0, insert.length() - 1);
            }
            result.add(new Completion.Suggestion(suggestion.label(), insert, suggestion.detail(), suggestion.icon()));
        }
        return result;
    }

    private static List<Completion.Suggestion> keys(StudioView view, String text, int end, Schema schema, List<String> path, String token, boolean quoted) {
        if (schema instanceof Schema.Obj object) {
            List<String> present = JsonCursor.keysAround(text, end);
            List<Schema.Field> missing = new ArrayList<>();
            for (Schema.Field field : object.fields()) {
                if (!present.contains(field.id())) {
                    missing.add(field);
                }
            }
            return Completion.match(token, missing, Schema.Field::id, field -> new Completion.Suggestion(field.id(), key(field.id(), quoted), detail(field), null));
        }
        if (schema instanceof Schema.MapOf map) {
            Schema keySchema = map.key();
            if (keySchema instanceof Schema.Choice choice) {
                return Completion.match(token, choice.values(), value -> value, value -> new Completion.Suggestion(value, key(value, quoted), null, null));
            }
            if (keySchema instanceof Schema.Ref ref) {
                Completion.Completer completer = view.completer(path, ref);
                if (completer != null) {
                    return wrap(completer.complete(text, end), quoted, true);
                }
            }
        }
        return List.of();
    }

    private static List<Completion.Suggestion> values(StudioView view, String text, int end, Schema schema, List<String> path, boolean quoted) {
        if (schema instanceof Schema.Choice choice) {
            String token = text.substring(Completion.tokenStart(text, end), end);
            return Completion.match(token, choice.values(), value -> value, value -> new Completion.Suggestion(value, quote(value, quoted), null, null));
        }
        if (schema instanceof Schema.Bool) {
            String token = text.substring(Completion.tokenStart(text, end), end);
            return Completion.match(token, List.of("true", "false"), value -> value, Completion.Suggestion::of);
        }
        if (schema instanceof Schema.Ref || schema instanceof Schema.RefOr || schema instanceof Schema.Text) {
            Completion.Completer completer = view.completer(path, schema);
            if (completer != null) {
                return wrap(completer.complete(text, end), quoted, false);
            }
        }
        return List.of();
    }

    private static List<Completion.Suggestion> wrap(List<Completion.Suggestion> found, boolean quoted, boolean asKey) {
        List<Completion.Suggestion> result = new ArrayList<>();
        for (Completion.Suggestion suggestion : found) {
            String insert = asKey ? key(suggestion.insert(), quoted) : quote(suggestion.insert(), quoted);
            result.add(new Completion.Suggestion(suggestion.label(), insert, suggestion.detail(), suggestion.icon()));
        }
        return result;
    }

    private static String quote(String value, boolean quoted) {
        return (quoted ? "" : "\"") + value + "\"";
    }

    private static String key(String id, boolean quoted) {
        return quote(id, quoted) + ": ";
    }

    private static String detail(Schema.Field field) {
        String doc = field.doc();
        if (doc == null || doc.isEmpty()) {
            return kind(field.schema());
        }
        int stop = doc.indexOf('.');
        String first = stop > 0 ? doc.substring(0, stop) : doc;
        first = first.replace('\n', ' ').trim();
        return first.length() > MAX_DETAIL ? first.substring(0, MAX_DETAIL - 3) + "..." : first;
    }

    private static String kind(Schema schema) {
        return switch (schema) {
            case Schema.Obj object -> object.name().isEmpty() ? "object" : object.name();
            case Schema.ListOf list -> "list";
            case Schema.MapOf map -> "map";
            case Schema.Tuple tuple -> "tuple";
            case Schema.Variants variants -> "variant";
            case Schema.Choice choice -> "choice";
            case Schema.Ref ref -> ref.registry();
            case Schema.RefOr refOr -> refOr.registry();
            case Schema.Num num -> num.integer() ? "int" : "number";
            case Schema.Bool bool -> "bool";
            case Schema.Text text -> "text";
            case Schema.Nullable nullable -> kind(nullable.inner());
            case Schema.Named named -> named.name();
            case Schema.Raw raw -> "any";
        };
    }
}
