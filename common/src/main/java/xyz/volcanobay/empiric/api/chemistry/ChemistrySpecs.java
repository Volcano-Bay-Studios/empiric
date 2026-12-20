package xyz.volcanobay.empiric.api.chemistry;

import xyz.volcanobay.empiric.core.data.Spec;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.spec.SimpleSpec;
import xyz.volcanobay.empiric.core.registry.Register;

public final class ChemistrySpecs {

    @Register
    public static final Spec<Chemical> CHEMICAL = SimpleSpec.of((buffer, chemical) -> buffer.putString(chemical.getName()), buffer -> {
        String name = buffer.takeString();
        Chemical chemical = ChemicalRegistry.getChemical(name);
        return chemical != null ? chemical : Chemical.unknown(name);
    }).describedAs(new Schema.Text("chemical"));

    private ChemistrySpecs() {
    }

}
