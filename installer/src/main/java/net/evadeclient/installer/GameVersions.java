package net.evadeclient.installer;

import java.util.List;

/**
 * The Minecraft versions Evade is built for. Each has its own build of Evade (listed in version.json), its own set of
 * performance mods from Modrinth (each mod's build for that version), and its own Fabric profile in the Minecraft
 * Launcher ("evade-client-&lt;version&gt;"). An instance is made for one version and stays on it: playing another
 * version means another instance, so mods made for one version never end up in a game of the other. The Versions
 * page lists these and opens (or makes) the instance for the one you pick.
 */
final class GameVersions {
    private GameVersions() {}

    /**
     * @param id      Minecraft's version name
     * @param family  the short name on the Versions page ("26.x")
     * @param tag     what sets it apart, in a word
     * @param blurb   its line in the list
     * @param about   the details panel's description
     * @param java    the Java version this Minecraft needs (the Minecraft Launcher brings it)
     * @param since   when this Minecraft came out, for the details panel
     * @param full    the whole Evade with its mod set; false: Evade alone, on Legacy Fabric (no Fabric API, FPS mods, shaders or voice chat)
     */
    record Version(String id, String family, String tag, String blurb, String about, int java, String since, boolean full) {
        String versionId() { return "evade-client-" + id; }
        String label() { return "Minecraft " + id; }
    }

    static final Version LATEST = new Version("26.4.1", "26.x", "Newest",
            "The newest Minecraft, with all of Evade",
            "Evade on the newest Minecraft: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for 26.4.1.",
            25, "Dec 2026", true);
    static final Version V26_3 = new Version("26.3", "26.x", "Recent",
            "For servers still on 26.3",
            "All of Evade on Minecraft 26.3: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for 26.3.",
            25, "Sep 2026", true);
    static final Version CLASSIC = new Version(InstallerCore.MC_VERSION, "1.21", "Stable",
            "The version Evade has run on longest",
            "Evade on Minecraft 1.21.11, the version most of its players are on: every module, the HUD editor, cosmetics, Clips and replays.",
            21, "Dec 2025", true);

    static final Version LEGACY = new Version("1.8.9", "1.8", "Classic PvP",
            "Classic PvP, with a lighter Evade",
            "A smaller Evade made for Minecraft 1.8.9: the Evade menu, the HUD and its editor, and the core PvP mods. It needs no other mods, and keeps its settings apart from newer versions.",
            8, "Dec 2015", false);

    /** Every version, newest first. */
    static final List<Version> ALL = List.of(LATEST, V26_3, CLASSIC, LEGACY);

    /** What a new instance (and every instance made before versions existed) is on. */
    static final Version DEFAULT = CLASSIC;

    /** The version named {@code id}, or null when Evade isn't built for it. */
    static Version of(String id) {
        if (id == null) return null;
        for (Version v : ALL) if (v.id().equals(id)) return v;
        return null;
    }

    /** The version named {@code id}, or the default when it's unknown or missing. */
    static Version orDefault(String id) {
        Version v = of(id);
        return v != null ? v : DEFAULT;
    }

    static boolean supported(String id) { return of(id) != null; }
}
