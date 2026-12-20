package xyz.volcanobay.empiric.debug.module;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.api.atmosphere.flow.JetSource;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.api.ui.tooltip.TooltipContent;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.ui.annotation.Tooltip;
import xyz.volcanobay.empiric.debug.DebugBlocks;
import xyz.volcanobay.empiric.debug.DebugScreen;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.JetSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.Locale;

public class JetModule extends DebugModule {

    public static final double MAX_SPEED = 3000;
    /**
     * Enough for a full-size rocket engine, about 650 kg/s of propellant.
     */
    public static final double MAX_RATE = 30000;

    @Tooltip(value = "Speed m/s", edit = true, min = 0, max = MAX_SPEED, step = 0.5, order = 0)
    @Data(clientMutable = true)
    public double speed = 5;
    @Tooltip(value = "Gas mol/s", edit = true, min = 0, max = MAX_RATE, step = 1, order = 1)
    @Data(clientMutable = true)
    public double rate;
    @Tooltip(value = "Gas C", edit = true, min = -200, max = 1500, step = 5, order = 2)
    @Data(clientMutable = true)
    public double temperature = 20;
    @Data(clientMutable = true)
    public String gas = "empiric:nitrogen";

    @Override
    public void tick() {
        Level level = level();
        Direction facing = facing();
        if (FlowSystem.JETS.isEnabled()) {
            jet(level, facing);
            return;
        }
        OctPos front = DebugBlocks.faceOct(pos(), facing);
        double forced = Math.min(speed, FanModule.MAX_SPEED);
        boolean blew = forced > 0 && RoomFlowSystem.blow(level, front, facing, forced);
        Chemical chemical = chemical(gas);
        if (rate > 0 && chemical != null) {
            RoomFlowSystem.inject(level, front, chemical, rate * DebugBlocks.DT, temperature + 273.15);
        }
        if (blew) {
            status = String.format(Locale.ROOT, "Blowing %s at %.1f m/s", facing.getName(), forced);
        } else {
            status = speed > 0 ? "Not blowing, needs flowing room air in front" : "Off";
        }
    }

    /**
     * Runs as a real jet of its gas, leaving its front face at its speed.
     */
    private void jet(Level level, Direction facing) {
        Chemical chemical = chemical(gas);
        if (chemical == null || rate <= 0 || speed <= 0) {
            status = "Jet off, needs a gas rate and a speed";
            return;
        }
        Vec3 direction = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Vec3 origin = Vec3.atCenterOf(pos()).add(direction.scale(0.5));
        JetSource source = JetSource.of(origin, direction, rate * chemical.getMolecularWeight() / 1000, chemical, temperature + 273.15, speed);
        JetSystem.Placement placement = JetSystem.emit(level, source);
        if (placement == null) {
            status = "Jet off on this side";
            return;
        }
        if (placement.hitDistance() <= 0) {
            status = "Jet blocked, its nozzle is against a solid block";
            return;
        }
        String target = Double.isInfinite(placement.hitDistance()) ? "into open space" : String.format(Locale.ROOT, "at a wall %.1f blocks away", placement.hitDistance());
        status = String.format(Locale.ROOT, "Jet of %.2f N blowing %s %s", source.thrust(), facing.getName(), target);
    }

    @Override
    public void tooltip(TooltipContent content, Player viewer) {
        content.row("Gas", DebugScreen.gasChooser(this, "gas"));
        super.tooltip(content, viewer);
    }

    @Override
    protected void clamp() {
        speed = clamp(speed, 0, MAX_SPEED);
        rate = clamp(rate, 0, MAX_RATE);
        temperature = clamp(temperature, -273, 5000);
    }
}
