package net.evadeclient.gui.menu;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.Setting;
import net.evadeclient.setting.StatusSetting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The menu's search: ranks every mod and every setting (Client Settings included) against what you typed, so the
 * best answer is first. Every word you type has to be found; a word scores more the more important the place it is
 * found in (a mod's name before its settings, a setting's name before its description) and the earlier it starts.
 *
 * <ul>
 *   <li>Everyday words reach the right mod: "brightness" finds Fullbright, "coords" Coordinates, "fps" FPS and
 *   Performance ({@link #SYNONYMS}).</li>
 *   <li>Typos still find things: when nothing matches exactly, one wrong, missing, extra or swapped letter per word
 *   is forgiven (two for long words), so "keystokes" finds Keystrokes and "crosshiar" Crosshair.</li>
 *   <li>Setting hits are their own results ("Zoom › Smooth zoom"), so a setting is one click away.</li>
 *   <li>"@changed" lists every setting you've changed from Evade's default (more words narrow it).</li>
 * </ul>
 *
 * Pure text work, no drawing: the index is rebuilt only when the module or setting count changes, and a query is
 * scored once per change of the search box.
 */
public final class MenuSearch {
    private MenuSearch() {}

    /** A ranked setting result. */
    public record SettingHit(Module mod, Setting<?> setting, int score) {}

    /**
     * Everyday words people type, and the words in Evade's names they mean. Each query word also matches any of its
     * alternatives (all lower case).
     */
    static final Map<String, String[]> SYNONYMS = new HashMap<>();
    static {
        syn("brightness", "fullbright", "gamma", "bright");
        syn("gamma", "fullbright", "brightness");
        syn("night", "fullbright");
        syn("coords", "coordinates", "xyz", "position");
        syn("xyz", "coordinates");
        syn("fps", "frames", "performance", "frame");
        syn("lag", "ping", "network", "tps", "performance");
        syn("ms", "ping");
        syn("cps", "clicks");
        syn("clicks", "cps", "keystrokes");
        syn("keys", "keystrokes", "keybind", "key");
        syn("wasd", "keystrokes");
        syn("fov", "field of view", "zoom");
        syn("sens", "sensitivity");
        syn("mouse", "sensitivity", "cursor", "click");
        syn("hotbar", "item");
        syn("armour", "armor");
        syn("armor", "armour");
        syn("colour", "color");
        syn("color", "colour");
        syn("gray", "grey");
        syn("grey", "gray");
        syn("compass", "direction");
        syn("map", "minimap", "world map", "waypoints");
        syn("pots", "potion", "potions");
        syn("potions", "potion");
        syn("effects", "potion", "particles");
        syn("record", "replay", "clips");
        syn("clip", "clips", "replay");
        syn("recording", "replay", "clips");
        syn("screenshot", "screenshots");
        syn("sprint", "toggle sprint");
        syn("sneak", "toggle sprint", "crouch");
        syn("crouch", "sneak");
        syn("chat", "better chat", "chat tabs", "chat heads");
        syn("theme", "accent", "colour");
        syn("dark", "theme", "oled", "midnight");
        syn("hud", "widget", "overlay");
        syn("widget", "hud");
        syn("scale", "size");
        syn("size", "scale");
        syn("transparent", "opacity", "transparency");
        syn("opacity", "transparency", "alpha");
        syn("macro", "text hotkeys", "auto text");
        syn("music", "sound");
        syn("volume", "sound");
        syn("fog", "no fog");
        syn("hitbox", "hitboxes");
        syn("streamer", "streamer mode", "nick hider");
        syn("hide", "hider", "no render", "toggle");
        syn("timer", "stopwatch", "cooldowns", "clock");
        syn("time", "clock", "time changer", "playtime");
        syn("weather", "rain", "weather changer");
        syn("rain", "weather");
        syn("discord", "discord status", "rich presence");
        syn("friends", "friend", "party");
        syn("party", "friends");
        syn("glass", "evade glass", "blur");
        syn("blur", "glass", "menu blur", "inventory blur");
        syn("animation", "animations", "motion");
        syn("motion", "animations", "motion blur");
        syn("accessibility", "contrast", "color vision", "transparency", "ui scale", "reduce");
        syn("colorblind", "color vision", "colour vision");
        syn("colourblind", "color vision", "colour vision");
        syn("support", "help");
        syn("faq", "help");
        syn("problem", "help", "fps doctor");
        syn("tutorial", "help");
        syn("setup", "help");
        syn("text", "font", "custom text");
        syn("font", "smooth font", "text");
    }

    private static void syn(String word, String... alts) { SYNONYMS.put(word, alts); }

    // ------------------------------------------------------------------ index

    private record Entry(Module mod, Setting<?> setting, String name, String group, String desc) {}

    private static final List<Entry> INDEX = new ArrayList<>();
    private static int indexedSig = -1;

    /** Lower-case, with straight apostrophes and no doubled spaces. */
    public static String norm(String s) {
        if (s == null) return "";
        String t = s.toLowerCase(Locale.ROOT).replace('’', '\'').replace('‘', '\'').replace('-', ' ').replaceAll("\\s+", " ").trim();
        // Accents don't have to be typed: "configuracion" finds "Configuración" (ł has no decomposition: spelled l).
        if (t.chars().anyMatch(c -> c > 0x7F))
            t = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace('ł', 'l');
        return t;
    }

    private static void index() {
        List<Module> all = EvadeClient.modules.all();
        int sig = all.size();
        for (Module m : all) sig = sig * 31 + m.getSettings().size();
        if (sig == indexedSig) return;
        indexedSig = sig;
        INDEX.clear();
        for (Module m : all) {
            for (Setting<?> st : m.getSettings()) {
                if (st.isHidden() || st instanceof StatusSetting && st.getName().isBlank()) continue;
                String d = norm(st.getDescription());
                if (st instanceof net.evadeclient.setting.KeySetting) d += " | key " + norm(st.display());
                INDEX.add(new Entry(m, st, norm(st.getName()), norm(st.getGroup()), d));
            }
        }
    }

    // ------------------------------------------------------------------ scoring

    /** The word that lists every setting you have changed from Evade's default (with any other words filtering it). */
    public static final String CHANGED = "@changed";

    /** Whether {@code query} asks for changed settings ("@changed", optionally with more words). */
    public static boolean changedQuery(String query) {
        String q = norm(query);
        return q.equals(CHANGED) || q.startsWith(CHANGED + " ");
    }

    /** The words of a query (lower case), without the {@link #CHANGED} word. */
    static String[] words(String query) {
        String q = norm(query);
        if (q.equals(CHANGED)) return new String[0];
        if (q.startsWith(CHANGED + " ")) q = q.substring(CHANGED.length() + 1);
        return q.isEmpty() ? new String[0] : q.split(" ");
    }

    /** A setting that differs from Evade's default and that the player can see and change. */
    public static boolean changed(Setting<?> st) {
        return !st.isHidden() && !(st instanceof StatusSetting) && !st.isDefault();
    }

    private static boolean anyChanged(Module mod) {
        for (Setting<?> st : mod.getSettings()) if (changed(st)) return true;
        return false;
    }

    /**
     * How well {@code word} is found in {@code text}, 0 when it isn't: 4 when a word of the text is exactly it, 3 when
     * a word starts with it, 2 when it is inside a word, 1 when found only with a typo forgiven ({@code fuzzy}).
     */
    static int find(String text, String word, boolean fuzzy) {
        if (text.isEmpty() || word.isEmpty()) return 0;
        int best = 0;
        int at = text.indexOf(word);
        while (at >= 0) {
            boolean start = at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1));
            int end = at + word.length();
            boolean whole = start && (end == text.length() || !Character.isLetterOrDigit(text.charAt(end)));
            // One- and two-letter words only count at the start of a word ("ui" in "UI Scale", not in "build").
            if (start || word.length() > 2) best = Math.max(best, whole ? 4 : start ? 3 : 2);
            if (best == 4) return 4;
            at = text.indexOf(word, at + 1);
        }
        // Multi-word phrases ("field of view") only match as written.
        if (best > 0 || !fuzzy || word.length() < 4 || word.indexOf(' ') >= 0) return best;
        int allowed = word.length() >= 8 ? 2 : 1;
        for (String tw : text.split("[^a-z0-9']+")) {
            if (Math.abs(tw.length() - word.length()) > allowed && !(tw.length() > word.length() && tw.startsWith(word.substring(0, 3)))) continue;
            String cmp = tw.length() > word.length() + allowed ? tw.substring(0, word.length()) : tw;
            if (cmp.length() >= 3 && distance(word, cmp, allowed) <= allowed) return 1;
        }
        return 0;
    }

    /** Optimal string alignment distance (a swap of two neighbours counts once), stopping early past {@code max}. */
    static int distance(String a, String b, int max) {
        int n = a.length(), m = b.length();
        if (Math.abs(n - m) > max) return max + 1;
        int[][] d = new int[n + 1][m + 1];
        for (int i = 0; i <= n; i++) d[i][0] = i;
        for (int j = 0; j <= m; j++) d[0][j] = j;
        for (int i = 1; i <= n; i++) {
            int rowMin = Integer.MAX_VALUE;
            for (int j = 1; j <= m; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int v = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) v = Math.min(v, d[i - 2][j - 2] + 1);
                d[i][j] = v;
                rowMin = Math.min(rowMin, v);
            }
            if (rowMin > max) return max + 1;
        }
        return d[n][m];
    }

    /** A word's best find in {@code text}, trying its synonyms too (a synonym counts a little less). */
    private static int findWord(String text, String word, boolean fuzzy) { return findWord(text, word, fuzzy, true); }

    private static int findWord(String text, String word, boolean fuzzy, boolean synonyms) {
        int f = find(text, word, fuzzy);
        if (f >= 3 || !synonyms) return f;
        String[] alts = SYNONYMS.get(word);
        if (alts != null) for (String alt : alts) f = Math.max(f, Math.min(3, find(text, alt, false)));
        return f;
    }

    /**
     * Score of a field list for the query words: every word must be found in some field (else 0). A word found in
     * field i with quality q adds q * weight[i]. Synonyms count in the first field (the name) only.
     */
    private static int score(String[] words, boolean fuzzy, String[] fields, int[] weights) {
        int total = 0;
        for (String w : words) {
            int best = 0;
            for (int i = 0; i < fields.length; i++) {
                // Synonyms only count in the name (the first field): in descriptions they match far too much
                // ("performance" for fps is in half the HUD's descriptions).
                int f = findWord(fields[i], w, fuzzy, i == 0);
                if (f > 0) best = Math.max(best, f * weights[i]);
            }
            if (best == 0) return 0;
            total += best;
        }
        return total;
    }

    /** A mod's score for {@code query} (0: no match). Name > settings' names > description and category. */
    public static int scoreModule(Module mod, String query) { return scoreModule(mod, words(query), false); }

    static int scoreModule(Module mod, String[] words, boolean fuzzy) {
        if (words.length == 0) return 1;
        String name = norm(mod.getName()), local = translated(mod.getName());
        StringBuilder sets = new StringBuilder(), descs = new StringBuilder();
        for (Setting<?> st : mod.getSettings()) {
            if (st.isHidden()) continue;
            sets.append(both(st.getName())).append(" | ");
            String d = st.getDescription();
            if (d != null && !d.isEmpty()) descs.append(both(d)).append(" | ");
        }
        String addon = net.evadeclient.addon.EvadeAddons.ownerName(mod);
        String about = both(mod.getDescription()) + " | " + both(mod.getCategory().displayName) + (addon != null ? " | addon " + norm(addon) : "")
                + boundKey(mod);
        String names = local == null ? name : name + " | " + local;
        int s = score(words, fuzzy, new String[]{names, about, sets.toString(), descs.toString()}, new int[]{30, 8, 6, 2});
        if (s == 0) return 0;
        String q = String.join(" ", words);
        if (name.equals(q) || q.equals(local)) s += 1000;
        else if (name.startsWith(q) || local != null && local.startsWith(q)) s += 400;
        return s;
    }

    /** {@code s} in the menu language, normalised for search, or null when it has no translation. */
    private static String translated(String s) {
        if (s == null || !net.evadeclient.util.Lang.has(s)) return null;
        return norm(net.evadeclient.util.Lang.tr(s));
    }

    /** {@code s} for search in English and, when the menus are translated, in the menu language too. */
    private static String both(String s) {
        String t = translated(s);
        return t == null ? norm(s) : norm(s) + " | " + t;
    }

    /**
     * " | key z" for a mod bound to Z (with its modifiers: "key ctrl + g"), so "key z" finds what Z does. Empty when
     * unbound.
     */
    private static String boundKey(Module mod) {
        if (mod.getKey() == net.evadeclient.util.Keys.NONE) return "";
        return " | key " + norm(net.evadeclient.util.Keybinds.comboName(mod.getKey(), mod.getBindMods()));
    }

    /** Whether any mod matches exactly (no typo forgiveness needed). */
    private static boolean anyExact(String[] words) {
        for (Module m : EvadeClient.modules.all()) if (scoreModule(m, words, false) > 0) return true;
        index();
        for (Entry e : INDEX) if (scoreSetting(e, words, false) > 0) return true;
        return false;
    }

    private static String lastQuery;
    private static boolean lastFuzzy;

    /** Whether {@code query} needs typo forgiveness (nothing matches as typed). Cached per query. */
    public static boolean fuzzy(String query) {
        if (!query.equals(lastQuery)) {
            lastQuery = query;
            String[] w = words(query);
            lastFuzzy = w.length > 0 && !changedQuery(query) && !anyExact(w);
        }
        return lastFuzzy;
    }

    /** Whether {@code mod} is a result for {@code query} (typos forgiven only when nothing matches as typed). */
    public static boolean matches(Module mod, String query) {
        if (changedQuery(query) && !anyChanged(mod)) return false;
        String[] w = words(query);
        if (w.length == 0) return true;
        return scoreModule(mod, w, false) > 0 || fuzzy(query) && scoreModule(mod, w, true) > 0;
    }

    /** Mods for {@code query}, best first (ties keep {@code mods}' order). */
    public static List<Module> rank(List<Module> mods, String query) {
        String[] w = words(query);
        if (changedQuery(query)) mods = mods.stream().filter(MenuSearch::anyChanged).toList();
        if (w.length == 0) return new ArrayList<>(mods);
        boolean fz = fuzzy(query);
        Map<Module, Integer> sc = new HashMap<>();
        List<Module> out = new ArrayList<>();
        for (Module m : mods) {
            int s = scoreModule(m, w, fz);
            if (s > 0) { sc.put(m, s); out.add(m); }
        }
        out.sort(Comparator.comparingInt((Module m) -> -sc.get(m)));
        // When a mod is named like the query, mods that only mention it deep in a setting's description (every text
        // widget's "like [120 FPS]") are noise: keep those that name it or say it in their own description.
        if (!out.isEmpty() && sc.get(out.get(0)) >= STRONG) out.removeIf(m -> sc.get(m) < WEAK);
        return out;
    }

    /** A score this high means a mod's name matched the whole query; below {@link #WEAK} only fine print matched. */
    static final int STRONG = 400, WEAK = 20;

    private static int scoreSetting(Entry e, String[] words, boolean fuzzy) {
        String mod = norm(e.mod.getName());
        // The setting's own name has to carry at least one word: "zoom" alone shouldn't list every Zoom setting.
        boolean own = false;
        for (String w : words) if (findWord(e.name, w, fuzzy) > 0 || findWord(e.desc, w, fuzzy) > 0) { own = true; break; }
        if (!own) return 0;
        int s = score(words, fuzzy, new String[]{e.name, mod, e.group, e.desc}, new int[]{20, 10, 6, 3});
        if (s == 0) return 0;
        String q = String.join(" ", words);
        if (e.name.equals(q)) s += 300;
        else if (e.name.startsWith(q)) s += 120;
        return s;
    }

    /**
     * The best setting results for {@code query} (at most {@code limit}): settings whose name or description holds a
     * query word. Settings of mods the server disabled, and of a mod whose own name is the whole query, still show.
     */
    public static List<SettingHit> settings(String query, int limit) {
        String[] w = words(query);
        boolean onlyChanged = changedQuery(query);
        List<SettingHit> out = new ArrayList<>();
        if (w.length == 0 && !onlyChanged) return out;
        index();
        boolean fz = fuzzy(query);
        for (Entry e : INDEX) {
            if (e.mod.getCategory() == Category.CLIENT && e.setting instanceof StatusSetting) continue;
            if (onlyChanged && !changed(e.setting)) continue;
            int s = w.length == 0 ? 1 : scoreSetting(e, w, fz);
            if (s > 0) out.add(new SettingHit(e.mod, e.setting, s));
        }
        if (!onlyChanged || w.length > 0) out.sort(Comparator.comparingInt((SettingHit h) -> -h.score()));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    /**
     * Where the query's words are in {@code shown} (a name as displayed), as [start, end) character pairs, merged and
     * sorted, for highlighting. Only exact finds are marked (a typo'd or synonym match marks nothing).
     */
    public static List<int[]> spans(String shown, String query) {
        List<int[]> out = new ArrayList<>();
        String low = shown.toLowerCase(Locale.ROOT).replace('’', '\'');
        for (String w : words(query)) {
            if (w.isEmpty()) continue;
            int at = low.indexOf(w);
            while (at >= 0) {
                boolean start = at == 0 || !Character.isLetterOrDigit(low.charAt(at - 1));
                if (start || w.length() > 2) { out.add(new int[]{at, at + w.length()}); break; }
                at = low.indexOf(w, at + 1);
            }
        }
        out.sort(Comparator.comparingInt(a -> a[0]));
        List<int[]> merged = new ArrayList<>();
        for (int[] r : out) {
            if (!merged.isEmpty() && r[0] <= merged.get(merged.size() - 1)[1]) merged.get(merged.size() - 1)[1] = Math.max(merged.get(merged.size() - 1)[1], r[1]);
            else merged.add(r);
        }
        return merged;
    }

    /** The best score among {@code mods} (the list's first). */
    public static int topModuleScore(List<Module> rankedMods, String query) {
        if (changedQuery(query)) return 0; // changed settings first: they are what the view is for
        return rankedMods.isEmpty() ? 0 : scoreModule(rankedMods.get(0), words(query), fuzzy(query));
    }
}
