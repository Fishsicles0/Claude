package net.evadeclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** A short free-text value (e.g. a nickname), set from a chat command and saved with the config. */
public class StringSetting extends Setting<String> {
    /** Longest value any text setting keeps unless it sets its own (see {@link #maxLength(int)}). */
    public static final int DEFAULT_MAX_LENGTH = 256;

    private final String hint;
    private Runnable onClick;
    private int maxLength = DEFAULT_MAX_LENGTH;
    private java.util.function.Supplier<java.util.List<String>> suggestions;

    public StringSetting(String name, String value, String hint) {
        super(name, value);
        this.hint = hint;
    }

    /** Make the row clickable in the menu (e.g. to open another screen). */
    public StringSetting onClick(Runnable action) { this.onClick = action; return this; }

    public Runnable clickAction() { return onClick; }

    /**
     * Cap the value at {@code chars} characters (e.g. 16 for a nickname). Applies to everything that sets it:
     * the menu, chat commands, configs and imported profile codes.
     */
    public StringSetting maxLength(int chars) {
        this.maxLength = Math.max(1, chars);
        if (value != null && value.length() > maxLength) value = clean(value);
        return this;
    }

    /**
     * Make this a list of names kept as one comma-separated value: the menu shows a picker with a search box, a tick
     * per name from {@code suggestions} (mods, players, servers...) and an Add for names typed in.
     */
    public StringSetting listOf(java.util.function.Supplier<java.util.List<String>> suggestions) {
        this.suggestions = suggestions;
        return this;
    }

    public boolean isList() { return suggestions != null; }

    /** The names to offer in the picker (empty when this is not a list). */
    public java.util.List<String> suggestions() {
        if (suggestions == null) return java.util.List.of();
        try {
            java.util.List<String> l = suggestions.get();
            return l == null ? java.util.List.of() : l;
        } catch (RuntimeException e) {
            return java.util.List.of();
        }
    }

    /** The value split at commas, trimmed, without empty or repeated (ignoring case) entries. */
    public java.util.List<String> names() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String part : value.split(",")) {
            String t = part.strip();
            if (!t.isEmpty() && indexOf(out, t) < 0) out.add(t);
        }
        return out;
    }

    /** Whether {@code name} is in the list (ignoring case). */
    public boolean has(String name) { return indexOf(names(), name) >= 0; }

    /** Adds {@code name} to the list, or takes it out when it is there (ignoring case). False when it would not fit. */
    public boolean toggle(String name) {
        String t = name == null ? "" : name.replace(",", " ").strip();
        if (t.isEmpty()) return false;
        java.util.List<String> l = names();
        int i = indexOf(l, t);
        if (i >= 0) l.remove(i);
        else l.add(t);
        String v = String.join(", ", l);
        if (v.length() > maxLength) return false;
        set(v);
        return true;
    }

    private static int indexOf(java.util.List<String> l, String name) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).equalsIgnoreCase(name.strip())) return i;
        return -1;
    }

    /** The longest value this setting keeps. */
    public int getMaxLength() { return maxLength; }

    /** How to change it, shown next to the value in the menu. */
    public String hint() { return hint; }

    /** Stores {@code value} without control characters (line breaks, tabs) and cut to {@link #getMaxLength()}. */
    @Override public void set(String value) { this.value = clean(value); }

    private String clean(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(Math.min(s.length(), maxLength));
        for (int i = 0, n = 0; i < s.length() && n < maxLength; ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isISOControl(cp)) continue;
            out.appendCodePoint(cp);
            n++;
        }
        return out.toString();
    }

    @Override public JsonElement toJson() { return new JsonPrimitive(value); }
    @Override public void fromJson(JsonElement json) { set(json.getAsString()); }
    @Override public String display() { return value; }
}
