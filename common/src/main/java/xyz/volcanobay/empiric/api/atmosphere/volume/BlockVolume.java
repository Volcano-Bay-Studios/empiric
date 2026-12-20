package xyz.volcanobay.empiric.api.atmosphere.volume;

import org.jetbrains.annotations.ApiStatus;
import xyz.volcanobay.empiric.api.atmosphere.Volume;

public class BlockVolume extends Volume {
    @ApiStatus.Internal
    public void updateVolume(double volume) {
        if (volume != this.volume) {
            this.volume = volume;
            changed();
        }
    }
}
