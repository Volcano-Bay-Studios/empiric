package xyz.volcanobay.empiric.registry.adapter;

import xyz.volcanobay.empiric.api.network.NetworkType;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.registry.RegistrationAdapter;
import xyz.volcanobay.empiric.core.registry.RegistrationEntry;
import xyz.volcanobay.empiric.system.NetworkSystem;

import java.util.function.Supplier;

@SuppressWarnings("rawtypes")
public class NetworkTypeAdapter implements RegistrationAdapter<NetworkType> {

    private final ModuleSystem modules;

    public NetworkTypeAdapter(ModuleSystem modules) {
        this.modules = modules;
    }

    @Override
    public String registry() {
        return "empiric:network_type";
    }

    @Override
    public Class<NetworkType> valueType() {
        return NetworkType.class;
    }

    @Override
    public String idOf(NetworkType value) {
        return value.id().toString();
    }

    @Override
    @SuppressWarnings("unchecked")
    public void register(RegistrationEntry entry, Supplier<NetworkType> value) {
        NetworkType type = value.get();
        if (!type.id().toString().equals(entry.id())) {
            throw new IllegalStateException(entry + " is registered as " + entry.id() + " but its network type is " + type.id());
        }
        NetworkSystem.register(modules, type);
    }
}
