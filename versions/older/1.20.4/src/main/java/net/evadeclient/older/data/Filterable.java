package net.evadeclient.older.data;

/** Text with the version a server's word filter left, when it sent one. */
public record Filterable<T>(T raw, T filtered) {
    public T get(boolean filter) { return filter && filtered != null ? filtered : raw; }
}
