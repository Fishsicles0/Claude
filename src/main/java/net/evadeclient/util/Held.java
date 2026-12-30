package net.evadeclient.util;

import java.lang.ref.WeakReference;

/**
 * Remembers which world, player or connection something was last seen with, without keeping it in memory: a plain
 * field that still points at the world you left keeps all its chunks and entities loaded until the next one is in,
 * so joining a server briefly needs the memory of two worlds. Use it for "is this still the same one?" checks.
 */
public final class Held<T> {
    private static final WeakReference<?> NONE = new WeakReference<>(null);

    private volatile WeakReference<T> ref = none();

    @SuppressWarnings("unchecked")
    private static <T> WeakReference<T> none() { return (WeakReference<T>) NONE; }

    /** The remembered object, or null when nothing is remembered or it is gone. */
    public T get() { return ref.get(); }

    public void set(T value) {
        if (value == null) ref = none();
        else if (ref.get() != value) ref = new WeakReference<>(value);
    }
}
