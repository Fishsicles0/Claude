package net.evadeclient.clips.core;

import org.junit.jupiter.api.Test;

import java.awt.Rectangle;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CaptureSourceTest {
    private static final Rectangle LEFT = new Rectangle(-1920, 0, 1920, 1080), MAIN = new Rectangle(0, 0, 2560, 1440);

    @Test void recordsTheScreenMinecraftIsOnInWindowsOwnOrder() {
        assertEquals(1, CaptureSource.duplicationIndex(new Rectangle(100, 100, 1280, 720), List.of(LEFT, MAIN)));
        assertEquals(0, CaptureSource.duplicationIndex(new Rectangle(-1800, 50, 854, 480), List.of(LEFT, MAIN)));
        // mostly on the left one
        assertEquals(0, CaptureSource.duplicationIndex(new Rectangle(-900, 50, 1280, 720), List.of(LEFT, MAIN)));
    }

    @Test void anUnknownWindowMeansTheMainScreen() {
        assertEquals(1, CaptureSource.duplicationIndex(null, List.of(LEFT, MAIN)));
    }

    @Test void aScreenOnAnotherGraphicsCardIsNotSwappedForTheWrongOne() {
        assertEquals(-1, CaptureSource.duplicationIndex(new Rectangle(2600, 0, 1280, 720), List.of(LEFT, MAIN)));
    }

    private static Map<String, String> devices(String... names) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String n : names) m.put(n, n);
        return m;
    }

    @Test void theDefaultMicIsNeverTheDesktopSound() {
        assertNull(CaptureSource.pickMic(devices("Stereo Mix (Realtek(R) Audio)")));
        assertNull(CaptureSource.pickMic(devices("CABLE Output (VB-Audio Virtual Cable)")));
        assertEquals("Headset (WH-1000XM4)", CaptureSource.pickMic(devices("Stereo Mix (Realtek(R) Audio)", "Headset (WH-1000XM4)")));
        assertEquals("Microphone (USB Audio)", CaptureSource.pickMic(devices("Line In (Microsoft Bus)", "Microphone (USB Audio)")));
    }
}
