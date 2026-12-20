package xyz.volcanobay.empiric.api.atmosphere;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.module.BloodstreamModule;
import xyz.volcanobay.empiric.api.atmosphere.module.ItemVolumeModule;
import xyz.volcanobay.empiric.api.atmosphere.module.VolumeNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.BloodstreamVolume;
import xyz.volcanobay.empiric.api.atmosphere.volume.ItemVolume;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.system.AtmosphereSystem;

public class VolumeHelper {
    public static @Nullable BloodstreamVolume getBloodstreamVolume(LivingEntity entity) {
        BloodstreamModule module = AtmosphereSystem.BLOODSTREAM.get(entity);
        return module == null ? null : module.getVolume();
    }

    public static @Nullable ItemVolume getItemVolume(ItemStack stack) {
        if (stack.isEmpty() || !AtmosphereSystem.ITEM_VOLUME.isEnabled()) {
            return null;
        }
        ItemVolumeModule module = AtmosphereSystem.ITEM_VOLUME.get(stack);
        return module == null ? null : module.volume;
    }

    public static void setItemVolume(ItemStack stack, ItemVolume volume) {
        AtmosphereSystem.ITEM_VOLUME.modify(stack, module -> module.volume = volume);
    }

    public static @Nullable Volume getVolumeSoft(Level level, OctPos pos) {
        VolumeNetwork volumeNetwork = AtmosphereSystem.VOLUME.get(level).getNetwork(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (volumeNetwork != null) {
            return volumeNetwork.getVolume();
        }
        AtmosphereNetwork atmosphereNetwork = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (atmosphereNetwork != null) {
            return atmosphereNetwork.getVolume();
        }
        return null;
    }

}
