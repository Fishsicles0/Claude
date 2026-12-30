package net.evadeclient.clips.ui;

import net.evadeclient.clips.core.Ffmpeg;
import net.evadeclient.clips.core.Settings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Instant replay turning on with Minecraft (needs ffmpeg; skipped without it). */
class GameWatchTest {
    @TempDir Path dir;
    private App app;
    private int tries;
    private boolean windowOpen;

    @BeforeEach
    void open() {
        assumeTrue(Ffmpeg.available(), "ffmpeg isn't installed");
        Settings.overrideAppDir(dir.resolve("app"));
        Settings s = new Settings();
        s.clipsFolder = dir.resolve("clips").toString();
        s.showToast = false; s.playSound = false; s.controlServer = false; s.autoRecordSessions = false;
        app = new App(s);
        app.captureStarter = () -> { tries++; if (!windowOpen) throw new IOException(App.NEED_MINECRAFT); };
    }

    @AfterEach
    void close() {
        if (app != null) app.shutdown();
        Settings.overrideAppDir(null);
    }

    /** Minecraft's process runs for a while before its window opens: the start that fails is tried again. */
    @Test
    void keepsTryingUntilTheWindowOpens() throws Exception {
        long t = 1_000_000;
        app.gameStep(true, t);
        assertEquals(1, tries);
        for (int i = 1; i <= 10; i++) app.gameStep(true, t += 3000);
        int early = tries;
        assertTrue(early >= 3 && early <= 6, "tried " + early + " times in 30 s (more would keep the PC busy)");
        windowOpen = true;
        for (int i = 1; i <= 21; i++) app.gameStep(true, t += 3000);
        assertTrue(tries > early, "instant replay never turned on once the window was open");
    }

    /** Switched off by hand, it stays off. */
    @Test
    void staysOffWhenSwitchedOff() throws Exception {
        app.settings.replayEnabled = false;
        for (int i = 0; i < 20; i++) app.gameStep(true, 1_000_000 + i * 3000L);
        assertEquals(0, tries);
    }

    /** A new session starts fresh: no waiting out the last one's back-off. */
    @Test
    void triesAtOnceInTheNextSession() throws Exception {
        long t = 1_000_000;
        for (int i = 0; i < 20; i++) app.gameStep(true, t += 3000);
        app.gameStep(false, t += 3000);
        int before = tries;
        app.gameStep(true, t += 3000);
        assertEquals(before + 1, tries);
    }
}
