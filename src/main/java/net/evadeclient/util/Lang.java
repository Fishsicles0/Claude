package net.evadeclient.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Evade's own menus in the player's language. Text is keyed by its English wording: {@link #tr} looks an English
 * string up in {@code assets/evade/evade_lang/<lang>.json} and returns it as written there, or unchanged when there
 * is no translation (so anything not yet translated simply shows in English). The language follows Minecraft's own
 * language setting unless Client Settings > Menu Language is English.
 *
 * <p>The kit translates what it draws and measures, so labels, buttons and mod names change without each screen
 * knowing; places that build text out of parts (sentence case, counts) look the parts up themselves.
 */
public final class Lang {
    private Lang() {}

    /** The languages Evade ships, by Minecraft's language code prefix. */
    public static final String[] SUPPORTED = {"es", "pt", "de", "fr", "pl", "ru"};

    private static String loaded = "";
    /** Dev only (-Devade.langcollect=<file>): every string the menus look up, written out at exit to find what's untranslated. */
    private static final java.util.Set<String> SEEN = collector();

    private static java.util.Set<String> collector() {
        String f = System.getProperty("evade.langcollect");
        if (f == null || f.isBlank()) return null;
        java.util.Set<String> set = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Runnable dump = () -> {
            try {
                java.nio.file.Files.write(java.nio.file.Path.of(f), new java.util.TreeSet<>(set), StandardCharsets.UTF_8);
            } catch (Exception ignored) {}
        };
        Runtime.getRuntime().addShutdownHook(new Thread(dump));
        Thread t = new Thread(() -> {
            while (true) {
                try { Thread.sleep(30_000); } catch (InterruptedException e) { return; }
                dump.run();
            }
        }, "Evade lang collector");
        t.setDaemon(true);
        t.start();
        return set;
    }
    private static Map<String, String> table = Map.of();
    /** The translations themselves: text that is already in the menu language passes through {@link #tr} untouched. */
    private static java.util.Set<String> values = java.util.Set.of();
    /** Forced language for tests and screenshots ("" = follow the game). */
    private static String forced = "";

    /** The language Evade's menus use now: a code from {@link #SUPPORTED}, or "en". */
    public static String current() {
        if (!forced.isEmpty()) return forced;
        if (!followGame()) return "en";
        Minecraft mc = Minecraft.getInstance();
        String code = mc == null || mc.getLanguageManager() == null ? "en_us" : mc.getLanguageManager().getSelected();
        String p = code == null ? "en" : code.toLowerCase(Locale.ROOT);
        int u = p.indexOf('_');
        if (u > 0) p = p.substring(0, u);
        for (String s : SUPPORTED) if (s.equals(p)) return s;
        return "en";
    }

    private static boolean followGame() {
        var mods = net.evadeclient.EvadeClient.modules;
        var cs = mods == null ? null : mods.get(net.evadeclient.module.client.ClientSettings.class);
        return cs == null || !"English".equals(cs.menuLanguage.get());
    }

    /** {@code english} in the menu language, or itself when it has no translation (or the menus are in English). */
    public static String tr(String english) {
        if (english == null || english.isEmpty()) return english;
        if (SEEN != null) SEEN.add(english);
        Map<String, String> t = table();
        if (t.isEmpty()) return english;
        if (values.contains(english)) return english;   // already in the menu language: don't translate twice
        String v = t.get(english);
        return v != null ? v : english;
    }

    /** A keyed phrase (for words that need context, like "on (count)"): its translation, or {@code english}. */
    public static String trKey(String key, String english) {
        if (SEEN != null) SEEN.add(key);
        String v = table().get(key);
        return v != null ? v : english;
    }

    /**
     * A sentence with numbers or names in it: {@code template} uses {0}, {1}... and is looked up whole, so each
     * language can put the parts where its grammar wants them. Untranslated, the English template is filled in.
     */
    public static String fmt(String template, Object... args) {
        if (SEEN != null) SEEN.add(template);
        String t = table().getOrDefault(template, template);
        for (int i = 0; i < args.length; i++) t = t.replace("{" + i + "}", String.valueOf(args[i]));
        return t;
    }

    /** Whether {@code english} has a translation in the menu language. */
    public static boolean has(String english) {
        if (SEEN != null && english != null) SEEN.add(english);
        return english != null && table().containsKey(english);
    }

    /** Whether the menus show a language other than English. */
    public static boolean translating() { return !table().isEmpty(); }

    private static long checkedAt;

    private static Map<String, String> table() {
        // Which language is shown changes rarely: look at the settings at most twice a second (this runs per label).
        long now = System.nanoTime();
        if (now - checkedAt > 500_000_000L || checkedAt == 0) {
            checkedAt = now;
            String lang = current();
            if (!lang.equals(loaded)) load(lang);
        }
        return table;
    }

    private static void load(String lang) {
        loaded = lang;
        if ("en".equals(lang)) { table = Map.of(); values = java.util.Set.of(); return; }
        Map<String, String> m = new HashMap<>();
        try (InputStream in = Lang.class.getResourceAsStream("/assets/evade/evade_lang/" + lang + ".json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                for (var e : o.entrySet()) {
                    if (e.getValue().isJsonPrimitive()) {
                        String v = e.getValue().getAsString();
                        if (!v.isEmpty()) m.put(e.getKey(), v);
                    }
                }
            }
        } catch (Exception e) {
            net.evadeclient.EvadeClient.LOG.warn("Evade: couldn't read the {} menu translations", lang, e);
        }
        table = m;
        java.util.Set<String> vs = new java.util.HashSet<>(m.values());
        // A translation that is also English for something else ("Profile" is German for "Profiles"): keep looking it up.
        vs.removeIf(v -> m.containsKey(v) && !m.get(v).equals(v));
        values = vs;
    }

    /** Tests and screenshots: show the menus in {@code lang} ("" follows the game again). */
    public static void forceForTest(String lang) { forced = lang == null ? "" : lang; checkedAt = 0; }

    /** How many strings the menu language has. */
    public static int sizeForTest() { return table().size(); }
}
