package xyz.volcanobay.empiric.api.model;

import java.util.Arrays;
import java.util.function.IntFunction;

final class ListenerArray<T> {

    private final IntFunction<T[]> factory;
    private final T[] none;
    private volatile T[] items;

    ListenerArray(IntFunction<T[]> factory) {
        this.factory = factory;
        this.none = factory.apply(0);
        this.items = none;
    }

    synchronized void add(T listener) {
        T[] grown = Arrays.copyOf(items, items.length + 1);
        grown[grown.length - 1] = listener;
        items = grown;
    }

    synchronized void remove(T listener) {
        T[] current = items;
        int index = Arrays.asList(current).indexOf(listener);
        if (index < 0) {
            return;
        }
        if (current.length == 1) {
            items = none;
            return;
        }
        T[] shrunk = factory.apply(current.length - 1);
        System.arraycopy(current, 0, shrunk, 0, index);
        System.arraycopy(current, index + 1, shrunk, index, current.length - index - 1);
        items = shrunk;
    }

    T[] current() {
        return items;
    }
}
