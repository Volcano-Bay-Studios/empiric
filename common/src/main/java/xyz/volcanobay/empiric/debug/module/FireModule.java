package xyz.volcanobay.empiric.debug.module;

import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.ui.annotation.Tooltip;
import xyz.volcanobay.empiric.debug.DebugBlocks;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.Locale;

public class FireModule extends DebugModule {

    public static final double HEAT_PER_OXYGEN = 4.07E5;
    public static final double PRODUCTS_PER_OXYGEN = 1 / 1.5;
    public static final double SOOT_PER_CARBON_DIOXIDE = 0.02;
    public static final double MAX_POWER = 1000;

    @Tooltip(value = "Power kW", edit = true, min = 0, max = MAX_POWER, step = 5)
    @Data(clientMutable = true)
    public double power = 20;
    @Tooltip(value = "Min O2 %", edit = true, min = 0, max = 25, step = 0.5)
    @Data(clientMutable = true)
    public double minOxygen = 15;
    @Data
    public double burnt;

    @Override
    public void tick() {
        boolean burning = burn();
        BlockState state = state();
        if (state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT) != burning) {
            level().setBlock(pos(), state.setValue(BlockStateProperties.LIT, burning), Block.UPDATE_ALL);
        }
    }

    private boolean burn() {
        Level level = level();
        OctPos air = DebugBlocks.faceOct(pos(), Direction.UP);
        Chemical oxygen = chemical("empiric:oxygen");
        Chemical carbonDioxide = chemical("empiric:carbon_dioxide");
        Chemical water = chemical("empiric:water");
        if (oxygen == null || carbonDioxide == null || water == null) {
            status = "Missing chemistry data";
            return false;
        }
        if (AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(air) == null) {
            status = "No air above";
            burnt = 0;
            return false;
        }
        double share = RoomFlowSystem.fraction(level, air, oxygen);
        if (power <= 0 || share * 100 < minOxygen) {
            status = String.format(Locale.ROOT, "Out, O2 %.1f%%", share * 100);
            burnt = 0;
            return false;
        }
        double wanted = power * 1000 * DebugBlocks.DT / HEAT_PER_OXYGEN;
        double taken = RoomFlowSystem.take(level, air, oxygen, wanted);
        if (taken <= 0) {
            status = "Out, no O2";
            burnt = 0;
            return false;
        }
        burnt = taken / wanted;
        double kelvin = RoomFlowSystem.kelvin(level, air);
        double products = taken * PRODUCTS_PER_OXYGEN;
        RoomFlowSystem.inject(level, air, carbonDioxide, products, kelvin);
        RoomFlowSystem.inject(level, air, water, products, kelvin);
        RoomFlowSystem.heat(level, air, power * 1000 * burnt * DebugBlocks.DT);
        addSoot(level, air, products * SOOT_PER_CARBON_DIOXIDE);
        status = String.format(Locale.ROOT, "Burning %.0f%%, O2 %.1f%%, %.0f C", burnt * 100, share * 100, kelvin - 273.15);
        return true;
    }

    private static void addSoot(Level level, OctPos air, double moles) {
        Chemical carbon = chemical("empiric:carbon");
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(air);
        if (carbon == null || room == null || room.getVolume().isReservoir()) {
            return;
        }
        room.getVolume().addChemical(carbon, moles, Volume.State.SOLID);
        room.markDirty();
    }

    @Override
    protected void clamp() {
        power = clamp(power, 0, MAX_POWER);
        minOxygen = clamp(minOxygen, 0, 100);
    }
}
