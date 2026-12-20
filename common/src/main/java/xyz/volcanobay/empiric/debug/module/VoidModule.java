package xyz.volcanobay.empiric.debug.module;

import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.Opening;
import xyz.volcanobay.empiric.api.atmosphere.module.VolumeNetwork;
import xyz.volcanobay.empiric.api.chemistry.ChemicalComponent;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.ui.annotation.Tooltip;
import xyz.volcanobay.empiric.debug.DebugBlocks;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class VoidModule extends DebugModule {

    @Tooltip(value = "Area m² per side", edit = true, min = 0, max = 1, step = 0.05)
    @Data(clientMutable = true)
    public double strength = 1;

    @Override
    public void tick() {
        if (strength <= 0) {
            status = "Off";
            return;
        }
        Level level = level();
        double removed = 0;
        List<VolumeNetwork> pipes = new ArrayList<>();
        for (Direction direction : Direction.values()) {
            OctPos oct = DebugBlocks.faceOct(pos(), direction);
            VolumeNetwork pipe = AtmosphereSystem.VOLUME.get(level).getNetwork(oct);
            if (pipe != null) {
                if (!pipes.contains(pipe)) {
                    pipes.add(pipe);
                    removed += empty(pipe.getVolume(), strength * 0.5);
                    pipe.markDirty();
                }
            } else {
                removed += RoomFlowSystem.open(level, oct, direction.getOpposite(), new Opening(strength, 1, 0, Opening.vacuum()));
            }
        }
        status = String.format(Locale.ROOT, "Removing %.2f mol/s", removed / DebugBlocks.DT);
    }

    private static double empty(Volume volume, double share) {
        double total = 0;
        for (ChemicalComponent component : new ArrayList<>(volume.getChemicalComponentsList().values())) {
            double moles = component.getAmount(Volume.State.GAS) * share;
            if (moles > 0) {
                volume.addChemical(component.chemical, -moles, Volume.State.GAS);
                total += moles;
            }
        }
        return total;
    }

    @Override
    protected void clamp() {
        strength = clamp(strength, 0, 1);
    }
}
