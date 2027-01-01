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
     * @param blurb   one line on its card
     * @param about   the details panel's description
     * @param java    the Java version this Minecraft needs (the Minecraft Launcher brings it)
     * @param since   when this Minecraft came out, for the details panel
     * @param update  the name of the Minecraft update it belongs to, for the details panel
     * @param full    the whole Evade with its mod set; false: Evade alone, on Legacy Fabric (no Fabric API, FPS mods, shaders or voice chat)
     */
    record Version(String id, String family, String blurb, String about, int java, String since, String update, boolean full) {
        String versionId() { return "evade-client-" + id; }
        String label() { return "Minecraft " + id; }
    }

    static final Version LATEST = new Version("26.4.1", "26.x",
            "The newest Minecraft",
            "Evade on the newest Minecraft: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for 26.4.1.",
            25, "Dec 2026", "Deep Freeze", true);
    static final Version V26_3 = new Version("26.3", "26.x",
            "For servers still on 26.3",
            "All of Evade on Minecraft 26.3: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for 26.3.",
            25, "Sep 2026", "Wilderness Bound", true);
    static final Version CLASSIC = new Version(InstallerCore.MC_VERSION, "1.21",
            "What most players use",
            "Evade on Minecraft 1.21.11, the version most of its players are on: every module, the HUD editor, cosmetics, Clips and replays.",
            21, "Dec 2025", "Mounts of Mayhem", true);

    static final Version V1_21_10 = new Version("1.21.10", "1.21",
            "For 1.21.9 and 1.21.10",
            "All of Evade on Minecraft 1.21.10: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for it. The Wardrobe's material finishes need 1.21.11 or newer.",
            21, "Oct 2025", "The Copper Age", true);
    static final Version V1_21_8 = new Version("1.21.8", "1.21",
            "For 1.21.6 to 1.21.8",
            "All of Evade on Minecraft 1.21.8: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for it. The Wardrobe's material finishes need 1.21.11 or newer.",
            21, "Jul 2025", "Chase the Skies", true);
    static final Version V1_21_5 = new Version("1.21.5", "1.21",
            "For 1.21.5 servers",
            "All of Evade on Minecraft 1.21.5: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for it. The Wardrobe's material finishes need 1.21.11 or newer.",
            21, "Mar 2025", "Spring to Life", true);
    static final Version V1_21_4 = new Version("1.21.4", "1.21",
            "For 1.21.4 servers",
            "All of Evade on Minecraft 1.21.4: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for it. The Wardrobe's material finishes need 1.21.11 or newer.",
            21, "Dec 2024", "The Garden Awakens", true);
    static final Version V1_21_1 = new Version("1.21.1", "1.21",
            "For 1.21 and 1.21.1",
            "All of Evade on Minecraft 1.21.1: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for it. The Wardrobe's material finishes need 1.21.11 or newer.",
            21, "Aug 2024", "Tricky Trials", true);
    static final Version V1_20_6 = new Version("1.20.6", "1.20",
            "For 1.20.5 and 1.20.6",
            "All of Evade on Minecraft 1.20.6: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for it. The Wardrobe's material finishes need 1.21.11 or newer.",
            21, "Apr 2024", "Armored Paws", true);
    static final Version V1_20_4 = new Version("1.20.4", "1.20",
            "For 1.20.3 and 1.20.4",
            "All of Evade on Minecraft 1.20.4: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for it. The Wardrobe's material finishes need 1.21.11 or newer.",
            17, "Dec 2023", "Bats and Pots", true);
    static final Version V1_20_1 = new Version("1.20.1", "1.20",
            "For 1.20 and 1.20.1",
            "All of Evade on Minecraft 1.20.1: every module, the HUD editor, cosmetics, Clips and replays, with the performance mods built for it. The Wardrobe's material finishes need 1.21.11 or newer.",
            17, "Jun 2023", "Trails & Tales", true);

    static final Version LEGACY = new Version("1.8.9", "1.8",
            "Classic PvP, lighter Evade",
            "A smaller Evade made for Minecraft 1.8.9: the Evade menu, the HUD and its editor, and the core PvP mods. It needs no other mods, and keeps its settings apart from newer versions.",
            8, "Dec 2015", "Bountiful Update", false);

    /** Every version, newest first. */
    static final List<Version> ALL = List.of(LATEST, V26_3, CLASSIC, V1_21_10, V1_21_8, V1_21_5,
            V1_21_4, V1_21_1, V1_20_6, V1_20_4, V1_20_1, LEGACY);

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

    /** The versions with a large card on the Versions page: the newest, the one most players use, and classic PvP. */
    static final List<Version> LEADS = List.of(LATEST, CLASSIC, LEGACY);

    static boolean supported(String id) { return of(id) != null; }
}
