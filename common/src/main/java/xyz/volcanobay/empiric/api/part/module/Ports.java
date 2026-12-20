package xyz.volcanobay.empiric.api.part.module;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * The ports a part has, where wires and pipes attach.
 */
public class Ports extends Module<TypeAttachment> {

    @Data
    public List<PortSpec> ports = new ArrayList<>();

    public static Ports of(PortSpec... specs) {
        Ports ports = new Ports();
        ports.ports = new ArrayList<>(List.of(specs));
        return ports;
    }

    public @Nullable PortSpec get(String id) {
        for (PortSpec spec : ports) {
            if (spec.id.equals(id)) {
                return spec;
            }
        }
        return null;
    }
}
