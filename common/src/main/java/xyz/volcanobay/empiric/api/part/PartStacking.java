package xyz.volcanobay.empiric.api.part;

import org.joml.Vector3i;

/**
 * How big a stack of a part's item looks and takes up. A part that {@link PartType#fills fills} adds a layer of its own
 * height for each item, as many layers as fit in 16 pixels. The box of a placed part, its drawing and the room it takes
 * all use {@link #height}, so they agree. A part that doesn't fill keeps its height whatever the count. Items that
 * should not stack use a stack size of 1.
 */
public final class PartStacking {

    private PartStacking() {
    }

    /**
     * @param count how many are in the stack, 1 or more
     * @return Pixels tall that many of the part's item are, which is the part's height unless it fills, and then a whole
     * number of layers
     */
    public static int height(PartType type, int count) {
        return type.height() * layers(type, count);
    }

    /**
     * @param count how many are in the stack, 1 or more
     * @return The width, height and depth in pixels of that many of the part's item
     */
    public static Vector3i size(PartType type, int count) {
        return new Vector3i(type.width(), height(type, count), type.depth());
    }

    /**
     * @return How many layers of the part's own height that many make, which is 1 unless it fills
     */
    public static int layers(PartType type, int count) {
        if (!type.fills() || count <= 1) {
            return 1;
        }
        return Math.clamp(count, 1, Math.max(1, PartType.MAX_SIZE / type.height()));
    }
}
