package xyz.volcanobay.empiric.api.part;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Interactions that apply to every placed part, such as tools. A use goes to them and to the {@code ThingEvents.Used}
 * handlers of the part's modules in one priority order. Interactions above 0 run before the modules and the rest run
 * after, higher first.
 */
public final class PartInteractions {

    private record Entry(int priority, PartInteraction interaction) {
    }

    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static volatile List<PartInteraction> sorted = List.of();
    private static volatile List<PartInteraction> before = List.of();
    private static volatile List<PartInteraction> after = List.of();

    private PartInteractions() {
    }

    /**
     * @param priority Higher goes first. Above 0 runs before the part's own modules
     */
    public static synchronized void register(int priority, PartInteraction interaction) {
        ENTRIES.add(new Entry(priority, interaction));
        List<Entry> entries = new ArrayList<>(ENTRIES);
        entries.sort(Comparator.comparingInt(Entry::priority).reversed());
        sorted = entries.stream().map(Entry::interaction).toList();
        before = entries.stream().filter(entry -> entry.priority() > 0).map(Entry::interaction).toList();
        after = entries.stream().filter(entry -> entry.priority() <= 0).map(Entry::interaction).toList();
    }

    public static List<PartInteraction> all() {
        return sorted;
    }

    /**
     * @return The interactions that run before the part's modules, highest first
     */
    public static List<PartInteraction> beforeModules() {
        return before;
    }

    /**
     * @return The interactions that run after the part's modules, highest first
     */
    public static List<PartInteraction> afterModules() {
        return after;
    }
}
