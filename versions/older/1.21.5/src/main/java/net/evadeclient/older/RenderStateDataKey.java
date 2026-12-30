package net.evadeclient.older;

import java.util.function.Supplier;

/** Names one kind of extra render state data. */
public final class RenderStateDataKey<T> {
    private final Supplier<String> name;
    private RenderStateDataKey(Supplier<String> name) { this.name = name; }
    public static <T> RenderStateDataKey<T> create(Supplier<String> name) { return new RenderStateDataKey<>(name); }
    @Override public String toString() { return name.get(); }
}
