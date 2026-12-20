package xyz.volcanobay.empiric.debug.module;

import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.atmosphere.flow.Opening;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.ui.annotation.Tooltip;
import xyz.volcanobay.empiric.debug.DebugBlocks;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.Locale;

public class FanModule extends DebugModule {

    public static final double MAX_AREA = 1;
    public static final double MAX_FAN = 5000;
    public static final double MAX_SPEED = 100;

    @Tooltip(value = "Fan Pa", edit = true, min = 0, max = MAX_FAN, step = 50, order = 0)
    @Data(clientMutable = true)
    public double fanPa = 300;
    @Tooltip(value = "Area m²", edit = true, min = 0, max = MAX_AREA, step = 0.05, order = 1)
    @Data(clientMutable = true)
    public double area = 0.25;
    @Tooltip(value = "Discharge", edit = true, min = 0.1, max = 1, step = 0.05, order = 2)
    @Data(clientMutable = true)
    public double discharge = 0.6;
    @Tooltip(value = "Speed m/s", edit = true, min = 0, max = MAX_SPEED, step = 0.5, order = 3)
    @Data(clientMutable = true)
    public double speed = 5;

    @Override
    public void tick() {
        Level level = level();
        Direction facing = facing();
        OctPos back = DebugBlocks.faceOct(pos(), facing.getOpposite());
        OctPos front = DebugBlocks.faceOct(pos(), facing);
        AtmosphereNetwork backRoom = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(back);
        AtmosphereNetwork frontRoom = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(front);
        if (backRoom == null || frontRoom == null) {
            status = "Needs air on both sides";
            return;
        }
        double moved = 0;
        if (fanPa > 0 && area > 0) {
            moved = RoomFlowSystem.open(level, back, facing, new Opening(area, discharge, fanPa, Opening.at(front)));
        }
        boolean blew = speed > 0 && RoomFlowSystem.blow(level, front, facing, speed);
        if (moved != 0) {
            status = String.format(Locale.ROOT, "Moving %.3f mol/s %s", moved / DebugBlocks.DT, facing.getName());
        } else if (blew) {
            status = String.format(Locale.ROOT, "Blowing %s at %.1f m/s", facing.getName(), speed);
        } else {
            status = speed > 0 ? "Not blowing, needs flowing room air" : "Off";
        }
    }

    @Override
    protected void clamp() {
        fanPa = clamp(fanPa, 0, MAX_FAN);
        area = clamp(area, 0, MAX_AREA);
        discharge = clamp(discharge, 0.1, 1);
        speed = clamp(speed, 0, MAX_SPEED);
    }
}
