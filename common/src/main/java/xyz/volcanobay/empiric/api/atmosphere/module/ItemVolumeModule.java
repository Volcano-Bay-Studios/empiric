package xyz.volcanobay.empiric.api.atmosphere.module;

import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.VolumeHolder;
import xyz.volcanobay.empiric.api.atmosphere.volume.ItemVolume;
import xyz.volcanobay.empiric.api.attachment.ItemStackAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

public class ItemVolumeModule extends Module<ItemStackAttachment> implements VolumeHolder {

    @Data
    public ItemVolume volume = new ItemVolume();

    @Override
    public Volume simulatedVolume() {
        return volume;
    }
}
