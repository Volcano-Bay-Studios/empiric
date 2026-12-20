package xyz.volcanobay.empiric.api.model;

import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

import java.util.ArrayList;
import java.util.List;

@SelfSpec
public class ModelStatesData {

    @Data
    public List<ModelStateEntry> states = new ArrayList<>();
    @Data
    public int duration = ModelStatesSpec.DEFAULT_DURATION;
    @Data
    public String easing = ModelStatesSpec.LINEAR;
}
