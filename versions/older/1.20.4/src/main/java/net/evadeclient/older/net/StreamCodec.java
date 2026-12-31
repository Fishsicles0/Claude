package net.evadeclient.older.net;

import java.util.function.BiConsumer;
import java.util.function.Function;

/** Writes and reads one kind of value. */
public record StreamCodec<B, V>(BiConsumer<V, B> writer, Function<B, V> reader) {
    public static <B, V> StreamCodec<B, V> ofMember(BiConsumer<V, B> writer, Function<B, V> reader) { return new StreamCodec<>(writer, reader); }

    public void encode(B buf, V value) { writer.accept(value, buf); }

    public V decode(B buf) { return reader.apply(buf); }
}
