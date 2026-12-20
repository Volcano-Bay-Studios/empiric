package xyz.volcanobay.empiric.data;

import xyz.volcanobay.empiric.api.data.IdOrTag;
import xyz.volcanobay.empiric.core.data.*;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.schema.SchemaContext;
import xyz.volcanobay.empiric.core.registry.Register;

public final class IdSpecs {

    @Register
    public static final Spec<IdOrTag<?>> ID_OR_TAG = new IdOrTagSpec();

    private IdSpecs() {
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void register(SpecRegistry registry) {
        registry.register((Class) IdOrTag.class, ID_OR_TAG);
    }

    private static IdOrTag<Object> parse(String text) {
        IdOrTag<Object> parsed = IdOrTag.tryParse(text);
        if (parsed == null) {
            throw new DataException("\"" + text + "\" is not a valid id or #tag");
        }
        return parsed;
    }

    private static final class IdOrTagSpec implements Spec<IdOrTag<?>> {

        @Override
        public Schema describe(SchemaContext context) {
            return new Schema.Text("id_or_tag");
        }

        @Override
        public void write(DataBuffer buffer, IdOrTag<?> value, DataContext context) {
            buffer.putString(value.toString());
        }

        @Override
        public IdOrTag<?> read(DataBuffer buffer, DataContext context) {
            return parse(buffer.takeString());
        }
    }
}
