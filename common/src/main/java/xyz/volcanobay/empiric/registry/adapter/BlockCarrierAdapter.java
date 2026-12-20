package xyz.volcanobay.empiric.registry.adapter;

import xyz.volcanobay.empiric.api.move.BlockCarrier;
import xyz.volcanobay.empiric.core.registry.RegistrationAdapter;
import xyz.volcanobay.empiric.core.registry.RegistrationEntry;
import xyz.volcanobay.empiric.system.BlockMoveSystem;

import java.util.function.Supplier;

@SuppressWarnings("rawtypes")
public class BlockCarrierAdapter implements RegistrationAdapter<BlockCarrier> {

    @Override
    public String registry() {
        return "empiric:block_carrier";
    }

    @Override
    public Class<BlockCarrier> valueType() {
        return BlockCarrier.class;
    }

    @Override
    public void register(RegistrationEntry entry, Supplier<BlockCarrier> value) {
        BlockMoveSystem.register(entry.id(), value.get());
    }
}
