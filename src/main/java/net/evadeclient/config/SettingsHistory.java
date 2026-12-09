package net.evadeclient.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.setting.KeySetting;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Settings history: every change you make (a switch, a slider, a keybind, a HUD widget moved) is listed with what
 * it was before, so any one of them can be undone later, even after a restart. Each profile also keeps a copy of
 * how it was at the start of each day you changed something (the last 14 such days), and one of how it was before
 * the last such restore, so a bad evening of tweaking can be rolled back in one click.
 *
 * <p>Changes are found by comparing what is saved with what was saved before, so nothing in a module has to report
 * them. Loading a whole config (start-up, a profile switch, an import, a restore) starts a fresh comparison and is
 * not listed as a change. Hidden settings (state a module keeps for itself) are never listed. Nothing leaves the PC.
 *
 * <p>Files: {@code config/evade/history/changes.json} and {@code config/evade/history/<profile>/<yyyy-MM-dd>.json}.
 */
public final class SettingsHistory {
    /** Changes kept, newest first; older ones drop off. */
    public static final int MAX_CHANGES = 300;
    /** Days with a start-of-day copy kept per profile. */
    public static final int MAX_DAYS = 14;
    /** Edits to the same setting this close together are one change (dragging a slider is not 40 changes). */
    static final long MERGE_MS = 15_000;
    /** The file name of the copy taken before the last restore. */
    public static final String BEFORE_RESTORE = "before-restore";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;

    /** One change: in {@code profile}, {@code module}'s {@code field} went from {@code before} to {@code after}. */
    public record Change(long at, String profile, String module, String field, JsonElement before, JsonElement after) {
        /** "Enabled", "Key", "Position", or the setting's own name. */
        public String label() {
            return switch (field) {
                case F_ENABLED -> "On / Off";
                case F_KEY -> "Keybind";
                case F_POS -> "Position";
                default -> field;
            };
        }
        public String beforeText() { return text(field, before); }
        public String afterText() { return text(field, after); }
    }

    /** A start-of-day copy (or the copy from before the last restore). */
    public record Snapshot(String id, Path file, long at) {
        public boolean beforeRestore() { return BEFORE_RESTORE.equals(id); }
    }

    static final String F_ENABLED = "enabled", F_KEY = "key", F_POS = "position";
    static final String S = "settings:";

    private final Path dir;
    private final List<Change> changes = new ArrayList<>();
    private boolean loaded;
    /** Overridable clock, for tests. */
    public static java.util.function.LongSupplier clock = System::currentTimeMillis;

    public SettingsHistory(Path dir) { this.dir = dir; }

    // ------------------------------------------------------------------ recording

    /**
     * Called by {@link ConfigManager#save()} with what was saved last and what is saved now. Lists what changed and,
     * on the first change of a day, keeps {@code before} as that day's starting copy.
     */
    public synchronized void record(String profile, String before, String after) {
        if (before == null || after == null || before.equals(after)) return;
        JsonObject a, b;
        try {
            a = JsonParser.parseString(before).getAsJsonObject();
            b = JsonParser.parseString(after).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        List<Change> found = diff(profile, a, b, clock.getAsLong());
        if (found.isEmpty()) return;
        ensureLoaded();
        dailyCopy(profile, before);
        for (Change c : found) add(c);
        persist();
    }

    /** Every field that differs between two configs, hidden settings left out. */
    static List<Change> diff(String profile, JsonObject a, JsonObject b, long now) {
        List<Change> out = new ArrayList<>();
        for (String name : b.keySet()) {
            if (name.startsWith("_")) continue;
            JsonElement ea = a.get(name), eb = b.get(name);
            if (ea == null || !ea.isJsonObject() || eb == null || !eb.isJsonObject()) continue;
            JsonObject ma = ea.getAsJsonObject(), mb = eb.getAsJsonObject();
            var module = EvadeClient.modules == null ? null : EvadeClient.modules.get(name);
            field(out, profile, name, F_ENABLED, ma.get("enabled"), mb.get("enabled"), now);
            field(out, profile, name, F_KEY, bind(ma), bind(mb), now);
            field(out, profile, name, F_POS, pos(ma), pos(mb), now);
            JsonObject sa = obj(ma.get("settings")), sb = obj(mb.get("settings"));
            for (String s : sb.keySet()) {
                if (module != null) {
                    var setting = module.getSettings().stream().filter(x -> x.getName().equals(s)).findFirst().orElse(null);
                    if (setting == null || setting.isHidden()) continue;
                }
                field(out, profile, name, S + s, sa.get(s), sb.get(s), now);
            }
        }
        return out;
    }

    private static void field(List<Change> out, String profile, String module, String field, JsonElement a, JsonElement b, long now) {
        if (a == null || b == null || a.equals(b)) return;
        out.add(new Change(now, profile, module, field.startsWith(S) ? field.substring(S.length()) : field, a.deepCopy(), b.deepCopy()));
    }

    private static JsonElement bind(JsonObject m) {
        JsonElement k = m.get("key");
        if (k == null) return null;
        JsonObject o = new JsonObject();
        o.add("key", k);
        if (m.has("bindMode")) o.add("bindMode", m.get("bindMode"));
        if (m.has("bindMods")) o.add("bindMods", m.get("bindMods"));
        return o;
    }

    private static JsonElement pos(JsonObject m) {
        if (!m.has("x") || !m.has("y")) return null;
        JsonArray p = new JsonArray();
        p.add(m.get("x"));
        p.add(m.get("y"));
        return p;
    }

    private static JsonObject obj(JsonElement e) {
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    /** Add a change, folding it into the newest one for the same setting if that was moments ago. */
    private void add(Change c) {
        for (int i = 0; i < changes.size(); i++) {
            Change old = changes.get(i);
            if (!same(old, c)) continue;
            if (c.at() - old.at() <= MERGE_MS) {
                changes.remove(i);
                // Dragged back to where it started: no change at all.
                if (!old.before().equals(c.after())) changes.add(0, new Change(c.at(), c.profile(), c.module(), c.field(), old.before(), c.after()));
                return;
            }
            break;
        }
        changes.add(0, c);
        while (changes.size() > MAX_CHANGES) changes.remove(changes.size() - 1);
    }

    private static boolean same(Change a, Change b) {
        return a.profile().equals(b.profile()) && a.module().equals(b.module()) && a.field().equals(b.field());
    }

    // ------------------------------------------------------------------ reading

    /** The changes made in {@code profile}, newest first. */
    public synchronized List<Change> changes(String profile) {
        ensureLoaded();
        List<Change> out = new ArrayList<>();
        for (Change c : changes) if (c.profile().equals(profile)) out.add(c);
        return out;
    }

    /** {@code profile}'s start-of-day copies, newest first, then the copy from before the last restore. */
    public List<Snapshot> snapshots(String profile) {
        Path pd = dir.resolve(ProfileManager.sanitize(profile));
        List<Snapshot> days = new ArrayList<>();
        Snapshot before = null;
        if (!Files.isDirectory(pd)) return days;
        try (Stream<Path> s = Files.list(pd)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                if (!n.endsWith(".json")) continue;
                String id = n.substring(0, n.length() - 5);
                long at;
                try { at = Files.getLastModifiedTime(p).toMillis(); } catch (Exception e) { at = 0; }
                if (id.equals(BEFORE_RESTORE)) before = new Snapshot(id, p, at);
                else if (id.matches("\\d{4}-\\d{2}-\\d{2}")) days.add(new Snapshot(id, p, at));
            }
        } catch (Exception e) {
            EvadeClient.LOG.warn("Couldn't list settings history for {}", profile, e);
        }
        days.sort((x, y) -> y.id().compareTo(x.id()));
        if (before != null) days.add(before);
        return days;
    }

    // ------------------------------------------------------------------ undo and restore

    /**
     * Put one change back: {@code apply} gets the whole current config ({@code current}) with only that field set to
     * its old value, so it loads exactly like a normal config (a partial one would set off modules' upgrades of old
     * files). The change leaves the list. Returns false if the module or setting is gone.
     */
    public synchronized boolean undo(Change c, String current, java.util.function.Consumer<JsonObject> apply) {
        JsonObject root = with(current, c.module(), c.field(), c.before());
        if (root == null) return false;
        apply.accept(root);
        changes.remove(c);
        persist();
        return true;
    }

    /**
     * {@code current} (a whole config) with one field of one module set to {@code value} (a value as {@link #diff}
     * reports it), or null if the module or setting isn't there.
     */
    public static JsonObject with(String current, String module, String field, JsonElement value) {
        JsonObject root;
        try { root = JsonParser.parseString(current).getAsJsonObject(); } catch (RuntimeException e) { return null; }
        JsonElement me = root.get(module);
        if (me == null || !me.isJsonObject() || value == null) return null;
        JsonObject m = me.getAsJsonObject();
        switch (field) {
            case F_ENABLED -> m.add("enabled", value);
            case F_KEY -> {
                m.remove("bindMode");
                m.remove("bindMods");
                for (var e : value.getAsJsonObject().entrySet()) m.add(e.getKey(), e.getValue());
            }
            case F_POS -> { m.add("x", value.getAsJsonArray().get(0)); m.add("y", value.getAsJsonArray().get(1)); }
            default -> {
                JsonObject s = obj(m.get("settings"));
                if (!s.has(field)) return null;
                s.add(field, value);
            }
        }
        return root;
    }

    /**
     * What differs between two whole configs, as changes from {@code mine} to {@code theirs} (hidden settings left
     * out): for comparing two profiles.
     */
    public static List<Change> compare(String mine, String theirs) {
        try {
            return diff("", JsonParser.parseString(mine).getAsJsonObject(), JsonParser.parseString(theirs).getAsJsonObject(), 0);
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    /** Whether {@code c} is the newest change to its setting (an older one would undo the newer one too). */
    public synchronized boolean latest(Change c) {
        for (Change o : changes) if (same(o, c)) return o.equals(c);
        return false;
    }

    /** Keep {@code current} as the copy to go back to if a restore was a mistake. */
    public void keepBeforeRestore(String profile, String current) {
        write(dir.resolve(ProfileManager.sanitize(profile)).resolve(BEFORE_RESTORE + ".json"), current);
    }

    // ------------------------------------------------------------------ files

    private void dailyCopy(String profile, String before) {
        Path pd = dir.resolve(ProfileManager.sanitize(profile));
        String today = LocalDate.ofInstant(Instant.ofEpochMilli(clock.getAsLong()), ZoneId.systemDefault()).format(DAY);
        Path f = pd.resolve(today + ".json");
        if (Files.exists(f)) return;
        write(f, before);
        List<Snapshot> days = new ArrayList<>(snapshots(profile));
        days.removeIf(Snapshot::beforeRestore);
        for (int i = MAX_DAYS; i < days.size(); i++) {
            try { Files.deleteIfExists(days.get(i).file()); } catch (Exception ignored) { }
        }
    }

    private void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        Path f = dir.resolve("changes.json");
        if (!Files.exists(f)) return;
        try {
            JsonArray arr = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonArray();
            for (JsonElement e : arr) {
                JsonObject o = e.getAsJsonObject();
                changes.add(new Change(o.get("at").getAsLong(), o.get("profile").getAsString(), o.get("module").getAsString(),
                        o.get("field").getAsString(), o.get("before"), o.get("after")));
            }
        } catch (Exception e) {
            EvadeClient.LOG.warn("Settings history was unreadable; starting a new one", e);
            changes.clear();
        }
    }

    private void persist() {
        JsonArray arr = new JsonArray();
        for (Change c : changes) {
            JsonObject o = new JsonObject();
            o.addProperty("at", c.at());
            o.addProperty("profile", c.profile());
            o.addProperty("module", c.module());
            o.addProperty("field", c.field());
            o.add("before", c.before());
            o.add("after", c.after());
            arr.add(o);
        }
        write(dir.resolve("changes.json"), GSON.toJson(arr));
    }

    private static void write(Path f, String text) {
        try {
            ConfigManager.writeAtomic(f, text);
        } catch (Exception e) {
            EvadeClient.LOG.warn("Couldn't save settings history {}", f, e);
        }
    }

    /** For tests: forget everything in memory and on disk. */
    public synchronized void clearForTest() {
        changes.clear();
        loaded = true;
        try (Stream<Path> s = Files.exists(dir) ? Files.walk(dir) : Stream.empty()) {
            List<Path> all = new ArrayList<>(s.toList());
            Collections.reverse(all);
            for (Path p : all) Files.deleteIfExists(p);
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------ text

    /** A value as the menu shows it: On/Off, a number without trailing zeros, a key's name, x, y. */
    static String text(String field, JsonElement v) {
        if (v == null || v.isJsonNull()) return "–";
        try {
            if (field.equals(F_KEY)) {
                int code = v.getAsJsonObject().get("key").getAsInt();
                return code < 0 ? "None" : KeySetting.keyName(code);
            }
            if (field.equals(F_POS)) return v.getAsJsonArray().get(0).getAsInt() + ", " + v.getAsJsonArray().get(1).getAsInt();
            if (v.isJsonPrimitive()) {
                var p = v.getAsJsonPrimitive();
                if (p.isBoolean()) return p.getAsBoolean() ? "On" : "Off";
                if (p.isNumber()) {
                    double d = p.getAsDouble();
                    if (d == Math.rint(d) && Math.abs(d) < 1e9) return String.valueOf((long) d);
                    String s = String.format(Locale.ROOT, "%.2f", d);
                    return s.replaceAll("0+$", "").replaceAll("\\.$", "");
                }
                String s = p.getAsString();
                return s.isEmpty() ? "(empty)" : s.length() > 24 ? s.substring(0, 23) + "…" : s;
            }
        } catch (RuntimeException ignored) { }
        return "…";
    }

    /** "just now", "4 min ago", "2 h ago", "yesterday", "Dec 3". */
    public static String ago(long at) {
        long d = Math.max(0, clock.getAsLong() - at) / 1000;
        if (d < 45) return "just now";
        if (d < 3600) return net.evadeclient.util.Lang.fmt("{0} min ago", Math.max(1, d / 60));
        if (d < 86400) return net.evadeclient.util.Lang.fmt("{0} h ago", d / 3600);
        if (d < 2 * 86400) return "yesterday";
        return DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
    }

    /** A snapshot's name in the menu: "Today, as it started", "Yesterday", "Dec 3", "Before last restore". */
    public static String label(Snapshot s) {
        if (s.beforeRestore()) return "Before last restore";
        LocalDate d = LocalDate.parse(s.id(), DAY);
        LocalDate today = LocalDate.ofInstant(Instant.ofEpochMilli(clock.getAsLong()), ZoneId.systemDefault());
        if (d.equals(today)) return "Start of today";
        if (d.equals(today.minusDays(1))) return "Start of yesterday";
        return net.evadeclient.util.Lang.fmt("Start of {0}", DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH).format(d));
    }

    public Path dir() { return dir; }

    @Override public String toString() { return "SettingsHistory" + Objects.toString(dir); }
}
