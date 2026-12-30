package net.evadeclient.installer;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The launcher's Obsidian tokens must match the game's (net.evadeclient.util.Tokens): the red ramp, the status colours
 * and the radii (scaled by {@link Obsidian#DP}); the neutral ramp is the launcher's own. The installer is a separate module, so the values
 * are copied; this test reads the game's source and fails when the two drift apart. It is skipped when the installer
 * is built on its own (no game source next to it).
 */
class ObsidianTokensTest {
    private static String tokens() throws Exception {
        for (Path p : new Path[]{Path.of("../src/main/java/net/evadeclient/util/Tokens.java"), Path.of("src/main/java/net/evadeclient/util/Tokens.java")})
            if (Files.isRegularFile(p)) return Files.readString(p);
        return null;
    }

    private static List<Integer> array(String src, String name) {
        Matcher m = Pattern.compile("int\\[\\]\\s+" + name + "\\s*=\\s*\\{([^}]*)}").matcher(src);
        assertTrue(m.find(), name + " not found in Tokens.java");
        List<Integer> out = new ArrayList<>();
        Matcher h = Pattern.compile("0x([0-9A-Fa-f]{8})").matcher(m.group(1));
        while (h.find()) out.add((int) Long.parseLong(h.group(1), 16) & 0xFFFFFF);
        return out;
    }

    private static int constant(String src, String name) {
        Matcher m = Pattern.compile("\\b" + name + "\\s*=\\s*0x([0-9A-Fa-f]{8})").matcher(src);
        assertTrue(m.find(), name + " not found in Tokens.java");
        return (int) Long.parseLong(m.group(1), 16) & 0xFFFFFF;
    }

    private static float radius(String src, String name) {
        Matcher m = Pattern.compile("\\b" + name + "\\s*=\\s*([0-9.]+)").matcher(src);
        assertTrue(m.find(), name + " not found in Tokens.java");
        return Float.parseFloat(m.group(1));
    }

    /** The launcher's greys, as in launcher 2.16.2: the owner kept the launcher's look when the game's menus got a new ramp (30 Dec 2026). */
    @Test
    void neutralsStayTheLaunchersOwn() {
        Color[] mine = {Obsidian.N0, Obsidian.N25, Obsidian.N50, Obsidian.N100, Obsidian.N150, Obsidian.N200, Obsidian.N250, Obsidian.N300,
                Obsidian.N350, Obsidian.N400, Obsidian.N500, Obsidian.N600, Obsidian.N700, Obsidian.N800, Obsidian.N900, Obsidian.N950};
        String[] kept = {"040507", "07080b", "0b0c10", "0e1015", "121419", "15171d", "1b1e25", "20232b",
                "262a33", "2e323b", "444955", "636976", "8c919c", "b4b8c1", "dadde3", "f4f5f7"};
        assertEquals(kept.length, mine.length);
        for (int i = 0; i < mine.length; i++)
            assertEquals(kept[i], String.format("%06x", mine[i].getRGB() & 0xFFFFFF), "neutral " + i);
    }

    @Test
    void redRampAndStatusMatchTheGame() throws Exception {
        String src = tokens();
        Assumptions.assumeTrue(src != null, "game source not present");
        Color[] mine = {Obsidian.RED50, Obsidian.RED100, Obsidian.RED200, Obsidian.RED300, Obsidian.RED400, Obsidian.RED500, Obsidian.RED600,
                Obsidian.RED700, Obsidian.RED800, Obsidian.RED900, Obsidian.RED950};
        List<Integer> game = array(src, "RED_RAMP");
        assertEquals(game.size(), mine.length);
        for (int i = 0; i < mine.length; i++)
            assertEquals(Integer.toHexString(game.get(i)), Integer.toHexString(mine[i].getRGB() & 0xFFFFFF), "red stop " + i);
        assertEquals(constant(src, "OK"), Obsidian.OK.getRGB() & 0xFFFFFF);
        assertEquals(constant(src, "WARN"), Obsidian.WARN.getRGB() & 0xFFFFFF);
        assertEquals(constant(src, "DANGER"), Obsidian.DANGER.getRGB() & 0xFFFFFF);
        assertEquals(constant(src, "INFO"), Obsidian.INFO.getRGB() & 0xFFFFFF);
        assertEquals(Obsidian.DANGER.getRGB(), LauncherTheme.DANGER.getRGB(), "the launcher's danger colour is the game's");
    }

    @Test
    void radiiAreTheGameRadiiInLauncherPixels() throws Exception {
        String src = tokens();
        Assumptions.assumeTrue(src != null, "game source not present");
        String[] names = {"R_XS", "R_SM", "R_MD", "R_LG", "R_XL"};
        int[] mine = {Obsidian.R_XS, Obsidian.R_SM, Obsidian.R_MD, Obsidian.R_LG, Obsidian.R_XL};
        for (int i = 0; i < names.length; i++)
            assertEquals(radius(src, names[i]) * Obsidian.DP, mine[i], 0.51, names[i]);
    }

    @Test
    void togglesPassNonTextContrast() {
        // WCAG 1.4.11: the off track's boundary (an n600 hairline) against a card, and the knob (n900) against the
        // track, are at least 3:1
        assertTrue(LauncherTheme.contrast(Obsidian.N600.getRGB() & 0xFFFFFF, Obsidian.N200.getRGB() & 0xFFFFFF) >= 3.0, "track boundary");
        assertTrue(LauncherTheme.contrast(Obsidian.N900.getRGB() & 0xFFFFFF, Obsidian.N400.getRGB() & 0xFFFFFF) >= 3.0, "knob");
        assertTrue(LauncherTheme.contrast(Obsidian.N700.getRGB() & 0xFFFFFF, Obsidian.N400.getRGB() & 0xFFFFFF) >= 1.9, "off glyph visible");
    }
}
