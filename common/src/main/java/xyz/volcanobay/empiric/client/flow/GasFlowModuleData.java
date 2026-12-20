package xyz.volcanobay.empiric.client.flow;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foundry.veil.api.quasar.data.module.ModuleType;
import foundry.veil.api.quasar.data.module.ParticleModuleData;
import foundry.veil.api.quasar.particle.ParticleModuleSet;
import net.minecraft.resources.ResourceLocation;
import xyz.volcanobay.empiric.Empiric;

import java.util.function.Supplier;

/**
 * A Quasar module, {@code "module": "empiric:gas_flow"}, that carries particles with the gas flow the server sends for
 * flow tracers, with random eddies on top. Particles stop at walls without vanilla collision and are removed after
 * {@code fade_ticks} outside the flow. Leave out collision modules, since those freeze a particle on its first hit.
 *
 * <p>Every field is optional. They are {@code response} (seconds to pick up a change in the wind), {@code turbulence} (eddy speed
 * as a fraction of the wind speed), {@code turbulence_time} (seconds an eddy lasts), {@code fade_ticks}, {@code trail} (draw a flow trail through the
 * tracer overlay, off by default) and {@code speed_color} (colour that trail by speed rather than white).
 */
public record GasFlowModuleData(double response, double turbulence, double turbulenceTime, int fadeTicks, boolean trail,
                                boolean speedColor) implements ParticleModuleData {

    public static final MapCodec<GasFlowModuleData> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("response", FlowTracer.Settings.DEFAULT.response()).forGetter(GasFlowModuleData::response),
            Codec.DOUBLE.optionalFieldOf("turbulence", FlowTracer.Settings.DEFAULT.turbulence()).forGetter(GasFlowModuleData::turbulence),
            Codec.DOUBLE.optionalFieldOf("turbulence_time", FlowTracer.Settings.DEFAULT.turbulenceTime()).forGetter(GasFlowModuleData::turbulenceTime),
            Codec.INT.optionalFieldOf("fade_ticks", FlowTracer.Settings.DEFAULT.fadeTicks()).forGetter(GasFlowModuleData::fadeTicks),
            Codec.BOOL.optionalFieldOf("trail", false).forGetter(GasFlowModuleData::trail),
            Codec.BOOL.optionalFieldOf("speed_color", false).forGetter(GasFlowModuleData::speedColor)
    ).apply(instance, GasFlowModuleData::new));

    /**
     * The id in {@code veil:quasar/module_type}. Quasar's registries only exist on the client, so the loaders register it from client setup.
     */
    public static final ResourceLocation ID = Empiric.id("gas_flow");
    public static final ModuleType<GasFlowModuleData> TYPE = new ModuleType<>() {
        @Override
        public MapCodec<GasFlowModuleData> codec() {
            return CODEC;
        }

        @Override
        public Supplier<GasFlowModuleData> defaultValue() {
            return GasFlowModuleData::standard;
        }
    };

    public static GasFlowModuleData standard() {
        FlowTracer.Settings settings = FlowTracer.Settings.DEFAULT;
        return new GasFlowModuleData(settings.response(), settings.turbulence(), settings.turbulenceTime(), settings.fadeTicks(), false, false);
    }

    public FlowTracer.Settings settings() {
        return new FlowTracer.Settings(Math.max(0.01, response), Math.max(0, turbulence), Math.max(0.01, turbulenceTime), Math.max(1, fadeTicks));
    }

    @Override
    public void addModules(ParticleModuleSet.Builder builder) {
        builder.addModule(new GasFlowModule(settings(), trail, speedColor));
    }

    @Override
    public ModuleType<?> getType() {
        return TYPE;
    }
}
