package net.evadeclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.List;

public class ModeSetting extends Setting<String> {
    private final List<String> modes;

    public ModeSetting(String name, String value, String... modes) {
        super(name, value);
        this.modes = List.of(modes);
    }

    /**
     * True when this mode is picked. Case doesn't matter, unless the options themselves differ only by case
     * (Auto GG's "gg" and "GG", Clock's "AM/PM" and "am/pm"): then only the exact option matches.
     */
    public boolean is(String mode) {
        return value.equals(mode) || (value.equalsIgnoreCase(mode) && !modes.contains(mode));
    }

    /** The options, in menu order (unmodifiable). */
    public List<String> getModes() { return modes; }

    public void cycle(boolean forward) {
        int i = modes.indexOf(value);
        int n = modes.size();
        value = modes.get(((forward ? i + 1 : i - 1) % n + n) % n);
    }

    @Override public JsonElement toJson() { return new JsonPrimitive(value); }

    @Override
    public void fromJson(JsonElement json) {
        String s = json.getAsString();
        // Exact match first: options can differ only by case ("gg" and "GG"), and a case-blind pass used to
        // turn the saved one into the last look-alike on every restart.
        if (modes.contains(s)) { value = s; return; }
        for (String m : modes) if (m.equalsIgnoreCase(s)) { value = m; return; }
    }

    @Override public String display() { return value; }
}
