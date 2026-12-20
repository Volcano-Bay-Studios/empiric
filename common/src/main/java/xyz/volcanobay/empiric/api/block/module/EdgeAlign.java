package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.util.StringRepresentable;

public enum EdgeAlign implements StringRepresentable {
    LEFT("left"),
    CENTER("center"),
    RIGHT("right");

    private final String name;

    EdgeAlign(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
