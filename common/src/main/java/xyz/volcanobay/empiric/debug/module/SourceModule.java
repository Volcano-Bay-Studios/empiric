package xyz.volcanobay.empiric.debug.module;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.atmosphere.module.VolumeNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.api.ui.tooltip.TooltipContent;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.ui.annotation.Tooltip;
import xyz.volcanobay.empiric.debug.DebugBlocks;
import xyz.volcanobay.empiric.debug.DebugScreen;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SourceModule extends DebugModule {

    public static final double MAX_RATE = 100;

    @Tooltip(value = "Rate mol/s", edit = true, min = 0, max = MAX_RATE, step = 0.5, order = 0)
    @Data(clientMutable = true)
    public double rate = 1;
    @Tooltip(value = "Gas C", edit = true, min = -200, max = 1500, step = 5, order = 1)
    @Data(clientMutable = true)
    public double temperature = 20;
    @Data(clientMutable = true)
    public String gas = "empiric:carbon_dioxide";

    @Override
    public void tick() {
        Chemical chemical = chemical(gas);
        if (chemical == null) {
            status = "Unknown gas " + gas;
            return;
        }
        if (rate <= 0) {
            status = "Off";
            return;
        }
        Level level = level();
        List<OctPos> rooms = new ArrayList<>();
        List<VolumeNetwork> pipes = new ArrayList<>();
        for (Direction direction : Direction.values()) {
            OctPos oct = DebugBlocks.faceOct(pos(), direction);
            VolumeNetwork pipe = AtmosphereSystem.VOLUME.get(level).getNetwork(oct);
            if (pipe != null) {
                if (!pipes.contains(pipe)) {
                    pipes.add(pipe);
                }
            } else if (AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(oct) != null) {
                rooms.add(oct);
            }
        }
        int outlets = rooms.size() + pipes.size();
        if (outlets == 0) {
            status = "Nowhere to put gas";
            return;
        }
        double kelvin = temperature + 273.15;
        double moles = rate * DebugBlocks.DT / outlets;
        for (OctPos oct : rooms) {
            RoomFlowSystem.inject(level, oct, chemical, moles, kelvin);
        }
        for (VolumeNetwork pipe : pipes) {
            DebugBlocks.addGas(pipe.getVolume(), chemical, moles, kelvin);
            pipe.markDirty();
        }
        status = String.format(Locale.ROOT, "%.2f mol/s %s through %d open faces, %d pipes", rate, DebugBlocks.gasName(gas), rooms.size(), pipes.size());
    }

    @Override
    public void tooltip(TooltipContent content, Player viewer) {
        content.row("Gas", DebugScreen.gasChooser(this, "gas"));
        super.tooltip(content, viewer);
    }

    @Override
    protected void clamp() {
        rate = clamp(rate, 0, MAX_RATE);
        temperature = clamp(temperature, -273, 5000);
    }
}
