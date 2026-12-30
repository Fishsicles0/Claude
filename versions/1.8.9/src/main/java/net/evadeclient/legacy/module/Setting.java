package net.evadeclient.legacy.module;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** One option of a module. */
public abstract class Setting<T> {
    public final String name;
    protected T value;
    public final T initial;

    protected Setting(String name, T value) { this.name = name; this.value = this.initial = value; }

    public T get() { return value; }
    public void set(T v) { value = v; }
    public void reset() { value = initial; }
    public boolean changed() { return !value.equals(initial); }
    public abstract JsonElement save();
    /** Reads a saved value; anything out of range is ignored. */
    public abstract void load(JsonElement json);

    public static final class Bool extends Setting<Boolean> {
        public Bool(String name, boolean on) { super(name, on); }
        public boolean on() { return value; }
        @Override public JsonElement save() { return new JsonPrimitive(value); }
        @Override public void load(JsonElement json) { value = json.getAsBoolean(); }
    }

    public static class Num extends Setting<Double> {
        public final double min, max, step;
        public final String unit;

        public Num(String name, double value, double min, double max, double step, String unit) {
            super(name, value);
            this.min = min; this.max = max; this.step = step; this.unit = unit;
        }

        public float f() { return value.floatValue(); }
        public int i() { return (int) Math.round(value); }
        @Override public void set(Double v) { value = Math.max(min, Math.min(max, Math.round(v / step) * step)); }

        public String text() {
            String s = step >= 1 ? String.valueOf(Math.round(value)) : String.format(java.util.Locale.ROOT, step >= 0.1 ? "%.1f" : "%.2f", value);
            return s + unit;
        }

        @Override public JsonElement save() { return new JsonPrimitive(Math.round(value * 1000) / 1000.0); }
        @Override public void load(JsonElement json) { double d = json.getAsDouble(); if (!Double.isNaN(d)) set(d); }
    }

    public static final class Mode extends Setting<String> {
        public final String[] options;
        public Mode(String name, String... options) { super(name, options[0]); this.options = options; }
        public boolean is(String o) { return value.equals(o); }
        @Override public JsonElement save() { return new JsonPrimitive(value); }
        @Override public void load(JsonElement json) { for (String o : options) if (o.equals(json.getAsString())) value = o; }
    }

    /** An ARGB colour, saved as #AARRGGBB. */
    public static final class Colour extends Setting<Integer> {
        public static final int[] PALETTE = {0xFFE11D2E, 0xFFFF8A1F, 0xFFFFD21F, 0xFF3BE37A, 0xFF14B8A6, 0xFF29D3F0, 0xFF3D7BFF, 0xFFA95CFF, 0xFFFF5CC8, 0xFFFFFFFF, 0xFFB8B8C0, 0xFF5A5A66};
        public Colour(String name, int argb) { super(name, argb); }
        @Override public JsonElement save() { return new JsonPrimitive(String.format("#%08X", value)); }
        @Override public void load(JsonElement json) { value = (int) Long.parseLong(json.getAsString().substring(1), 16); }
    }

    /** A key: an LWJGL key code, a mouse button as {@code button - 100} (the game's own scheme), or 0 for none. */
    public static final class Key extends Setting<Integer> {
        public Key(String name, int code) { super(name, code); }
        public boolean down() { return Keys.down(value); }
        @Override public JsonElement save() { return new JsonPrimitive(value); }
        @Override public void load(JsonElement json) { int k = json.getAsInt(); if (k >= -100 && k < 256) value = k; }
    }

    /** Typed text. */
    public static final class Str extends Setting<String> {
        public final int max;
        public Str(String name, String text, int max) { super(name, text); this.max = max; }
        @Override public JsonElement save() { return new JsonPrimitive(value); }
        @Override public void load(JsonElement json) { String s = json.getAsString(); value = s.length() > max ? s.substring(0, max) : s; }
    }
}
