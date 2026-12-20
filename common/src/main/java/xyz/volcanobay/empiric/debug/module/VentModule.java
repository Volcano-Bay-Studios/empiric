package xyz.volcanobay.empiric.debug.module;

import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.Opening;
import xyz.volcanobay.empiric.api.atmosphere.module.VolumeNetwork;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.ui.annotation.Tooltip;
import xyz.volcanobay.empiric.debug.DebugBlocks;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.Locale;

public class VentModule extends DebugModule {

    public static final double MAX_AREA = 1;
    public static final double MAX_FAN = 5000;

    @Tooltip(value = "Area m²", edit = true, min = 0, max = MAX_AREA, step = 0.05)
    @Data(clientMutable = true)
    public double area = 1;
    @Tooltip(value = "Discharge", edit = true, min = 0.1, max = 1, step = 0.05)
    @Data(clientMutable = true)
    public double discharge = 0.7;
    @Tooltip(value = "Fan Pa", edit = true, min = -MAX_FAN, max = MAX_FAN, step = 50)
    @Data(clientMutable = true)
    public double fan = 0;

    @Override
    public void tick() {
        Level level = level();
        VolumeNetwork pipe = AtmosphereSystem.VOLUME.get(level).getNetwork(new OctPos(pos(), 0));
        if (pipe == null) {
            status = "Not part of a pipe network";
            return;
        }
        Direction facing = facing();
        OctPos front = DebugBlocks.faceOct(pos(), facing);
        if (AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(front) == null) {
            status = "No air in front";
            return;
        }
        Volume volume = pipe.getVolume();
        if (volume.getTemperature() <= 0) {
            double kelvin = RoomFlowSystem.kelvin(level, front);
            volume.setTemperature(kelvin > 0 ? kelvin : DebugBlocks.ROOM_KELVIN);
        }
        double moved = -RoomFlowSystem.open(level, front, facing.getOpposite(), new Opening(area, discharge, -fan, Opening.volume(volume)));
        if (moved != 0) {
            pipe.markDirty();
        }
        status = String.format(Locale.ROOT, "Pipe %.1f kPa, %+.3f mol/s out", volume.getGasPressure() / 1000, moved / DebugBlocks.DT);
    }

    @Override
    protected void clamp() {
        area = clamp(area, 0, MAX_AREA);
        discharge = clamp(discharge, 0.1, 1);
        fan = clamp(fan, -MAX_FAN, MAX_FAN);
    }
}
