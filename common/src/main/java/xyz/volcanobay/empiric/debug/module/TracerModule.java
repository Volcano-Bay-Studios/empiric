package xyz.volcanobay.empiric.debug.module;

import net.minecraft.core.Direction;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.ui.annotation.Tooltip;
import xyz.volcanobay.empiric.networking.packet.FlowFieldS2CPacket;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.FlowTracerSystem;

import java.util.Locale;

public class TracerModule extends DebugModule {

    public static final double MAX_INTERVAL = 20;
    public static final double MAX_TURBULENCE = 1;

    @Tooltip(value = "Ticks between tracers", edit = true, min = 1, max = MAX_INTERVAL, step = 1, order = 0)
    @Data(clientMutable = true)
    public double interval = 2;
    @Tooltip(value = "Turbulence", edit = true, min = 0, max = MAX_TURBULENCE, step = 0.05, order = 1)
    @Data(clientMutable = true)
    public double turbulence = 0.2;

    @Override
    public void tick() {
        if (!FlowSystem.FLOW.isEnabled()) {
            status = "Needs the flow system on";
            return;
        }
        Direction facing = facing();
        double x = pos().getX() + 0.5 + facing.getStepX() * 0.75;
        double y = pos().getY() + 0.5 + facing.getStepY() * 0.75;
        double z = pos().getZ() + 0.5 + facing.getStepZ() * 0.75;
        FlowTracerSystem.keep(level(), new FlowFieldS2CPacket.Source(pos(), x, y, z, (int) Math.round(interval), (float) turbulence));
        status = String.format(Locale.ROOT, "Releasing a tracer every %d ticks, facing %s", (int) Math.round(interval), facing.getName());
    }

    @Override
    protected void clamp() {
        interval = Math.round(clamp(interval, 1, MAX_INTERVAL));
        turbulence = clamp(turbulence, 0, MAX_TURBULENCE);
    }
}
