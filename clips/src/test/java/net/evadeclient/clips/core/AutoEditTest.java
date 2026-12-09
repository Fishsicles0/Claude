package net.evadeclient.clips.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Auto-edit: a preset put on an automatic clip as it's saved. */
class AutoEditTest {
    private static Clip killClip(double... markers) {
        Clip c = new Clip();
        c.duration = 24;
        c.width = 1920;
        c.height = 1080;
        c.fps = 60;
        for (double m : markers) c.markers.add(m);
        return c;
    }

    @Test
    void killCamZoomGlidesInAtTheKill() {
        Clip c = killClip(20);
        assertTrue(EditPresets.autoEdit(EditPresets.byName("Kill cam zoom"), c));
        assertNotNull(c.edit);
        assertFalse(c.edit.isUntouched(c.duration));
        assertTrue(c.edit.zooms.stream().anyMatch(z -> z.zoom > 1.5 && Math.abs(z.t - 20) < 0.01), "zoomed in at the kill");
        assertTrue(c.tags.contains("auto-edited"));
    }

    @Test
    void sniperRampSlowsIntoTheKillAndKeepsTheClip() {
        Clip c = killClip(12);
        assertTrue(EditPresets.autoEdit(EditPresets.byName("sniper ramp"), c), "names match without case");
        assertTrue(c.edit.outputDuration() > c.duration, "slow motion makes it longer");
        assertTrue(c.edit.segments.stream().anyMatch(s -> s.speed < 0.5), "slowed right at the kill");
        assertFalse(c.edit.effects.isEmpty(), "hitmarker added");
    }

    @Test
    void markerOnlyPresetSkipsAClipWithoutMarkers() {
        Clip c = killClip();
        assertFalse(EditPresets.autoEdit(EditPresets.byName("Meme"), c));
        assertNull(c.edit);
        assertTrue(c.tags.isEmpty());
    }

    @Test
    void lookPresetAppliesWithoutMarkers() {
        Clip c = killClip();
        assertTrue(EditPresets.autoEdit(EditPresets.byName("Clean vertical"), c));
        assertEquals("9:16", c.edit.aspect);
    }

    @Test
    void unknownPresetDoesNothing() {
        Clip c = killClip(5);
        assertNull(EditPresets.byName("Not a preset"));
        assertFalse(EditPresets.autoEdit(null, c));
        assertNull(c.edit);
        assertEquals(List.of(), c.tags);
    }
}
