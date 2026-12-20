package xyz.volcanobay.empiric.debug;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.annotation.Flex;
import xyz.volcanobay.empiric.core.ui.annotation.Padding;
import xyz.volcanobay.empiric.core.ui.annotation.Place;
import xyz.volcanobay.empiric.core.ui.annotation.Size;
import xyz.volcanobay.empiric.core.ui.bind.UiBinder;
import xyz.volcanobay.empiric.core.ui.layout.*;
import xyz.volcanobay.empiric.core.ui.widget.*;
import xyz.volcanobay.empiric.debug.module.*;

@Place(Anchor.CENTER)
@Size(width = 240)
@Flex(value = Direction.COLUMN, gap = 4, align = Align.STRETCH)
@Padding(8)
public class DebugScreen extends Panel {

    private final Module<?> module;
    private final Widget form;

    public DebugScreen(Module<?> module, String title) {
        this.module = module;
        add(new Label(title).shadow(true));
        form = add(new Widget().layout(new FormLayout(6, 3)));
    }

    public static DebugScreen fire(FireModule module) {
        return new DebugScreen(module, "Debug fire")
                .number("Power kW", "power", 0, FireModule.MAX_POWER, 5)
                .number("Min O2 %", "minOxygen", 0, 100, 0.5)
                .status();
    }

    public static DebugScreen jet(JetModule module) {
        return new DebugScreen(module, "Debug jet")
                .slider("Speed m/s", "speed", 0, JetModule.MAX_SPEED, 0.5)
                .number("Speed m/s", "speed", 0, JetModule.MAX_SPEED, 0.5)
                .gas("gas")
                .number("Gas mol/s", "rate", 0, JetModule.MAX_RATE, 1)
                .number("Gas C", "temperature", -273, 5000, 5)
                .status();
    }

    public static DebugScreen fan(FanModule module) {
        return new DebugScreen(module, "Debug fan")
                .slider("Fan Pa", "fanPa", 0, FanModule.MAX_FAN, 50)
                .number("Fan Pa", "fanPa", 0, FanModule.MAX_FAN, 50)
                .slider("Area m²", "area", 0, FanModule.MAX_AREA, 0.05)
                .number("Area m²", "area", 0, FanModule.MAX_AREA, 0.05)
                .slider("Discharge", "discharge", 0.1, 1, 0.05)
                .slider("Speed m/s", "speed", 0, FanModule.MAX_SPEED, 0.5)
                .number("Speed m/s", "speed", 0, FanModule.MAX_SPEED, 0.5)
                .status();
    }

    public static DebugScreen tracer(TracerModule module) {
        return new DebugScreen(module, "Debug flow tracer")
                .slider("Ticks between", "interval", 1, TracerModule.MAX_INTERVAL, 1)
                .slider("Turbulence", "turbulence", 0, TracerModule.MAX_TURBULENCE, 0.05)
                .status();
    }

    public static DebugScreen source(SourceModule module) {
        return new DebugScreen(module, "Debug gas source")
                .gas("gas")
                .slider("Rate mol/s", "rate", 0, SourceModule.MAX_RATE, 0.5)
                .number("Rate mol/s", "rate", 0, SourceModule.MAX_RATE, 0.1)
                .number("Gas C", "temperature", -273, 5000, 5)
                .status();
    }

    public static DebugScreen drain(VoidModule module) {
        return new DebugScreen(module, "Debug gas void")
                .slider("Area m² per side", "strength", 0, 1, 0.05)
                .status();
    }

    public static DebugScreen vent(VentModule module) {
        return new DebugScreen(module, "Debug vent")
                .slider("Area m²", "area", 0, VentModule.MAX_AREA, 0.05)
                .slider("Discharge", "discharge", 0.1, 1, 0.05)
                .number("Fan Pa", "fan", -VentModule.MAX_FAN, VentModule.MAX_FAN, 50)
                .status();
    }

    public static Dropdown<String> gasChooser(Module<?> module, String field) {
        Dropdown<String> chooser = new Dropdown<>(String.class, DebugBlocks.gases()).labels(DebugBlocks::gasName);
        chooser.bind(UiBinder.property(module, field, String.class, "debug gas chooser"));
        return chooser;
    }

    private DebugScreen row(String label, Widget widget) {
        form.add(new Label(label).textColor("text_dim"));
        form.add(widget);
        return this;
    }

    private DebugScreen number(String label, String field, double min, double max, double step) {
        NumberField number = new NumberField().range(min, max).step(step);
        number.bind(UiBinder.property(module, field, Double.class, "debug " + field));
        return row(label, number.width(Length.FILL));
    }

    private DebugScreen slider(String label, String field, double min, double max, double step) {
        Slider slider = new Slider(min, max, step);
        slider.bind(UiBinder.property(module, field, Double.class, "debug " + field));
        return row(label, slider.width(Length.FILL));
    }

    private DebugScreen gas(String field) {
        return row("Gas", gasChooser(module, field).width(Length.FILL));
    }

    private DebugScreen status() {
        Label status = new Label().wrap(true);
        status.bind(UiBinder.property(module, "status", String.class, "debug status"));
        add(status);
        add(new Button("Close", () -> {
            if (root() != null) {
                root().close();
            }
        }));
        return this;
    }
}
