package xyz.volcanobay.empiric.api.data;

import xyz.volcanobay.empiric.core.data.DataBuffer;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.DataException;
import xyz.volcanobay.empiric.core.data.Spec;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.schema.SchemaContext;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.data.value.ValueSpecs;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Reads and writes the extension data of one {@link Extensions} registry as an object. Register it for the class that
 * holds the data of that registry, so fields of that class are read through it.
 */
public final class ExtensionDataSpec<T extends ExtensionData> implements Spec<T> {

    private final String name;
    private final Extensions registry;
    private final Function<DataNode, T> factory;

    /**
     * @param name     The name Studio shows for the object
     * @param registry The extension keys it holds
     * @param factory  Makes the value from the object
     */
    public ExtensionDataSpec(String name, Extensions registry, Function<DataNode, T> factory) {
        this.name = name;
        this.registry = registry;
        this.factory = factory;
    }

    @Override
    public void write(DataBuffer buffer, T value, DataContext context) {
        DataNode node = value.node();
        if (buffer.structured()) {
            buffer.putNode(node);
        } else {
            ValueSpecs.DATA_OBJECT.write(buffer, DataObject.of(node), context);
        }
    }

    @Override
    public T read(DataBuffer buffer, DataContext context) {
        DataNode node = buffer.structured() ? buffer.takeNode() : ValueSpecs.DATA_OBJECT.read(buffer, context).node();
        if (node == null || node.isNull()) {
            return factory.apply(DataNode.object());
        }
        if (!node.isObject()) {
            throw new DataException("Expected an object of extension keys but found " + node);
        }
        List<String> problems = context.get(DataContext.PROBLEMS);
        if (problems != null) {
            for (Map.Entry<String, DataNode> entry : node.entries().entrySet()) {
                Class<?> type = registry.type(entry.getKey());
                if (type == null || entry.getValue().isNull()) {
                    continue;
                }
                List<String> local = new ArrayList<>();
                registry.read(type, entry.getValue(), local);
                for (String line : local) {
                    problems.add(entry.getKey() + (line.startsWith(":") ? "" : ".") + line);
                }
            }
        }
        return factory.apply(node);
    }

    @Override
    public Schema describe(SchemaContext context) {
        List<Schema.Field> fields = new ArrayList<>();
        for (Map.Entry<String, Class<?>> extension : registry.all().entrySet()) {
            Schema schema;
            try {
                schema = context.describe(registry.spec(extension.getValue()));
            } catch (RuntimeException e) {
                schema = Schema.RAW;
            }
            fields.add(new Schema.Field(extension.getKey(), schema));
        }
        return new Schema.Obj(name, "Data for mods, under the keys they register", fields, Schema.RAW, null);
    }
}
