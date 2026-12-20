package xyz.volcanobay.empiric.api.prototype;

import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * Checks of a prototype's modules that need more than reading each module's data, such as compiling a graph. Prototype
 * checks, and so Studio, run every registered check.
 */
public final class ModuleChecks {

    private record Check(String moduleId, BiConsumer<DataNode, List<String>> check) {
    }

    private static final List<Check> CHECKS = new CopyOnWriteArrayList<>();

    private ModuleChecks() {
    }

    /**
     * Adds a check of a module. It runs only when a prototype has the module, gets the module's own data and adds a
     * line to the list for each problem. Each line is reported under {@code modules.<moduleId>.}. Call it during mod
     * setup.
     */
    public static void register(String moduleId, BiConsumer<DataNode, List<String>> check) {
        CHECKS.add(new Check(moduleId, check));
    }

    /**
     * Runs every registered check on a prototype's {@code modules} object.
     *
     * @return The problem lines in registration order, each starting with its module's id
     */
    public static List<String> run(DataNode modules) {
        List<String> lines = new ArrayList<>();
        if (modules == null || !modules.isObject()) {
            return lines;
        }
        for (Check check : CHECKS) {
            DataNode node = modules.get(check.moduleId());
            if (node == null || node.isNull()) {
                continue;
            }
            List<String> found = new ArrayList<>();
            check.check().accept(node, found);
            for (String line : found) {
                lines.add(check.moduleId() + "." + line);
            }
        }
        return lines;
    }
}
