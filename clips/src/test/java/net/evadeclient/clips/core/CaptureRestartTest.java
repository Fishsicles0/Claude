package net.evadeclient.clips.core;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What happens to replays and recordings when capture has to restart (needs ffmpeg; skipped without it). */
class CaptureRestartTest {
    @TempDir Path dir;
    private Settings s;
    private Library lib;
    private CaptureEngine engine;

    @BeforeEach
    void open() {
        assumeTrue(Ffmpeg.available(), "ffmpeg isn't installed");
        s = new Settings();
        s.clipsFolder = dir.resolve("clips").toString();
        s.source = "test"; s.fps = 30; s.resolution = 720; s.codec = "h264"; s.quality = 1;
        s.recordSystemAudio = true; s.recordMic = true; s.recordVoice = false; s.micNoiseRemoval = false;
        s.replaySeconds = 20; s.hotkeySaveLong = "";
        s.playSound = false; s.showToast = false;
        lib = new Library(s);
        lib.load();
        engine = new CaptureEngine(s, lib);
    }

    @AfterEach
    void close() {
        if (engine != null) engine.shutdown();
        if (lib != null) lib.shutdown();
    }

    private static boolean until(long ms, BooleanSupplier ok) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (ok.getAsBoolean()) return true;
            Thread.sleep(50);
        }
        return ok.getAsBoolean();
    }

    /** Live with at least {@code secs} of footage. */
    private void fill(double secs) throws Exception {
        assertTrue(until(40_000, () -> engine.producing() && engine.bufferedSeconds() >= secs), "capture didn't get going");
    }

    /** Ends ffmpeg the hard way and waits until another one is live. */
    private void crash() throws Exception {
        Process old = engine.recorderProcess();
        old.destroyForcibly();
        assertTrue(until(20_000, () -> engine.recorderProcess() != null && engine.recorderProcess() != old && engine.producing()), "capture didn't come back");
    }

    /** Decodes the whole clip; returns what ffmpeg complained about (nothing for a sound file). */
    private String problems(Clip c) {
        return Ffmpeg.capture(List.of(Ffmpeg.ffmpeg(), "-hide_banner", "-nostdin", "-v", "error", "-i",
                c.path(lib.root()).toString(), "-map", "0", "-f", "null", "-"), 60).strip();
    }

    private static double[] streamLengths(Path p) {
        String out = Ffmpeg.capture(List.of(Ffmpeg.ffprobe(), "-v", "error", "-show_entries", "stream=duration", "-of", "csv=p=0", p.toString()), 20);
        return out.lines().filter(l -> !l.isBlank()).mapToDouble(l -> Double.parseDouble(l.replace(",", "").trim())).toArray();
    }

    @Test
    void aReplayKeepsWhatWasBufferedBeforeARestart() throws Exception {
        engine.start();
        fill(8);
        crash();
        Clip c = engine.saveReplay(10, "r", null);
        assertTrue(c.duration >= 8.5 && c.duration < 12, "replay right after a restart is " + c.duration + " s");
        assertEquals("", problems(c));
        double[] len = streamLengths(c.path(lib.root()));
        for (double d : len) assertEquals(len[0], d, 0.35, "sound and picture have the same length: " + java.util.Arrays.toString(len));
    }

    @Test
    void aReplayAcrossAChangeOfSizeAndTracksIsOneSoundClip() throws Exception {
        engine.start();
        fill(6);
        s.resolution = 1080;
        s.recordMic = false;
        engine.restart();
        assertTrue(until(20_000, engine::producing));
        Thread.sleep(1500);
        Clip c = engine.saveReplay(10, "r", null);
        assertTrue(c.duration >= 7, "replay is " + c.duration + " s");
        assertEquals("", problems(c));
        assertEquals(List.of("Game", "Mic"), c.trackNames);
        double[] len = streamLengths(c.path(lib.root()));
        for (double d : len) assertEquals(len[0], d, 0.35, "sound and picture have the same length: " + java.util.Arrays.toString(len));
    }

    @Test
    void aRecordingAcrossAChangeOfSizeIsOneSoundClip() throws Exception {
        engine.start();
        fill(2);
        Thread.sleep(4000); // a capture that dies in its first five seconds isn't restarted straight away
        engine.startRecording(null);
        Thread.sleep(4000);
        engine.addMarker("before");
        s.resolution = 1080;
        s.recordMic = false;
        crash();
        Thread.sleep(3000);
        engine.addMarker("after");
        Thread.sleep(1000);
        Clip c = engine.stopRecording();
        assertTrue(c.duration >= 7, "recording is " + c.duration + " s");
        assertEquals("", problems(c));
        assertEquals(List.of("Game", "Mic"), c.trackNames);
        assertEquals(2, c.markers.size());
        assertEquals(1.0, c.duration - c.markers.get(1), 1.2, "the second marker is a second from the end: " + c.markers + " of " + c.duration);
        assertEquals(1, lib.all().stream().filter(x -> x.kind == Clip.Kind.RECORDING).count());
    }

    @Test
    void stoppingDuringARestartStaysStopped() throws Exception {
        engine.start();
        fill(6);
        engine.recorderProcess().destroyForcibly();
        Thread.sleep(260);
        engine.stop();
        Thread.sleep(4000);
        assertFalse(engine.isLive(), "capture came back after it was stopped");
        assertNull(engine.recorderProcess());
    }

    @Test
    void aLostScreenOrSoundSourceIsSpottedInTheLog() {
        String screen = "[Parsed_ddagrab_0 @ 000002565227bb80] AcquireNextFrame failed: 887a0026\n"
                + "[Parsed_ddagrab_0 @ 000002565227bb80] EOF timestamp not reliable\n"
                + "[in#0/lavfi @ 0000025652264680] Error during demuxing: Generic error in an external library\n";
        assertTrue(CaptureEngine.accessLost(screen));
        assertEquals(0, CaptureEngine.endedInput(screen));
        assertEquals(2, CaptureEngine.endedInput("[in#2/f32le @ 0000015b63ddaa40] Error during demuxing: Error number -10055 occurred"));
        assertEquals(-1, CaptureEngine.endedInput("[in#0/lavfi @ 0000025652264680] 100 buffers queued in out_#0:0, something may be wrong.\n"));
        assertEquals(-1, CaptureEngine.endedInput(""));
    }

    @Test
    void aCaptureThatLosesItsScreenIsBackAtOnce() throws Exception {
        engine.start();
        fill(6);
        Process old = engine.recorderProcess();
        engine.testLog("[in#0/lavfi @ 0000025652264680] Error during demuxing: Generic error in an external library\n");
        assertTrue(until(2500, () -> engine.recorderProcess() != null && engine.recorderProcess() != old), "still waiting for the stall check");
        assertTrue(until(10_000, engine::producing));
        assertTrue(engine.bufferedSeconds() >= 6, "buffer after the restart: " + engine.bufferedSeconds());
    }

    /** Looking for new videos during a recording added the file being written as a clip of its own. */
    @Test
    void aScanDuringARecordingLeavesItAlone() throws Exception {
        engine.start();
        fill(2);
        engine.startRecording(null);
        Thread.sleep(3500);
        engine.pauseRecording();
        lib.rescan();
        assertEquals(0, lib.all().size(), "clips while paused");
        engine.resumeRecording();
        Thread.sleep(2500);
        lib.rescan();
        assertEquals(0, lib.all().size(), "clips while recording");
        assertNotNull(engine.stopRecording());
        lib.rescan();
        assertEquals(1, lib.all().size(), "clips afterwards");
    }

    /** Saving a long recording on a nearly full drive used to fill it to the last byte. */
    @Test
    void anMp4IsOnlyWrittenWhenItFits() {
        assertThrows(java.io.IOException.class, () -> Footage.checkSpace(5_000_000_000L, 1_000_000_000L));
        assertDoesNotThrow(() -> Footage.checkSpace(500_000_000L, 1_000_000_000L));
        assertDoesNotThrow(() -> Footage.checkSpace(5_000_000_000L, 0)); // a drive that doesn't say
    }
}
