package net.evadeclient.clips;

import com.github.kwhat.jnativehook.NativeInputEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import net.evadeclient.clips.core.CaptureEngine;
import net.evadeclient.clips.core.CaptureSource;
import net.evadeclient.clips.core.LoopbackAudio;
import net.evadeclient.clips.core.ProcessMemory;
import net.evadeclient.clips.core.Clip;
import net.evadeclient.clips.core.EditSpec;
import net.evadeclient.clips.core.Exporter;
import net.evadeclient.clips.core.Ffmpeg;
import net.evadeclient.clips.core.GpuInfo;
import net.evadeclient.clips.core.Hotkeys;
import net.evadeclient.clips.core.Library;
import net.evadeclient.clips.core.Settings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * End-to-end check without a screen: captures ffmpeg's test pattern + tone through the real capture engine,
 * saves instant replays, records a session and runs every export preset, then verifies each file with ffprobe.
 * Regression checks for fixed bugs (capture recovery, hotkeys, Minecraft detection, the library index and storage
 * limit) and the Evade-Client-only rules run alongside; checks for features a build doesn't have yet print SKIP.
 */
final class SelfTest {
    private final List<String> failures = new ArrayList<>();
    private int passed;

    static int run(Path dir) throws Exception {
        return new SelfTest().go(dir);
    }

    /**
     * Pause / resume: the paused stretch is left out of the recording (one clip, joined), markers pressed while
     * paused are dropped, the clock stops while paused, and it works with the recording's own encoder too.
     */
    private void pauseTests(CaptureEngine engine, Settings s, Library lib) throws Exception {
        double savedRate = s.recordBitrateMbps;
        try {
            for (int own = 0; own < 2; own++) {
                s.recordBitrateMbps = own == 1 ? Math.max(1, s.replayBitrateMbps) + 3 : 0;
                String mode = own == 1 ? "own encoder" : "from the buffer";
                int before = lib.all().size();
                engine.startRecording("Minecraft");
                Thread.sleep(2600);
                engine.addMarker("A");
                Thread.sleep(400);
                boolean paused = engine.pauseRecording();
                double clockAtPause = engine.isRecordingPaused() ? engine.recordingSeconds() : -1;
                engine.addMarker("Gap");
                Thread.sleep(4000);
                double clockLater = engine.recordingSeconds();
                boolean resumed = engine.resumeRecording();
                Thread.sleep(2600);
                engine.addMarker("B");
                Thread.sleep(400);
                Clip rec = engine.stopRecording();
                int added = lib.all().size() - before;
                // 6 s recorded around a 4 s pause; segments are 1 s, so each stretch can carry ~1 s extra.
                check(paused && resumed && rec != null && rec.duration >= 5.2 && rec.duration <= 8.6 && added == 1,
                        String.format("pause leaves the paused part out (%s): 6 s recorded + 4 s paused → %.2f s, %d clip(s)", mode, rec == null ? 0 : rec.duration, added));
                check(rec != null && rec.markers.size() == 2 && "A".equals(rec.label(rec.markers.get(0))) && "B".equals(rec.label(rec.markers.get(1)))
                                && rec.markers.get(1) - rec.markers.get(0) > 1.8 && rec.markers.get(1) - rec.markers.get(0) < 4.6,
                        "markers stay in place across a pause and one pressed while paused is dropped (" + mode + ": " + (rec == null ? "-" : rec.markerLabels) + ")");
                check(clockAtPause > 2 && Math.abs(clockLater - clockAtPause) < 0.3,
                        String.format("the recording clock stops while paused (%s: %.1f s → %.1f s after 4 s paused)", mode, clockAtPause, clockLater));
            }
            // Stopping while paused saves what was recorded before the pause.
            s.recordBitrateMbps = 0;
            engine.startRecording("Minecraft");
            Thread.sleep(3000);
            engine.pauseRecording();
            Thread.sleep(1500);
            Clip rec = engine.stopRecording();
            check(rec != null && rec.duration >= 2.6 && rec.duration <= 5.2,
                    String.format("stopping a paused recording saves what came before the pause (%.2f s for 3 s)", rec == null ? 0 : rec.duration));
        } finally {
            s.recordBitrateMbps = savedRate;
        }
    }

    /** A filling disk: the recording is stopped and saved below 1 GB free, capture stops below 400 MB. */
    private void diskTests(CaptureEngine engine, Library lib) throws Exception {
        java.util.List<String> told = new java.util.concurrent.CopyOnWriteArrayList<>();
        engine.onDiskFull(told::add);
        try {
            int before = lib.all().size();
            engine.startRecording("Minecraft");
            Thread.sleep(2500);
            CaptureEngine.testFreeBytes = 800_000_000L;
            boolean stopped = waitFor(() -> !engine.isRecording(), 12_000);
            boolean saved = waitFor(() -> lib.all().size() == before + 1 && !told.isEmpty(), 10_000); // the notice follows the saved clip
            check(stopped && saved && engine.isLive() && told.size() == 1 && told.get(0).contains("Recording stopped and saved"),
                    "a nearly full disk stops and saves the recording while replay keeps running (" + (told.isEmpty() ? "no notice" : told.get(0)) + ")");
            CaptureEngine.testFreeBytes = 300_000_000L;
            boolean off = waitFor(() -> !engine.isLive() && told.size() >= 2, 15_000);
            check(off && told.size() == 2 && told.get(1).contains("Capture stopped"), "an almost full disk stops capture (" + told + ")");
        } finally {
            CaptureEngine.testFreeBytes = -1;
            engine.onDiskFull(null);
        }
    }

    /** Shrink to AV1 (here on the CPU with SVT-AV1, standing in for a GPU's AV1 encoder): smaller, every track kept. */
    private void av1ShrinkTest(Clip src, Library lib) throws Exception {
        if (!Ffmpeg.capture(List.of(Ffmpeg.ffmpeg(), "-hide_banner", "-encoders"), 10).contains(" libsvtav1 ")) {
            System.out.println("  SKIP  AV1 shrink (this ffmpeg has no SVT-AV1)");
            return;
        }
        Path copy = lib.metaDir().resolve("av1-src.mp4"), out = lib.metaDir().resolve("av1-out.mp4");
        Files.copy(src.path(lib.root()), copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Exporter.testShrinkEncoder = "libsvtav1";
        try {
            Path got = Exporter.shrink(copy, src, out, null, null);
            String codec = got == null ? "-" : Ffmpeg.capture(List.of(Ffmpeg.ffprobe(), "-v", "error", "-select_streams", "v:0",
                    "-show_entries", "stream=codec_name", "-of", "csv=p=0", got.toString()), 15).trim();
            String tracks = got == null ? "" : Ffmpeg.capture(List.of(Ffmpeg.ffprobe(), "-v", "error", "-select_streams", "a",
                    "-show_entries", "stream=index", "-of", "csv=p=0", got.toString()), 15).trim();
            int audio = tracks.isBlank() ? 0 : tracks.split("\\s+").length;
            double len = got == null ? 0 : Ffmpeg.probe(got).duration();
            check(got != null && codec.equals("av1") && audio == src.audioTracks && Math.abs(len - src.duration) < 0.3,
                    String.format("Shrink can use AV1: %s, %d of %d audio tracks, %.1f s of %.1f s, %s → %s",
                            codec, audio, src.audioTracks, len, src.duration, net.evadeclient.clips.ui.Theme.size(Files.size(copy)), got == null ? "-" : net.evadeclient.clips.ui.Theme.size(Files.size(got))));
        } finally {
            Exporter.testShrinkEncoder = null;
            Files.deleteIfExists(copy);
            Files.deleteIfExists(out);
        }
    }

    private void check(boolean ok, String what) {
        System.out.println((ok ? "  PASS  " : "  FAIL  ") + what);
        if (ok) passed++; else failures.add(what);
    }

    private int go(Path dir) throws Exception {
        if (Files.exists(dir)) try (var s = Files.walk(dir)) {
            s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
        Files.createDirectories(dir);
        Settings.overrideAppDir(dir.resolve("appdata"));
        Settings s = new Settings();
        s.clipsFolder = dir.resolve("clips").toString();
        s.source = "test";
        s.fps = 30;
        s.resolution = 720;
        s.replaySeconds = 10;
        s.replayLongSeconds = 10; // the second save key and Look back reach no further, so the buffer checks below stay at 10 s
        s.recordSystemAudio = true;
        s.recordMic = true;
        s.recordVoice = true;
        Ffmpeg.configure(s.ffmpegPath);
        check(Ffmpeg.available(), "ffmpeg + ffprobe found (" + Ffmpeg.ffmpeg() + ")");
        if (!Ffmpeg.available()) return finish();
        System.out.println("  encoders: " + Ffmpeg.workingEncoders());
        // -Dclips.selftest.memory=true: just the recorder memory checks (a minute instead of the whole run).
        if (Boolean.getBoolean("clips.selftest.memory")) {
            guard("recorder memory stays bounded", () -> memoryTests(dir));
            return finish();
        }
        // -Dclips.selftest.recovery=true: just the capture / recording-encoder recovery checks.
        if (Boolean.getBoolean("clips.selftest.recovery")) {
            captureRecoveryTests(dir);
            return finish();
        }

        Library lib = new Library(s);
        lib.load();
        CaptureEngine engine = new CaptureEngine(s, lib);
        engine.start();
        long t0 = System.currentTimeMillis();
        while (!engine.isLive() || System.currentTimeMillis() - t0 < 7000) Thread.sleep(200);
        engine.addMarker();
        Thread.sleep(2000);
        // level meters: the three test tones (game, mic, voice chat) each peak at about -21 dBFS
        var levels = engine.levels();
        check(levels.size() == 3 && levels.stream().allMatch(l -> Math.abs(l.peakDb() + 21) < 3)
                        && levels.stream().map(CaptureEngine.Level::track).toList().equals(List.of("Game", "Mic", "Voice chat")),
                "live level meters for each audio track (" + levels + ")");

        Clip replay = engine.saveReplay(5, "Test replay", "Minecraft");
        check(replay != null && Math.abs(replay.duration - 5) < 1.6, "instant replay saved, ~5 s (got " + (replay == null ? "-" : String.format("%.2f", replay.duration)) + ")");
        check(replay != null && replay.hasAudio && replay.height == 720, "replay has audio and is 720p");
        check(replay != null && replay.audioTracks == 3 && replay.trackNames.equals(List.of("Game", "Mic", "Voice chat")),
                "game, mic and voice chat are separate, named audio tracks (" + (replay == null ? "-" : replay.trackNames) + ")");
        check(replay != null && replay.markers.size() == 1 && Math.abs(replay.markers.get(0) - (replay.duration - 2.5)) < 1.2,
                "marker pressed 2 s before saving lands ~2 s from the end (" + (replay == null ? "-" : replay.markers) + ")");

        // look back: the whole buffer (here up to its 10 s) comes out as one clip; untouched it's discarded on leaving
        // the editor, trimmed it's kept
        double buffered = engine.bufferedSeconds();
        Clip look = engine.saveReplay((int) Math.ceil(buffered), "Look back", "Minecraft");
        boolean fresh = net.evadeclient.clips.ui.App.untouched(look);
        look.edit = EditSpec.whole(look.duration);
        boolean whole = net.evadeclient.clips.ui.App.untouched(look);
        look.edit.splitAt(look.duration / 2);
        look.edit.segments.remove(0);
        boolean trimmed = !net.evadeclient.clips.ui.App.untouched(look);
        check(look.duration >= 8 && look.duration <= buffered + 1.5 && fresh && whole && trimmed,
                String.format(java.util.Locale.ROOT, "look back: the whole buffer (%.1f s of %.1f s buffered) opens as one clip, kept only once trimmed", look.duration, buffered));
        lib.delete(List.of(look));

        // The screenshot key: a full-size still of the live capture, as a PNG.
        Path still = engine.snapshot(dir.resolve("stills"), "Still");
        java.awt.image.BufferedImage stillImg = javax.imageio.ImageIO.read(still.toFile());
        check(stillImg != null && stillImg.getWidth() == 1280 && stillImg.getHeight() == 720,
                "screenshot key saves a full-size still of the game (" + (stillImg == null ? "unreadable" : stillImg.getWidth() + "x" + stillImg.getHeight()) + ")");

        // Mic noise removal: a spoken sentence over steady noise keeps its voice, and the noise between words drops.
        micNoiseTest(dir);

        // YouTube chapters: markers become chapters at their times in the edit; cut parts' markers are dropped.
        {
            Clip ch = new Clip();
            ch.duration = 120;
            ch.markers = new ArrayList<>(List.of(3.0, 30.0, 35.0, 50.0, 70.0, 100.0));
            ch.markerLabels.put(Clip.key(3.0), "Spawn");
            ch.markerLabels.put(Clip.key(30.0), "Kill Steve");
            ch.markerLabels.put(Clip.key(70.0), "Triple kill");
            EditSpec ce = EditSpec.whole(120);
            ce.splitAt(45); ce.splitAt(55);
            ce.segments.remove(1);                       // 45..55 cut: the 50 s marker goes, later ones move 10 s earlier
            var chs = Exporter.youtubeChapters(ch, ce);
            String want = "0:00 Spawn\n0:30 Kill Steve\n1:00 Triple kill\n1:30 Marker 6";
            var few = Exporter.youtubeChapters(ch, EditSpec.whole(25));
            check(chs.problem() == null && want.equals(chs.text()) && few.problem() != null,
                    "YouTube chapters from markers follow the edit (" + chs.text().replace("\n", " | ") + ")");
        }

        // The second save key and Look back: the buffer keeps the longest of them, and nothing when replay is off.
        {
            Settings b = new Settings();
            b.replaySeconds = 30; b.replayLongSeconds = 120; b.hotkeySaveLong = "Shift+F8"; b.lookBackSeconds = 0;
            int both = b.bufferSeconds();
            b.lookBackSeconds = 1800;
            int lookLong = b.bufferSeconds();
            b.lookBackSeconds = 0; b.hotkeySaveLong = "";
            int noLong = b.bufferSeconds();
            b.replayEnabled = false;
            int off = b.bufferSeconds();
            check(both == 120 && lookLong == 1800 && noLong == 30 && off == 0,
                    "replay buffer keeps the longest of the save key, the second key and Look back (" + both + "/" + lookLong + "/" + noLong + "/" + off + ")");
        }

        engine.addMarker("Kill Steve");
        Clip named = engine.saveReplay(3, null, null);
        check(named.markers.stream().anyMatch(m -> "Kill Steve".equals(named.label(m))), "event marker keeps its name in the saved replay (" + named.markerLabels + ")");
        Clip longer = engine.saveReplay(60, null, null);
        check(longer.duration >= 9 && longer.duration <= 12.5, "replay is capped at the buffer length (" + String.format("%.2f", longer.duration) + " s)");

        long tp = System.currentTimeMillis();
        Clip post = engine.saveReplay(4, 2, "Post-roll", null);
        check(Math.abs(post.duration - 6) < 1.6 && System.currentTimeMillis() - tp >= 2000,
                "post-roll: 4 s before + 2 s after the key = ~6 s (got " + String.format("%.2f", post.duration) + ")");

        // Local API (what Evade Client calls).
        net.evadeclient.clips.core.ControlServer api = new net.evadeclient.clips.core.ControlServer();
        int port = 47000 + (int) (Math.random() * 900);
        api.start(port, new net.evadeclient.clips.core.ControlServer.Handler() {
            public java.util.Map<String, Object> status() { return java.util.Map.of("state", "live"); }
            public java.util.Map<String, Object> clip(int sec, int after, String title, String game, String tag) throws Exception {
                Clip c = engine.saveReplay(sec, after, title, game);
                if (tag != null) c.tags.add(tag);
                return java.util.Map.of("ok", true, "id", c.id);
            }
            public java.util.Map<String, Object> record(String a, String g) { return java.util.Map.of(); }
            public void marker() {}
            volatile boolean recording = true;
            int quitCalls;
            public boolean quit() { quitCalls++; boolean ok = !recording; recording = false; return ok; }
            public java.util.Map<String, Object> importFile(Path f, String title) {
                var added = lib.importFiles(List.of(f), false);
                if (!added.isEmpty() && title != null) { added.get(0).title = title; lib.update(added.get(0)); }
                return java.util.Map.of("ok", !added.isEmpty(), "id", added.isEmpty() ? "" : added.get(0).id);
            }
        });
        var http = java.net.http.HttpClient.newHttpClient();
        java.util.function.Function<String, java.net.http.HttpResponse<String>> callApi = path -> {
            try {
                return http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + path))
                        .POST(java.net.http.HttpRequest.BodyPublishers.noBody()).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            } catch (Exception e) { throw new RuntimeException(e); }
        };
        var res = callApi.apply("/clip?seconds=3&title=Kill%20Steve&tag=kill&client=evade");
        check(res.statusCode() == 200 && res.body().contains("\"ok\":true"), "API /clip from Evade Client saves a titled clip (" + res.statusCode() + ")");
        // Evade Clips only works with Evade Client: other programs can't save, record, mark or import.
        List<String> refused = new ArrayList<>();
        for (String path : List.of("/clip?seconds=3", "/clip?seconds=3&client=other", "/record/start", "/record/toggle", "/marker?label=x", "/import?path=x"))
            if (callApi.apply(path).statusCode() != 403 || !callApi.apply(path).body().contains("Evade Client")) refused.add(path);
        var status = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/status")).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        check(refused.isEmpty() && status.statusCode() == 200,
                "API refuses /clip, /record, /marker and /import without client=evade (403), /status stays open"
                        + (refused.isEmpty() ? "" : " (not refused: " + refused + ")"));
        var blocked = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/clip"))
                .header("Origin", "https://evil.example").POST(java.net.http.HttpRequest.BodyPublishers.noBody()).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        check(blocked.statusCode() == 403, "API refuses requests from web pages");
        // a replay render from Evade Client goes into the library; anything that isn't a video is refused
        Path render = dir.resolve("replay-render.mp4");
        Ffmpeg.run(List.of("-y", "-f", "lavfi", "-i", "testsrc2=s=640x360:r=30:d=2", "-c:v", "libx264", "-preset", "ultrafast", render.toString()));
        java.util.function.Function<String, java.net.http.HttpResponse<String>> imp = path -> {
            try {
                return http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/import?path="
                        + java.net.URLEncoder.encode(path, java.nio.charset.StandardCharsets.UTF_8) + "&title=Replay%20render&client=evade"))
                        .POST(java.net.http.HttpRequest.BodyPublishers.noBody()).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            } catch (Exception e) { throw new RuntimeException(e); }
        };
        var imported = imp.apply(render.toString());
        var bad = imp.apply(dir.resolve("settings.json").toString());
        check(imported.statusCode() == 200 && imported.body().contains("\"ok\":true") && lib.all().stream().anyMatch(c -> "Replay render".equals(c.title)) && bad.statusCode() == 400,
                "API /import adds a replay render to the library and refuses non-videos (" + imported.statusCode() + "/" + bad.statusCode() + ")");
        // the installer asks Evade Clips to quit before updating it: refused mid-recording, then accepted
        int whileRecording = callApi.apply("/quit").statusCode(), afterwards = callApi.apply("/quit").statusCode();
        check(whileRecording == 409 && afterwards == 200, "API /quit (for the installer) is refused during a recording (" + whileRecording + "), then accepted (" + afterwards + ")");
        api.stop();

        // Newer ffmpeg builds (the current Windows release builds) refuse -thread_queue_size on an input, and capture
        // never started ("cannot be applied to input url ddagrab=..."). A stand-in that refuses it the same way:
        // Clips must notice and leave it out; with the real ffmpeg it keeps using it.
        if (!Ffmpeg.WINDOWS) {
            String real = Ffmpeg.ffmpeg();
            Path fake = dir.resolve("ffmpeg-new").resolve("ffmpeg");
            java.nio.file.Files.createDirectories(fake.getParent());
            java.nio.file.Files.writeString(fake, "#!/bin/sh\nfor a in \"$@\"; do\n  if [ \"$a\" = -thread_queue_size ]; then q=1; fi\n"
                    + "  if [ \"$a\" = -i ] && [ -n \"$q\" ]; then echo 'Option thread_queue_size (set the maximum number of queued packets per stream on the muxer) cannot be applied to input url x' >&2; exit 1; fi\n"
                    + "done\nexec '" + real + "' \"$@\"\n");
            fake.toFile().setExecutable(true);
            Ffmpeg.configure(fake.toString());
            boolean newer = Ffmpeg.inputThreadQueue();
            Ffmpeg.configure("");
            boolean usual = Ffmpeg.inputThreadQueue();
            check(!newer && usual, "capture works with newer ffmpeg builds: -thread_queue_size only where ffmpeg takes it on inputs (newer: " + newer + ", this one: " + usual + ")");
        }

        speakerTests(dir);
        eventTests();
        playbackClockTests();
        voiceTests(dir);

        CaptureEngine.Health health = engine.health();
        check(health != null && health.fps() >= health.targetFps() * 0.8 && health.repeatedPercent() >= 0 && health.repeatedPercent() < 15
                        && health.mbPerMin() > 0 && health.freeBytes() > 0 && health.verdict().equals("Smooth"),
                "capture health is measured: " + (health == null ? "none" : health.verdict() + " · " + net.evadeclient.clips.ui.RecordPanel.healthLine(health)));
        engine.startRecording("Minecraft");
        Thread.sleep(1500);
        engine.addMarker("ACE");
        Thread.sleep(2500);
        Clip rec = engine.stopRecording();
        // Recordings start and end on 1 s segment boundaries (crash-safe, no re-encode): 4 s of recording is 4-6 s.
        check(rec != null && rec.kind == Clip.Kind.RECORDING && rec.duration >= 3.8 && rec.duration <= 6.3,
                "recording saved as MP4, 4 s pressed → 4-6 s on 1 s boundaries (got " + (rec == null ? "-" : String.format("%.2f", rec.duration)) + ")");
        check(rec != null && rec.markers.size() == 1 && "ACE".equals(rec.label(rec.markers.get(0))),
                "recording kept its named marker (" + (rec == null ? "-" : rec.markerLabels) + ")");
        Clip afterRec = engine.saveReplay(3, null, null);
        check(afterRec != null, "replay buffer kept running during and after the recording");
        diskTests(engine, lib);
        pauseTests(engine, s, lib);
        av1ShrinkTest(longer, lib);
        engine.shutdown();

        // Thumbnails are made in the background.
        long tw = System.currentTimeMillis();
        while (System.currentTimeMillis() - tw < 20000 && !(Files.exists(lib.thumb(replay)) && Files.exists(lib.strip(replay)))) Thread.sleep(200);
        check(Files.exists(lib.thumb(replay)) && Files.exists(lib.strip(replay)), "thumbnail + hover strip generated");

        // Library persistence.
        Library again = new Library(s);
        again.load();
        check(again.all().size() == lib.all().size() && again.get(replay.id) != null, "library index reloads (" + again.all().size() + " clips)");

        // Exports.
        Clip src = longer;
        EditSpec e = EditSpec.whole(src.duration);
        e.splitAt(3);
        e.splitAt(5);
        e.segments.remove(1);           // cut 3..5
        e.segments.get(1).speed = 0.5;  // slow-mo the rest
        e.titleText = "Clutch 1v3";
        e.fadeIn = 0.3;
        e.fadeOut = 0.5;
        double expected = e.outputDuration();
        for (Exporter.Preset p : Exporter.Preset.values()) {
            EditSpec spec = p == Exporter.Preset.QUICK_TRIM ? simpleTrim(src) : e;
            Exporter.Options o = new Exporter.Options();
            o.preset = p;
            Path out = Exporter.outputFor(lib, src, p);
            long t = System.currentTimeMillis();
            try {
                Exporter.export(src.path(lib.root()), src, spec, o, out, null, null);
                Ffmpeg.MediaInfo info = Ffmpeg.probe(out);
                double want = spec.outputDuration();
                String sz = String.format("%dx%d %.2fs %.1f MB in %.1fs", info.width(), info.height(), info.duration(),
                        Files.size(out) / 1e6, (System.currentTimeMillis() - t) / 1000.0);
                boolean ok = Math.abs(info.duration() - want) < (p == Exporter.Preset.QUICK_TRIM ? 1.2 : 0.4);
                if (p == Exporter.Preset.SHORTS) ok &= info.width() == 1080 && info.height() == 1920;
                if (p == Exporter.Preset.DISCORD) ok &= Files.size(out) <= 10_000_000;
                if (p == Exporter.Preset.GIF) ok &= info.width() == 480;
                if (p != Exporter.Preset.GIF) ok &= info.hasAudio();
                check(ok, "export " + p.label + ": " + sz + " (want " + String.format("%.2f", want) + " s)");
                if (p == Exporter.Preset.SOURCE) lib.addNew(out, Clip.Kind.EXPORT, null, null, null, src.id);
            } catch (Exception ex) {
                check(false, "export " + p.label + ": " + ex.getMessage());
            }
        }
        // Vertical crop (not blurred) keeps the chosen part of the frame.
        EditSpec v = EditSpec.whole(src.duration);
        v.aspect = "9:16";
        v.fitMode = "crop";
        v.cropX = 0;
        Exporter.Options o = new Exporter.Options();
        o.preset = Exporter.Preset.YOUTUBE;
        Path vout = Library.unique(lib.folder(Clip.Kind.EXPORT), "vertical-crop.mp4");
        Exporter.export(src.path(lib.root()), src, v, o, vout, null, null);
        Ffmpeg.MediaInfo vi = Ffmpeg.probe(vout);
        check(vi.width() == 404 && vi.height() == 720, "9:16 crop of a 720p clip is 404x720 (got " + vi.width() + "x" + vi.height() + ")");
        System.out.println("  expected edited duration " + String.format("%.2f", expected));

        // Mic muted in the edit: the export keeps one mixed track.
        EditSpec quiet = EditSpec.whole(src.duration);
        quiet.micVolume = 0;
        Exporter.Options so = new Exporter.Options();
        so.preset = Exporter.Preset.SOURCE;
        Path qout = Library.unique(lib.folder(Clip.Kind.EXPORT), "mic-muted.mp4");
        Exporter.export(src.path(lib.root()), src, quiet, so, qout, null, null);
        Ffmpeg.MediaInfo qi = Ffmpeg.probe(qout);
        check(qi.audioTracks() == 1 && Math.abs(qi.duration() - src.duration) < 0.4, "export mixes game + mic + voice chat (mic muted) into one track");

        // Captions + effect: compare a frame with and without them.
        EditSpec plain = EditSpec.whole(src.duration);
        plain.segments.get(0).end = 6;
        EditSpec styled = plain.copy();
        styled.effect = "bw";
        styled.voiceVolume = 0;
        styled.captions.add(new EditSpec.Caption("when the clutch hits", 1, 3, "top", "meme"));
        styled.captions.add(new EditSpec.Caption("subtitle text", 4, 5.5, "bottom", "subtitle"));
        Path pa = Library.unique(lib.folder(Clip.Kind.EXPORT), "plain.mp4"), pb = Library.unique(lib.folder(Clip.Kind.EXPORT), "styled.mp4");
        Exporter.export(src.path(lib.root()), src, plain, so, pa, null, null);
        Exporter.export(src.path(lib.root()), src, styled, so, pb, null, null);
        java.awt.image.BufferedImage fa = frame(pa, 2.0, dir), fb = frame(pb, 2.0, dir), fb2 = frame(pb, 3.5, dir);
        int h = fa.getHeight(), w = fa.getWidth();
        double capNow = whiteShare(fb, 0, (int) (h * 0.2)), capOff = whiteShare(fb2, 0, (int) (h * 0.2)), capPlain = whiteShare(fa, 0, (int) (h * 0.2));
        check(capNow > capPlain + 0.03 && capOff < capNow - 0.03,
                String.format("meme caption is on screen from 1-3 s only (white in top band: %.0f%% at 2 s vs %.0f%% at 3.5 s)", capNow * 100, capOff * 100));
        int colored = 0, total = 0;
        for (int y = (int) (h * 0.3); y < h * 0.7; y += 4) for (int x = 0; x < w; x += 4) {
            int rgb = fb.getRGB(x, y), r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
            total++;
            if (Math.max(Math.abs(r - g), Math.max(Math.abs(g - b), Math.abs(r - b))) > 12) colored++;
        }
        check(colored < total * 0.02, "black & white effect removes color (" + colored + "/" + total + " colored samples)");

        // Highlights: quiet noise with three loud bursts.
        Path noisy = dir.resolve("noisy.mp4");
        Ffmpeg.run(List.of("-f", "lavfi", "-i", "color=c=gray:s=320x180:r=15:d=60", "-f", "lavfi", "-i",
                "anoisesrc=a=0.02:d=60:r=48000", "-af", "volume='if(between(t,10,10.8)+between(t,30,31)+between(t,47,47.6),25,1)':eval=frame",
                "-shortest", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", noisy.toString()));
        var moments = net.evadeclient.clips.core.Highlights.detect(noisy, 60, 0, null);
        List<Double> times = moments.stream().map(net.evadeclient.clips.core.Highlights.Moment::time).toList();
        boolean hl = moments.size() == 3 && Math.abs(times.get(0) - 10.4) < 1.2 && Math.abs(times.get(1) - 30.5) < 1.2 && Math.abs(times.get(2) - 47.3) < 1.2;
        check(hl, "highlight detection finds the 3 loud moments at ~10, ~30, ~47 s (got " + times + ")");
        EditSpec reel = net.evadeclient.clips.core.Highlights.cut(moments, 60, 5, 3);
        check(reel.segments.size() == 3 && Math.abs(reel.outputDuration() - 24) < 1, "highlight reel keeps 8 s around each (" + String.format("%.1f", reel.outputDuration()) + " s)");

        // Montage of a 2-track 720p clip and a different-sized vertical clip.
        Clip vert = lib.addNew(vout, Clip.Kind.EXPORT, "vertical", null, null, null);
        List<Clip> mclips = List.of(replay, vert, rec);
        double want = 0;
        for (Clip c : mclips) want += (c.edit != null ? c.edit : EditSpec.whole(c.duration)).outputDuration();
        Path mout = Library.unique(lib.folder(Clip.Kind.EXPORT), "montage.mp4");
        Exporter.Options mo = new Exporter.Options();
        mo.preset = Exporter.Preset.YOUTUBE;
        Exporter.montage(mclips, lib.root(), mo, mout, null, null);
        Ffmpeg.MediaInfo mi = Ffmpeg.probe(mout);
        // Exactly one audio stream, the default one, as long as the video: an unused mixer output must not end up in
        // the file as a stray track that players pick instead of the real mix.
        var mstreams = RegressionSupport.audioStreams(mout);
        boolean oneMix = mi.audioTracks() == 1 && mstreams.size() == 1 && mstreams.get(0).isDefault()
                && Math.abs(mstreams.get(0).duration() - want) < 0.6;
        check(mi.width() == 1280 && mi.height() == 720 && Math.abs(mi.duration() - want) < 0.6 && oneMix,
                "montage of 3 clips: " + mi.width() + "x" + mi.height() + " " + String.format("%.2f", mi.duration()) + " s, "
                        + mstreams.size() + " audio stream" + (mstreams.size() == 1 ? "" : "s") + " (want 1, default, "
                        + String.format("%.2f", want) + " s; got " + mstreams + ")");
        recapTests(lib, replay);
        upgradeTests(lib, dir, src);
        shareTests(lib, dir);
        regressionTests(dir);
        // the editor's creative tools (ramps, layouts, zoom, effects, captions, presets, project export)
        System.setProperty("clips.editTestOwnAppDir", "true");
        int editFailures = EditTests.run(dir.resolve("edit"));
        check(editFailures == 0, "editor tools: " + (editFailures == 0 ? "all edit checks passed" : editFailures + " edit checks failed"));
        lib.shutdown();
        return finish();
    }

    /** Session recap: picks today's automatic clips in order, captions them, and builds a vertical cut. */
    private void recapTests(Library lib, Clip replay) throws Exception {
        long now = System.currentTimeMillis(), today = net.evadeclient.clips.core.SessionRecap.startOfToday();
        Clip a = new Clip(), b = new Clip(), old = new Clip(), manual = new Clip(), rec = new Clip();
        for (Clip c : List.of(a, b, old, manual, rec)) { c.file = "x.mp4"; c.duration = 5; c.kind = Clip.Kind.REPLAY; }
        a.tags.add("kill"); a.title = "Triple kill · play.example.net"; a.created = Math.max(today, now - 2000);
        b.tags.add("win"); b.title = "Win · play.example.net"; b.created = Math.max(today, now - 3000);
        old.tags.add("kill"); old.created = today - 1000;
        manual.created = now; // saved by hand: not in a recap
        rec.tags.add("kill"); rec.kind = Clip.Kind.RECORDING; rec.created = now;
        var picked = net.evadeclient.clips.core.SessionRecap.pick(List.of(a, b, old, manual, rec), today);
        check(picked.equals(List.of(b, a)), "recap picks today's automatic clips, oldest first (got " + picked.size() + ")");
        check(net.evadeclient.clips.core.SessionRecap.caption(a).equals("Triple kill"), "recap caption drops the server name");
        var spec = net.evadeclient.clips.core.SessionRecap.captions(List.of(b, a), 10);
        check(spec.captions.size() == 2 && Math.abs(spec.captions.get(1).start - 5) < 0.01 && spec.captions.get(0).text.equals("Win"),
                "recap captions start where each clip starts");
        if (replay == null) return;
        boolean hadTag = replay.tags.contains("kill");
        if (!hadTag) replay.tags.add("kill");
        Path out = Library.unique(lib.folder(Clip.Kind.EXPORT), "recap.mp4");
        net.evadeclient.clips.core.SessionRecap.build(List.of(replay), lib.root(), true, out, null, null);
        Ffmpeg.MediaInfo ri = Ffmpeg.probe(out);
        double want = (replay.edit != null ? replay.edit : EditSpec.whole(replay.duration)).outputDuration();
        check(ri.width() == 1080 && ri.height() == 1920 && Math.abs(ri.duration() - want) < 0.6 && ri.hasAudio(),
                "vertical session recap: " + ri.width() + "x" + ri.height() + " " + String.format("%.2f", ri.duration()) + " s (want 1080x1920, "
                        + String.format("%.2f", want) + " s, with sound)");
        if (!hadTag) replay.tags.remove("kill");
    }

    /**
     * The player's clock with a Windows-like sound card: its position moves in 20 ms steps and starts 150 ms after
     * the picture. A 60 fps clip must still come out as evenly spaced frames (it used to come out in bunches), and a
     * real stall of the sound must still be caught up at once.
     */
    private void playbackClockTests() {
        var sc = new net.evadeclient.clips.ui.VideoPlayer.SmoothClock(0, 1, 0);
        sc.restart(0, 0);
        List<Double> shown = new java.util.ArrayList<>();
        double next = 0, stepMs = 20, lateMs = 150;
        for (long us = 0; us <= 4_000_000 && shown.size() < 200; us += 500) {
            double wall = us / 1e6;
            // the card's reported position: nothing until it starts, then only in 20 ms steps
            double audio = wall * 1000 < lateMs ? Double.NaN : Math.floor((wall * 1000 - lateMs) / stepMs) * stepMs / 1000;
            double clock = sc.now(audio, us * 1000L);
            if (clock >= next) { shown.add(wall); next += 1 / 60.0; }
        }
        // spacing of frames after the sound has settled (from 0.5 s)
        List<Double> gaps = new java.util.ArrayList<>();
        for (int i = 1; i < shown.size(); i++) if (shown.get(i - 1) > 0.5) gaps.add((shown.get(i) - shown.get(i - 1)) * 1000);
        double worst = gaps.stream().mapToDouble(g -> Math.abs(g - 1000 / 60.0)).max().orElse(99);
        check(!gaps.isEmpty() && worst < 2.5,
                "playback stays smooth with a jumpy, late sound card: 60 fps frames " + Math.round(1000 / 60.0 * 10) / 10.0
                        + " ms apart, at most " + Math.round(worst * 10) / 10.0 + " ms off (" + gaps.size() + " frames)");
        // A stall: the sound jumps 0.5 s ahead; the clock follows at once.
        var st = new net.evadeclient.clips.ui.VideoPlayer.SmoothClock(0, 1, 0);
        st.now(0, 0);
        st.now(1.0, 1_000_000_000L);
        double after = st.now(1.5, 1_001_000_000L);
        check(Math.abs(after - 1.5) < 0.01, "a real jump in the sound is followed at once (clock " + Math.round(after * 1000) / 1000.0 + " s, sound 1.5 s)");
    }

    private void eventTests() throws Exception {
        List<String> saved = new java.util.concurrent.CopyOnWriteArrayList<>();
        var clipper = new net.evadeclient.clips.events.AutoClipper((sec, title, game, tags) -> saved.add(game + "|" + title + "|" + tags + "|" + sec));
        List<String> marks = new java.util.concurrent.CopyOnWriteArrayList<>();
        clipper.onMarker = marks::add;
        // Events close together become one clip, titled after the most important one.
        clipper.after = 1;
        clipper.event("Minecraft", "Kill Steve", "kill", 1);
        clipper.event("Minecraft", "Double kill", "multikill", 2);
        clipper.event("Minecraft", "Totem pop", "totem", 0);
        Thread.sleep(1600);
        check(saved.size() == 1 && saved.get(0).startsWith("Minecraft|Double kill|kill,multikill,totem|"),
                "Minecraft events close together become one clip named after the best one (" + saved + ")");
        check(marks.equals(List.of("Kill Steve", "Double kill", "Totem pop")), "every event drops a named marker (" + marks + ")");
        saved.clear();
        marks.clear();
        clipper.mark("Death");
        Thread.sleep(300);
        check(saved.isEmpty() && marks.equals(List.of("Death")), "a death is a timeline marker, not a clip (" + marks + ")");
        clipper.shutdown();

        // Game detection: Minecraft clients only; every other program (other games included) is ignored.
        String[][] cases = {
                {"C:\\Program Files\\Java\\bin\\javaw.exe", "-cp x net.fabricmc.loader.impl.launch.knot.KnotClient --gameDir C:\\evade", "Minecraft"},
                {"/usr/lib/jvm/java-21/bin/java", "-cp x net.minecraft.client.main.Main --assetsDir a", "Minecraft"},
                {"C:\\Users\\me\\AppData\\Roaming\\.minecraft\\runtime\\java-runtime-delta\\windows-x64\\java-runtime-delta\\bin\\javaw.exe", "", "Minecraft"},
                {"C:\\Program Files (x86)\\Steam\\steamapps\\common\\Some Shooter\\bin\\win64\\shooter.exe", "", null},
                {"D:\\SteamLibrary\\steamapps\\common\\Indie Game\\Ship\\Indie.exe", "", null},
                {"C:\\Program Files\\Epic Games\\Other Game\\Binaries\\Win64\\OtherGame-Win64-Shipping.exe", "", null},
                {"C:\\Program Files\\WindowsApps\\Microsoft.MinecraftUWP_1.21.0.0_x64__8wekyb3d8bbwe\\Minecraft.Windows.exe", "", null},
                {"C:\\Program Files (x86)\\Steam\\steam.exe", "", null},
                {"C:\\Program Files\\Java\\bin\\java.exe", "-jar idea.jar", null},
                {"/usr/lib/jvm/java-21-openjdk/bin/java", "-Xmx4G -Xms1G -jar minecraft_server.1.21.1.jar nogui", null},
                {"/usr/bin/firefox", "", null}};
        List<String> wrong = new ArrayList<>();
        for (String[] c : cases) {
            String got = net.evadeclient.clips.core.GameDetector.identify(c[0], c[1]);
            if (!java.util.Objects.equals(got, c[2])) wrong.add(Path.of(c[0].replace('\\', '/')).getFileName() + " → " + got);
        }
        check(wrong.isEmpty(), "game detection finds Minecraft clients only; other games, servers and apps are ignored ("
                + (cases.length - wrong.size()) + "/" + cases.length + (wrong.isEmpty() ? ")" : "; wrong: " + wrong + ")"));

        // Voice chat: the top Discord process is picked (not one of its helpers); nothing when no chat app runs.
        {
            String d = "C:\\Users\\me\\AppData\\Local\\Discord\\app-1.0.9200\\Discord.exe";
            var procs = List.of(new net.evadeclient.clips.core.GameDetector.Proc(10, 1, "C:\\Windows\\explorer.exe"),
                    new net.evadeclient.clips.core.GameDetector.Proc(31, 30, d), new net.evadeclient.clips.core.GameDetector.Proc(30, 10, d),
                    new net.evadeclient.clips.core.GameDetector.Proc(32, 30, d), new net.evadeclient.clips.core.GameDetector.Proc(40, 10, "C:\\Program Files\\Mumble\\mumble.exe"));
            var va = net.evadeclient.clips.core.GameDetector.voiceApp(procs);
            var noneVa = net.evadeclient.clips.core.GameDetector.voiceApp(List.of(new net.evadeclient.clips.core.GameDetector.Proc(10, 1, "C:\\Windows\\explorer.exe")));
            check(va.isPresent() && va.get().pid() == 30 && va.get().name().equals("Discord") && noneVa.isEmpty(),
                    "voice chat app found by itself: Discord's top process (pid " + va.map(v -> v.pid()).orElse(-1L) + ", want 30), none without a chat app");
        }

        // Live: a Minecraft client process is found among the running processes; a game from a Steam library isn't.
        Path fake = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "evadeclips-detect", "steamapps", "common", "Test Arena"));
        Path bin = fake.resolve("TestArena");
        Files.copy(Path.of("/bin/sleep"), bin, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        bin.toFile().setExecutable(true);
        Process other = new ProcessBuilder(bin.toString(), "20").start();
        Thread.sleep(500);
        var none = net.evadeclient.clips.core.GameDetector.detect();
        Path javaBin = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "evadeclips-detect", "jre", "bin")).resolve("java");
        Files.copy(Path.of("/bin/bash"), javaBin, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        javaBin.toFile().setExecutable(true);
        // "sleep 20; true" keeps the shell itself running (a lone command would replace it).
        Process mc = new ProcessBuilder(javaBin.toString(), "-c", "sleep 20; true", "net.fabricmc.loader.impl.launch.knot.KnotClient", "--gameDir", "evadeclient").start();
        Thread.sleep(500);
        var found = net.evadeclient.clips.core.GameDetector.detect();
        mc.descendants().forEach(ProcessHandle::destroyForcibly);
        mc.destroyForcibly();
        other.destroyForcibly();
        check(none.isEmpty() && found.isPresent() && found.get().name().equals("Minecraft") && found.get().pid() == mc.pid(),
                "game detection finds a running Minecraft client and ignores other games (other game: " + none.map(Object::toString).orElse("none")
                        + ", Minecraft: " + found.map(Object::toString).orElse("none") + ")");

        // Windows hides command lines: a game Evade Client reported (its process id) counts while that process runs.
        Process hidden = new ProcessBuilder("sleep", "20").start();
        net.evadeclient.clips.core.GameDetector.minecraftPid(hidden.pid());
        var told = net.evadeclient.clips.core.GameDetector.detect();
        hidden.destroyForcibly();
        hidden.waitFor();
        var gone = net.evadeclient.clips.core.GameDetector.detect();
        net.evadeclient.clips.core.GameDetector.minecraftPid(0);
        check(told.isPresent() && told.get().pid() == hidden.pid() && gone.isEmpty(),
                "Minecraft reported by Evade Client counts exactly while its process runs (running: "
                        + told.map(Object::toString).orElse("none") + ", after it quit: " + gone.map(Object::toString).orElse("none") + ")");
    }

    /**
     * Voice commands through the real recogniser, with speech synthesised by espeak-ng: commands must be
     * recognised (also over loud game noise and in another accent), ordinary talking must not trigger anything.
     */
    private void voiceTests(Path dir) throws Exception {
        boolean espeak = new java.io.File("/usr/bin/espeak-ng").canExecute();
        // The engine libraries come from Maven Central exactly as the app downloads them.
        if (net.evadeclient.clips.core.VoiceCommands.modelInstalled() && espeak && !net.evadeclient.clips.core.VoiceCommands.libsInstalled()) {
            try { net.evadeclient.clips.core.VoiceCommands.downloadLibs(null); }
            catch (Exception ex) { check(false, "speech engine download: " + ex.getMessage()); return; }
            check(net.evadeclient.clips.core.VoiceCommands.libsInstalled(), "speech engine downloads from Maven Central and passes its checksum");
        }
        if (!net.evadeclient.clips.core.VoiceCommands.modelInstalled() || !espeak) {
            System.out.println("  SKIP  voice commands (needs the speech model via -Dclips.voskModel and espeak-ng)");
            return;
        }
        String[][] cases = {
                {"clip that", "en-us", "", "CLIP"}, {"save clip", "en-us", "", "CLIP"}, {"start recording", "en-us", "", "RECORD_START"},
                {"stop recording", "en-us", "", "RECORD_STOP"}, {"mark that", "en-us", "", "MARKER"},
                {"clip that", "en-gb", "", "CLIP"}, {"clip that", "en-us", "noise", "CLIP"}, {"save clip", "en-us", "noise", "CLIP"},
                {"I went to the store to buy some bread", "en-us", "", ""}, {"nice shot, he is one HP, push B", "en-us", "", ""},
                {"can you clip my nails later", "en-us", "", ""}, {"", "en-us", "noise", ""},
                // the other accepted phrases
                {"clip it", "en-us", "", "CLIP"}, {"save that", "en-us", "", "CLIP"},
                // a lone word, or one that sounds like a command, is ordinary talk
                {"mark", "en-us", "", ""}, {"clip", "en-us", "", ""}, {"marker", "en-us", "", ""}, {"click", "en-us", "", ""},
                {"nice clip", "en-us", "", ""}};
        int ok = 0;
        List<String> bad = new ArrayList<>();
        try (var vc = new net.evadeclient.clips.core.VoiceCommands(net.evadeclient.clips.core.VoiceCommands.modelDir())) {
            for (String[] c : cases) {
                Path raw = dir.resolve("voice.wav"), pcm = dir.resolve("voice.pcm");
                if (c[0].isEmpty()) {
                    Ffmpeg.run(List.of("-f", "lavfi", "-i", "anoisesrc=a=0.3:d=3:c=pink", "-ar", "16000", "-ac", "1", "-f", "s16le", pcm.toString()));
                } else {
                    new ProcessBuilder("espeak-ng", "-v", c[1], "-s", "150", "-w", raw.toString(), c[0]).start().waitFor();
                    // pad with silence (and optionally loud game-like noise) the way a real mic would hear it
                    String af = c[2].equals("noise")
                            ? "[0:a]aresample=16000,apad=pad_dur=1[s];anoisesrc=a=0.06:c=brown:r=16000:d=6[n];[s][n]amix=inputs=2:duration=first:normalize=0"
                            : "[0:a]aresample=16000,apad=pad_dur=1";
                    Ffmpeg.run(List.of("-i", raw.toString(), "-filter_complex", af, "-ac", "1", "-f", "s16le", pcm.toString()));
                }
                List<net.evadeclient.clips.core.VoiceCommands.Command> got = new ArrayList<>();
                try (var in = Files.newInputStream(pcm)) { vc.recognize(in, got::add); }
                String want = c[3];
                boolean pass = want.isEmpty() ? got.isEmpty() : got.size() == 1 && got.get(0).name().equals(want);
                if (pass) ok++; else bad.add("\"" + c[0] + "\"" + (c[2].isEmpty() ? "" : "+noise") + " → " + got);
            }
        }
        check(ok == cases.length, "voice commands: " + ok + "/" + cases.length + " right (commands heard, also over noise and in a UK voice; "
                + "normal talking and noise ignored)" + (bad.isEmpty() ? "" : " wrong: " + bad));
    }

    /** Favourites lock, watermark, overlays, separate bitrates, live highlights. */
    private void upgradeTests(Library lib, Path dir, Clip src) throws Exception {
        // Favourites are locked against deletion (bulk delete skips them).
        Settings fs = new Settings();
        fs.clipsFolder = lib.root().toString();
        Files.createDirectories(lib.folder(Clip.Kind.IMPORT));
        Path a = Library.unique(lib.folder(Clip.Kind.IMPORT), "fav-a.mp4"), b = Library.unique(lib.folder(Clip.Kind.IMPORT), "fav-b.mp4");
        Files.copy(src.path(lib.root()), a);
        Files.copy(src.path(lib.root()), b);
        Clip ca = lib.addExisting(a, Clip.Kind.IMPORT, "keep me", null), cb = lib.addExisting(b, Clip.Kind.IMPORT, "delete me", null);
        ca.favorite = true;
        int removed = lib.delete(List.of(ca, cb));
        check(removed == 1 && Files.exists(a) && !Files.exists(b) && lib.get(ca.id) != null, "bulk delete keeps a locked favorite and deletes the rest");

        // Watermark (text, bottom-right) and a red picture-in-picture overlay from 1 s to 3 s, top-right.
        Path red = dir.resolve("red.mp4");
        Ffmpeg.run(List.of("-f", "lavfi", "-i", "color=c=red:s=640x360:r=30:d=2", "-c:v", "libx264", "-preset", "ultrafast", red.toString()));
        EditSpec e = EditSpec.whole(src.duration);
        e.segments.get(0).end = 5;
        EditSpec.Overlay ov = new EditSpec.Overlay();
        ov.file = red.toString(); ov.start = 1; ov.length = 2; ov.x = 0.8; ov.y = 0.2; ov.scale = 0.3;
        e.overlays.add(ov);
        Exporter.Options o = new Exporter.Options();
        o.preset = Exporter.Preset.SOURCE;
        o.watermark = new Exporter.Watermark("@evadeclips", "", "bottom-right", 8, 1.0, 3);
        Path out = Library.unique(lib.folder(Clip.Kind.EXPORT), "overlay-watermark.mp4");
        Exporter.export(src.path(lib.root()), src, e, o, out, null, null);
        var f2 = frame(out, 2.0, dir);
        var f4 = frame(out, 4.0, dir);
        int w = f2.getWidth(), h = f2.getHeight();
        double redIn = share(f2, (int) (w * 0.7), (int) (h * 0.12), (int) (w * 0.9), (int) (h * 0.28), 0xff0000);
        double redOut = share(f4, (int) (w * 0.7), (int) (h * 0.12), (int) (w * 0.9), (int) (h * 0.28), 0xff0000);
        check(redIn > 0.8 && redOut < 0.2, String.format("video overlay shows top-right only during 1-3 s (red: %.0f%% at 2 s, %.0f%% at 4 s)", redIn * 100, redOut * 100));
        double wmBR = whiteShareBox(f4, (int) (w * 0.6), (int) (h * 0.85), w, h), wmTL = whiteShareBox(f4, 0, 0, (int) (w * 0.4), (int) (h * 0.15));
        check(wmBR > 0.02 && wmBR > wmTL * 3, String.format("watermark is drawn bottom-right (white: %.1f%% there, %.1f%% top-left)", wmBR * 100, wmTL * 100));

        // Separate bitrates: replays at 2 Mbit/s, recordings at 10 Mbit/s, on busy footage.
        Settings bs = new Settings();
        bs.clipsFolder = dir.resolve("bitrate").resolve("clips").toString();
        bs.source = "test-noise"; bs.fps = 30; bs.resolution = 720; bs.recordMic = false;
        bs.replayBitrateMbps = 2; bs.recordBitrateMbps = 10; bs.codec = "h264";
        Library blib = new Library(bs);
        blib.load();
        CaptureEngine be = new CaptureEngine(bs, blib);
        be.start();
        long t0 = System.currentTimeMillis();
        while (!be.isLive() && System.currentTimeMillis() - t0 < 20000) Thread.sleep(200);
        Thread.sleep(3000);
        be.startRecording("Test");
        Thread.sleep(8000);
        Clip brec = be.stopRecording();
        Clip brep = be.saveReplay(6, null, null);
        be.shutdown();
        double recMbps = brec.size * 8 / brec.duration / 1e6, repMbps = brep.size * 8 / brep.duration / 1e6;
        check(recMbps > repMbps * 2.5 && repMbps < 2.6 && recMbps < 12,
                String.format("recordings and replays use their own bitrates (recording %.1f Mbit/s, replay %.1f Mbit/s)", recMbps, repMbps));
        blib.shutdown();

        // Live loud-moment auto-clips (Minecraft without the Clips mod's events): bursts every 8 s become clips.
        Settings ls = new Settings();
        ls.clipsFolder = dir.resolve("live").resolve("clips").toString();
        ls.source = "test-bursts"; ls.fps = 15; ls.resolution = 720; ls.recordMic = false; ls.replaySeconds = 30; ls.hotkeySaveLong = "";
        Library llib = new Library(ls);
        llib.load();
        CaptureEngine le = new CaptureEngine(ls, llib);
        List<String> hits = new java.util.concurrent.CopyOnWriteArrayList<>();
        var lclip = new net.evadeclient.clips.events.AutoClipper((sec, title, game, tags) -> hits.add(title + "@" + System.currentTimeMillis()));
        lclip.after = 1;
        var lh = new net.evadeclient.clips.events.LiveHighlights(le, lclip, () -> "Minecraft", dir.resolve("live-work"));
        le.start();
        long l0 = System.currentTimeMillis();
        while (System.currentTimeMillis() - l0 < 34000) { lh.step(); Thread.sleep(1500); }
        lh.step();
        Thread.sleep(1500);
        le.shutdown();
        lclip.shutdown();
        llib.shutdown();
        check(hits.size() >= 2 && hits.size() <= 4 && hits.stream().allMatch(x -> x.startsWith("Highlight")),
                "live auto-clips catch the loud bursts when no game events arrive (" + hits.size() + " clips in 34 s of play, bursts every 8 s)");

    }

    // ------------------------------------------------------------------ regression checks for fixed bugs

    /** Checks for bugs that were found and fixed, so they stay fixed. One failing group doesn't stop the others. */
    private void regressionTests(Path dir) {
        guard("capture recovery", () -> captureRecoveryTests(dir));
        guard("replay buffer keeps moving", () -> stallTests(dir));
        guard("recorder memory stays bounded", () -> memoryTests(dir));
        guard("broken ffmpeg download", this::brokenFfmpegTests);
        guard("global hotkeys", this::hotkeyTests);
        guard("library", () -> libraryTests(dir));
        guard("Discord webhook", this::webhookTest);
        guard("Minecraft only", () -> minecraftOnlyTests(dir));
    }

    /**
     * Clips froze and replays missed the kill on a PC with AMD built-in graphics: its HEVC encoder wrote one keyframe
     * and then none, so the buffer stopped at 5 s and later frames piled up. Capture must notice a stalled buffer and
     * switch encoder, lower itself on built-in graphics, and come back after Windows takes the screen away.
     */
    private void stallTests(Path dir) throws Exception {
        check(GpuInfo.integratedOnly(List.of("AMD Radeon(TM) 780M Graphics"))
                        && GpuInfo.integratedOnly(List.of("AMD Radeon(TM) Graphics"))
                        && GpuInfo.integratedOnly(List.of("Intel(R) UHD Graphics 770", "Parsec Virtual Display Adapter"))
                        && GpuInfo.integratedOnly(List.of("Intel(R) Iris(R) Xe Graphics"))
                        && GpuInfo.integratedOnly(List.of("Intel(R) Arc(TM) Graphics"))
                        && !GpuInfo.integratedOnly(List.of("AMD Radeon(TM) Graphics", "NVIDIA GeForce RTX 4060 Laptop GPU"))
                        && !GpuInfo.integratedOnly(List.of("AMD Radeon RX 7800 XT"))
                        && !GpuInfo.integratedOnly(List.of("Intel(R) Arc(TM) A770 Graphics"))
                        && !GpuInfo.integratedOnly(List.of("Microsoft Basic Display Adapter"))
                        && !GpuInfo.integratedOnly(List.of()),
                "built-in graphics are told apart from graphics cards (780M, UHD, Iris, Arc vs RTX, RX, Arc A770)");
        check(CaptureEngine.accessLost("[Parsed_ddagrab_0 @ 0000] AcquireNextFrame failed: 887a0026")
                        && CaptureEngine.accessLost("DXGI_ERROR_ACCESS_LOST") && !CaptureEngine.accessLost("[ddagrab @ 01] Failed to create device"),
                "Windows taking the screen away (DXGI access lost) is recognised");
        List<String> amf = Ffmpeg.liveEncoderArgs("hevc_amf", 2, 60, 1920, 1080);
        check(amf.contains("-g") && amf.get(amf.indexOf("-g") + 1).equals("60") && amf.contains("-force_key_frames"),
                "AMD capture asks for a keyframe every second " + amf.subList(amf.indexOf("-c:v"), amf.size()));

        Settings ks = new Settings();
        ks.clipsFolder = dir.resolve("stall").resolve("clips").toString();
        ks.source = "test"; ks.fps = 30; ks.resolution = 720; ks.recordMic = false; ks.recordVoice = false;
        ks.replaySeconds = 10; ks.hotkeySaveLong = "";
        Library klib = new Library(ks);
        klib.load();
        CaptureEngine ke = new CaptureEngine(ks, klib);
        CaptureEngine.testDropKeyframes = true;
        CaptureEngine.startStallMs = 5000;
        String first = CaptureEngine.previewEncoder(ks);
        try {
            ke.start();
            long k0 = System.currentTimeMillis();
            while (System.currentTimeMillis() - k0 < 30_000 && !(ke.producing() && ke.bufferedSeconds() >= 3)) Thread.sleep(250);
            check(ke.producing() && ke.bufferedSeconds() >= 3 && CaptureEngine.NO_KEYFRAMES.contains(first),
                    String.format("an encoder that stops making keyframes is replaced and the replay buffer moves again (%.1f s buffered after %.0f s, flagged %s)",
                            ke.bufferedSeconds(), (System.currentTimeMillis() - k0) / 1000.0, CaptureEngine.NO_KEYFRAMES));
        } finally {
            CaptureEngine.testDropKeyframes = false;
            CaptureEngine.startStallMs = 20_000;
            CaptureEngine.NO_KEYFRAMES.clear();
            ke.shutdown();
            klib.shutdown();
        }
    }

    /**
     * The instant-replay recorder grew to 29 GB on a 15 GB PC and lagged the whole computer: video frames piled up in
     * ffmpeg while it waited on a sound source ("10000 buffers queued in out_#0:0", "Cannot allocate memory"). Video
     * and sound must run in separate filter graphs, a sound source that stops must be left out, a slow reader of the
     * Windows sound stream mustn't hold up the others, and the recorder must be restarted at a memory limit.
     */
    private void memoryTests(Path dir) throws Exception {
        long cap = ProcessMemory.recorderCap();
        check(cap >= 3L << 29 && cap <= 4L << 30, "the recorder's memory limit is between 1.5 and 4 GB (" + (cap >> 20) + " MB)");

        // A Game sound stream that sends three seconds and then nothing, keeping the connection open (and sends
        // nothing at all to anyone who connects later: the source has stopped).
        java.net.ServerSocket stuck = new java.net.ServerSocket(0, 4, java.net.InetAddress.getLoopbackAddress());
        AtomicInteger connections = new AtomicInteger();
        Thread feeder = new Thread(() -> {
            try {
                while (!stuck.isClosed()) {
                    java.net.Socket c = stuck.accept();
                    int seconds = connections.getAndIncrement() == 0 ? 3 : 0;
                    Thread t = new Thread(() -> {
                        try {
                            java.io.OutputStream o = c.getOutputStream();
                            byte[] tenth = new byte[4800 * 8];
                            for (int i = 0; i < seconds * 10; i++) { o.write(tenth); o.flush(); Thread.sleep(100); }
                            Thread.sleep(120_000);
                        } catch (Exception ignored) {
                        } finally {
                            try { c.close(); } catch (Exception ignored) {}
                        }
                    }, "stuck sound");
                    t.setDaemon(true);
                    t.start();
                }
            } catch (Exception ignored) {}
        }, "stuck sound server");
        feeder.setDaemon(true);
        feeder.start();

        Settings ms = new Settings();
        ms.clipsFolder = dir.resolve("memory").resolve("clips").toString();
        ms.source = "test"; ms.fps = 30; ms.resolution = 720; ms.recordSystemAudio = true; ms.recordMic = true; ms.recordVoice = false;
        ms.micNoiseRemoval = false; ms.replaySeconds = 10; ms.hotkeySaveLong = "";
        Library mlib = new Library(ms);
        mlib.load();
        CaptureEngine me = new CaptureEngine(ms, mlib);
        CaptureSource.testGameInput = LoopbackAudio.testInput(stuck.getLocalPort()); // read the way the app reads Windows' sound
        // The window asks the engine how it's doing all the time: that must never wait for a restart to finish.
        java.util.concurrent.atomic.AtomicLong slowest = new java.util.concurrent.atomic.AtomicLong();
        java.util.concurrent.atomic.AtomicBoolean asking = new java.util.concurrent.atomic.AtomicBoolean(true);
        Thread asker = new Thread(() -> {
            while (asking.get()) {
                long q = System.nanoTime();
                me.isLive();
                slowest.accumulateAndGet((System.nanoTime() - q) / 1_000_000, Math::max);
                try { Thread.sleep(20); } catch (InterruptedException e) { return; }
            }
        }, "asker");
        asker.setDaemon(true);
        asker.start();
        try {
            me.start();
            long t0 = System.currentTimeMillis();
            while (System.currentTimeMillis() - t0 < 10_000 && !me.producing()) Thread.sleep(250);
            Process rec = me.recorderProcess();
            List<String> cmd = rec == null ? List.of() : rec.info().arguments().map(List::of).orElse(List.of());
            long graphs = cmd.stream().filter("-filter_complex"::equals).count();
            check(graphs == 3 && cmd.get(cmd.indexOf("-filter_complex") + 1).indexOf(":a]") < 0,
                    "video and each sound track run in their own filter graph (" + graphs + " graphs for video + 2 tracks)");
            long used = ProcessMemory.of(rec);
            check(used > 0, "the recorder's memory use can be read (" + (used >> 20) + " MB)");

            while (System.currentTimeMillis() - t0 < 45_000 && !(me.producing() && !me.tracks().contains("Game") && me.bufferedSeconds() >= 3)) Thread.sleep(250);
            check(me.producing() && me.tracks().equals(List.of("Mic")) && me.bufferedSeconds() >= 3,
                    String.format(java.util.Locale.ROOT, "a sound source that stops sending is left out and replays keep going (tracks %s, %.1f s buffered after %.0f s)",
                            me.tracks(), me.bufferedSeconds(), (System.currentTimeMillis() - t0) / 1000.0));

            // A source that's silent from the very start (the server sends nothing to later connections): ffmpeg waits
            // for it before recording anything, so there's no first piece to notice a stall by.
            me.stop();
            CaptureSource.clearPausedTracks();
            CaptureEngine.startStallMs = 5000;
            long ts = System.currentTimeMillis();
            me.start();
            while (System.currentTimeMillis() - ts < 40_000 && !(me.producing() && !me.tracks().contains("Game") && me.bufferedSeconds() >= 3)) Thread.sleep(250);
            check(me.producing() && me.tracks().equals(List.of("Mic")) && me.bufferedSeconds() >= 3,
                    String.format(java.util.Locale.ROOT, "a sound source that's silent from the start is left out and replays start (tracks %s, %.1f s buffered after %.0f s)",
                            me.tracks(), me.bufferedSeconds(), (System.currentTimeMillis() - ts) / 1000.0));

            CaptureEngine.testMemoryCap = 1L << 20;
            long t1 = System.currentTimeMillis();
            while (System.currentTimeMillis() - t1 < 30_000 && me.problem().isEmpty()) Thread.sleep(250);
            check(me.memoryRestarts() == 3 && me.problem().contains("too much memory"),
                    "a recorder over its memory limit is restarted, and paused after the third time (" + me.memoryRestarts() + " restarts, \"" + me.problem() + "\")");
            check(slowest.get() < 1500, "the window never waits on a capture restart (longest wait " + slowest.get() + " ms)");
        } finally {
            asking.set(false);
            CaptureEngine.testMemoryCap = 0;
            CaptureEngine.startStallMs = 20_000;
            CaptureSource.testGameInput = null;
            CaptureSource.clearPausedTracks();
            stuck.close();
            me.shutdown();
            mlib.shutdown();
        }

        // One reader of the Windows sound stream that stops reading mustn't freeze it for the others.
        long tz = System.nanoTime();
        long[] given = {0};
        LoopbackAudio.Source tone = new LoopbackAudio.Source() {
            public int rate() { return 48000; }
            public int read(float[] st) {
                long due = (System.nanoTime() - tz) * 48000 / 1_000_000_000L;
                int n = (int) Math.min(due - given[0], st.length / 2);
                java.util.Arrays.fill(st, 0, n * 2, 0.1f);
                given[0] += n;
                return n;
            }
            public void close() {}
        };
        var loop = LoopbackAudio.start(() -> tone);
        try (java.net.Socket idle = new java.net.Socket(java.net.InetAddress.getLoopbackAddress(), loop.stream().port())) {
            idle.setReceiveBufferSize(4096);
            Thread.sleep(4000); // well past what the socket buffers hold
            Path wav = dir.resolve("second-reader.wav");
            List<String> rcmd = new ArrayList<>(List.of(Ffmpeg.ffmpeg(), "-hide_banner", "-loglevel", "error", "-y"));
            rcmd.addAll(loop.stream().ffmpegInput());
            rcmd.addAll(List.of("-t", "2", wav.toString()));
            long start = System.nanoTime();
            Process p = new ProcessBuilder(rcmd).redirectErrorStream(true).start();
            boolean done = p.waitFor(8, java.util.concurrent.TimeUnit.SECONDS);
            if (!done) p.destroyForcibly();
            double took = (System.nanoTime() - start) / 1e9;
            check(done && p.exitValue() == 0 && took < 4.5,
                    String.format(java.util.Locale.ROOT, "a sound reader that stops reading doesn't hold up another one (2 s read in %.1f s%s)", took, done ? "" : ", timed out"));
        } finally {
            loop.stop();
        }
    }

    /**
     * Evade Clips works only with Minecraft running Evade Client: old screen / window / region capture settings
     * become Minecraft capture, nothing records or saves a clip without Minecraft open, and the Minecraft window is
     * what Linux capture grabs.
     */
    private void minecraftOnlyTests(Path dir) throws Exception {
        Path appdir = Files.createDirectories(dir.resolve("mc-only-appdata"));
        Files.writeString(appdir.resolve("settings.json"), "{\"source\":\"screen\",\"monitor\":1,\"cs2Events\":true,\"watchFolders\":[\"E:\\\\\"],\"defaultGame\":\"Other\"}");
        Settings.overrideAppDir(appdir);
        Settings old;
        try { old = Settings.load(); } finally { Settings.overrideAppDir(dir.resolve("appdata")); }
        check("minecraft".equals(old.source) && "Minecraft".equals(old.defaultGame),
                "settings from older versions capture Minecraft only (source " + old.source + ", game " + old.defaultGame + ")");

        Settings s = new Settings();
        s.clipsFolder = dir.resolve("mc-only").resolve("clips").toString();
        s.playSound = false;
        s.showToast = false;
        net.evadeclient.clips.ui.App app = new net.evadeclient.clips.ui.App(s);
        try {
            String clipErr = null, recErr = null;
            try { app.saveClipNow(0, 0, null, null, null); } catch (Exception e) { clipErr = e.getMessage(); }
            try { app.startRecording(null); } catch (Exception e) { recErr = e.getMessage(); }
            check(!app.minecraftRunning() && net.evadeclient.clips.ui.App.NEED_MINECRAFT.equals(clipErr) && net.evadeclient.clips.ui.App.NEED_MINECRAFT.equals(recErr)
                            && !app.engine.isLive() && !app.engine.isRecording(),
                    "without Minecraft, saving a clip or recording says \"" + net.evadeclient.clips.ui.App.NEED_MINECRAFT + "\" and captures nothing ("
                            + clipErr + " / " + recErr + ")");

            // Space saver: an old replay is shrunk while Minecraft is closed; favourites and new clips aren't touched.
            {
                Path big = Files.createDirectories(dir.resolve("mc-only").resolve("src")).resolve("big.mp4");
                Ffmpeg.run(List.of("-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30,noise=alls=20:allf=t", "-t", "6",
                        "-c:v", "libx264", "-crf", "8", "-preset", "ultrafast", "-pix_fmt", "yuv420p", big.toString()));
                var added = app.library.importFiles(List.of(big, big), false);
                long longAgo = System.currentTimeMillis() - 40L * 86_400_000L;
                Clip oldClip = added.get(0), favClip = added.size() > 1 ? added.get(1) : null;
                oldClip.kind = Clip.Kind.REPLAY; oldClip.created = longAgo;
                if (favClip != null) { favClip.kind = Clip.Kind.REPLAY; favClip.created = longAgo; favClip.favorite = true; }
                long before = oldClip.size;
                s.autoShrinkDays = 30;
                Clip done = app.spaceSaverStep();
                Clip next = app.spaceSaverStep();
                s.autoShrinkDays = 0;
                check(done == oldClip && oldClip.tags.contains("shrunk") && oldClip.size < before && next == null && favClip != null && !favClip.tags.contains("shrunk"),
                        "space saver shrinks an old replay while Minecraft is closed (" + net.evadeclient.clips.ui.Theme.size(before) + " → " + net.evadeclient.clips.ui.Theme.size(oldClip.size)
                                + "); favourites are left alone");
            }

            // The Record page's setup check: in plain words, with a fix button where one click fixes it.
            boolean[] fixed = {false};
            s.recordSystemAudio = true;
            var good = net.evadeclient.clips.ui.SetupCheck.check(app, () -> {}, () -> {});
            s.recordSystemAudio = false;
            var silent = net.evadeclient.clips.ui.SetupCheck.check(app, () -> {}, () -> fixed[0] = true);
            s.recordSystemAudio = true;
            var sound = silent.stream().filter(i -> i.title().equals("Game sound")).findFirst().orElse(null);
            if (sound != null && sound.fix() != null) sound.fix().run();
            java.util.function.Predicate<net.evadeclient.clips.ui.SetupCheck.Item> has = i -> i.title().equals("Video tools") && i.level() == net.evadeclient.clips.ui.SetupCheck.Level.OK;
            check(good.stream().anyMatch(has) && good.stream().anyMatch(i -> i.title().equals("Space for clips"))
                            && good.stream().anyMatch(i -> i.title().equals("Minecraft") && i.level() == net.evadeclient.clips.ui.SetupCheck.Level.INFO)
                            && sound != null && sound.level() == net.evadeclient.clips.ui.SetupCheck.Level.WARN && fixed[0],
                    "setup check: video tools found, Minecraft not open yet, free space shown; game sound off is flagged with a Turn on fix ("
                            + good.size() + " checks: " + good.stream().map(i -> i.title() + " " + i.level()).toList() + ")");
        } finally {
            app.shutdown();
        }

        // Windows: the Minecraft window (and its area) is picked from the window list; Desktop Duplication records the
        // monitor it's on (the primary one when that isn't known), and a Desktop Duplication failure is recognised.
        String listing = "#ok\r\n"
                + "4100\tC:\\Program Files\\Mozilla Firefox\\firefox.exe\t0,0,1920,1080\tMinecraft wiki - Mozilla Firefox\r\n"
                + "5200\tC:\\Users\\me\\AppData\\Roaming\\.minecraft\\runtime\\java-runtime-delta\\bin\\javaw.exe\t2560,0,4480,1080\tMinecraft 1.21.11 - Multiplayer (3rd-party Server)\r\n"
                + "6300\tC:\\Windows\\explorer.exe\t,,,\tFile Explorer\r\n";
        var mcWin = net.evadeclient.clips.core.CaptureSource.pickWindow(listing, "Minecraft", 1);
        var noRect = net.evadeclient.clips.core.CaptureSource.pickWindow(listing.replace("2560,0,4480,1080", ",,,"), "Minecraft", 1);
        List<java.awt.Rectangle> mons = List.of(new java.awt.Rectangle(0, 0, 2560, 1440), new java.awt.Rectangle(2560, 0, 1920, 1080), new java.awt.Rectangle(-1920, 0, 1920, 1080));
        int onSecond = mcWin == null ? -1 : net.evadeclient.clips.core.CaptureSource.monitorIndex(mcWin.rect(), mons, 0);
        int straddling = net.evadeclient.clips.core.CaptureSource.monitorIndex(new java.awt.Rectangle(-300, 100, 1280, 720), mons, 0);
        int unknown = net.evadeclient.clips.core.CaptureSource.monitorIndex(null, mons, 0);
        int offScreen = net.evadeclient.clips.core.CaptureSource.monitorIndex(new java.awt.Rectangle(9000, 9000, 800, 600), mons, 0);
        check(mcWin != null && mcWin.title().startsWith("Minecraft 1.21.11") && new java.awt.Rectangle(2560, 0, 1920, 1080).equals(mcWin.rect())
                        && noRect != null && noRect.rect() == null && onSecond == 1 && straddling == 0 && unknown == 0 && offScreen == 0,
                "Windows capture records the monitor the Minecraft window is on (" + mcWin + " → monitor " + onSecond
                        + "; mostly on the first: " + straddling + "; unknown or off-screen: primary " + unknown + "/" + offScreen + ")");
        boolean ddaFail = net.evadeclient.clips.core.CaptureEngine.ddagrabError(
                "[Parsed_ddagrab_0 @ 000001] Failed to duplicate output: 887a0004\n[lavfi @ 000002] Error initializing filters");
        boolean otherFail = net.evadeclient.clips.core.CaptureEngine.ddagrabError(
                "[dshow @ 000001] Could not find audio only device with name [Stereo Mix]\naudio=Stereo Mix: I/O error");
        boolean optionFail = net.evadeclient.clips.core.CaptureEngine.ddagrabError(
                "Option thread_queue_size (set number of queued packets) cannot be applied to input url ddagrab=output_idx=0:framerate=60 -- you are trying to apply an input option to an output file or vice versa. Move this option before the file it belongs to.\n"
                        + "Error parsing options for input file ddagrab=output_idx=0:framerate=60:draw_mouse=0.\nError opening input files: Invalid argument");
        check(ddaFail && !otherFail && !optionFail, "a Desktop Duplication failure is recognised (falls back to window capture); an audio failure "
                + "or an option ffmpeg refuses for the ddagrab input isn't (that would leave capture on slow GDI)");

        // Linux: the Minecraft window's area of the screen is what's captured.
        if (Ffmpeg.WINDOWS || Ffmpeg.MAC || java.awt.GraphicsEnvironment.isHeadless() || !new java.io.File("/usr/bin/xwininfo").canExecute()) {
            System.out.println("  SKIP  Minecraft window capture area (needs X11 and xwininfo)");
            return;
        }
        java.awt.Rectangle[] found = new java.awt.Rectangle[2];
        javax.swing.JFrame[] frame = new javax.swing.JFrame[1];
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            frame[0] = new javax.swing.JFrame("Minecraft 1.21.4 - Singleplayer");
            frame[0].setUndecorated(true);
            frame[0].setBounds(120, 80, 640, 360);
            frame[0].setVisible(true);
        });
        try {
            for (int i = 0; i < 20 && found[0] == null; i++) { Thread.sleep(250); found[0] = net.evadeclient.clips.core.CaptureSource.linuxMinecraftWindow(); }
        } finally {
            javax.swing.SwingUtilities.invokeAndWait(() -> frame[0].dispose());
        }
        Thread.sleep(500);
        found[1] = net.evadeclient.clips.core.CaptureSource.linuxMinecraftWindow();
        check(found[0] != null && found[0].equals(new java.awt.Rectangle(120, 80, 640, 360)) && found[1] == null,
                "Linux capture grabs the Minecraft window's area (" + found[0] + "), and finds nothing once it's closed (" + found[1] + ")");
    }

    private interface Step { void run() throws Exception; }

    private void guard(String what, Step step) {
        try {
            step.run();
        } catch (Throwable e) {
            Throwable t = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            check(false, what + ": " + t);
        }
    }

    private static List<String> sorted(List<String> l) {
        List<String> s = new ArrayList<>(l);
        s.sort(null);
        return s;
    }

    /** Global hotkeys: modifiers held in game don't block the key, holding it saves once, and Ctrl+F8 differs from F8. */
    private void hotkeyTests() throws Exception {
        int f8 = NativeKeyEvent.VC_F8;
        AtomicInteger saves = new AtomicInteger();
        Hotkeys h = new Hotkeys();
        h.bind("F8", saves::incrementAndGet);
        // Ctrl (crouch) or Shift (sprint) held while pressing F8.
        key(h, true, f8, NativeInputEvent.CTRL_L_MASK);
        key(h, false, f8, NativeInputEvent.CTRL_L_MASK);
        key(h, true, f8, NativeInputEvent.SHIFT_L_MASK);
        key(h, false, f8, NativeInputEvent.SHIFT_L_MASK);
        Thread.sleep(400);
        int withMods = saves.getAndSet(0);
        check(withMods == 2, "F8 saves a clip while Ctrl or Shift is held (crouching, sprinting): " + withMods + " of 2 saved");
        // Held down, the keyboard repeats the key press: one clip. After letting go, the next press saves again.
        for (int i = 0; i < 3; i++) key(h, true, f8, 0);
        Thread.sleep(400);
        int held = saves.getAndSet(0);
        key(h, false, f8, 0);
        key(h, true, f8, 0);
        key(h, false, f8, 0);
        Thread.sleep(400);
        int next = saves.get();
        check(held == 1 && next == 1, "holding F8 down saves one clip, the next press another (" + held + " while held, " + next + " after letting go)");
        // A binding with modifiers wins over the plain key, so both can be used.
        AtomicInteger plain = new AtomicInteger(), ctrl = new AtomicInteger();
        Hotkeys both = new Hotkeys();
        both.bind("F8", plain::incrementAndGet);
        both.bind("Ctrl+F8", ctrl::incrementAndGet);
        key(both, true, f8, NativeInputEvent.CTRL_L_MASK);
        key(both, false, f8, NativeInputEvent.CTRL_L_MASK);
        key(both, true, f8, 0);
        key(both, false, f8, 0);
        Thread.sleep(400);
        check(plain.get() == 1 && ctrl.get() == 1, "F8 and Ctrl+F8 can be bound to different actions (one press each: F8 ran "
                + plain.get() + "x, Ctrl+F8 " + ctrl.get() + "x)");
    }

    private static void key(Hotkeys h, boolean down, int code, int mods) {
        NativeKeyEvent e = new NativeKeyEvent(down ? NativeKeyEvent.NATIVE_KEY_PRESSED : NativeKeyEvent.NATIVE_KEY_RELEASED, mods, 0, code,
                NativeKeyEvent.CHAR_UNDEFINED, NativeKeyEvent.KEY_LOCATION_STANDARD);
        if (down) h.nativeKeyPressed(e); else h.nativeKeyReleased(e);
    }

    /** RMS level (dBFS) of {@code from}..{@code to} s of {@code wav} after the filters {@code af} (a filter_complex chain). */
    private static double rms(Path wav, String af, double from, double to) {
        String log = Ffmpeg.capture(List.of(Ffmpeg.ffmpeg(), "-hide_banner", "-i", wav.toString(), "-filter_complex",
                "[0:a]" + af + "atrim=" + from + ":" + to + ",astats=metadata=0[o]", "-map", "[o]", "-f", "null", "-"), 60);
        java.util.regex.Matcher mm = java.util.regex.Pattern.compile("RMS level dB: (-?[0-9.]+|-inf)").matcher(log == null ? "" : log);
        double last = Double.NaN;
        while (mm.find()) last = mm.group(1).equals("-inf") ? -150 : Double.parseDouble(mm.group(1));
        return last;
    }

    /**
     * The mic track's noise removal, as capture runs it: speech made by ffmpeg's flite filter, 2 s in, over pink noise.
     * Skipped where this ffmpeg has no flite.
     */
    private void micNoiseTest(Path dir) throws Exception {
        String filters = Ffmpeg.capture(List.of(Ffmpeg.ffmpeg(), "-hide_banner", "-filters"), 20);
        if (filters == null || !filters.contains(" flite ")) { System.out.println("  SKIP  mic noise removal (this ffmpeg has no flite voice)"); return; }
        Path d = Files.createDirectories(dir.resolve("mic-noise"));
        Path speech = d.resolve("speech.wav"), mix = d.resolve("mix.wav");
        Ffmpeg.run(List.of("-y", "-f", "lavfi", "-i", "flite=text='one more and we win this, clip that, nice shot':voice=slt",
                "-af", "aresample=48000,adelay=2000|2000,apad=pad_dur=1,volume=2", "-ac", "1", speech.toString()));
        Ffmpeg.run(List.of("-y", "-i", speech.toString(), "-f", "lavfi", "-i", "anoisesrc=a=0.03:c=pink:r=48000",
                "-filter_complex", "[0][1]amix=inputs=2:duration=first:normalize=0", mix.toString()));
        Settings on = new Settings(), off = new Settings();
        on.micNoiseRemoval = true;
        off.micNoiseRemoval = false;
        String fOn = net.evadeclient.clips.core.CaptureSource.micFilter(on), fOff = net.evadeclient.clips.core.CaptureSource.micFilter(off);
        double noiseBefore = rms(mix, fOff, 0.3, 1.9), noiseAfter = rms(mix, fOn, 0.3, 1.9);
        double voiceBefore = rms(mix, fOff, 2.2, 4.0), voiceAfter = rms(mix, fOn, 2.2, 4.0);
        check(fOn.startsWith("arnndn=") && noiseBefore - noiseAfter >= 8 && Math.abs(voiceBefore - voiceAfter) <= 3,
                String.format(java.util.Locale.ROOT, "mic noise removal (speech model): noise between words %.1f → %.1f dB, voice %.1f → %.1f dB",
                        noiseBefore, noiseAfter, voiceBefore, voiceAfter));
    }

    /**
     * The capture's ffmpeg dying mid-recording, the recording's own encoder dying, and a post-roll as long as the
     * replay. Uses its own small captures (360p).
     */
    private void captureRecoveryTests(Path dir) throws Exception {
        Settings s = captureSettings(dir.resolve("recovery"));
        s.replaySeconds = 6;
        s.hotkeySaveLong = "";
        Library lib = new Library(s);
        lib.load();
        CaptureEngine e = new CaptureEngine(s, lib);
        List<String> messages = new CopyOnWriteArrayList<>();
        AtomicReference<CaptureEngine.Status> last = new AtomicReference<>();
        e.onStatus(st -> { last.set(st); remember(messages, st.message()); });
        try {
            long t0 = System.currentTimeMillis();
            e.start();
            boolean live = waitFor(() -> isLive(last.get()), 20_000);
            // The engine restarts a capture that dies after running for more than 5 s.
            Thread.sleep(Math.max(0, 7000 - (System.currentTimeMillis() - t0)));
            long pressed = System.currentTimeMillis();
            e.startRecording("Test");
            Thread.sleep(3000);
            Path pidFile = lib.bufferDir().resolve("ffmpeg.pid");
            long dead = pid(pidFile);
            if (dead > 0) ProcessHandle.of(dead).ifPresent(ProcessHandle::destroyForcibly);
            boolean back = dead > 0 && waitFor(() -> pid(pidFile) > 0 && pid(pidFile) != dead && isLive(last.get()), 20_000);
            Thread.sleep(3000);
            double wall = (System.currentTimeMillis() - pressed) / 1000.0;
            Clip rec = e.stopRecording();
            boolean told = messages.stream().anyMatch(m -> m.contains("recording continues"));
            check(live && back && rec != null && Math.abs(rec.duration - wall) < 2 && told,
                    String.format("a recording keeps going when the capture restarts mid-way: %.1f s clip for %.1f s pressed (capture %s, notice %s)",
                            rec == null ? 0 : rec.duration, wall, back ? "restarted" : "didn't come back", told ? "shown" : "missing"));

            // A post-roll as long as the replay: the start of the clip must still be in the buffer when it's saved.
            Thread.sleep(4000);
            Clip post = e.saveReplay(6, 6, "Post-roll", null);
            check(Math.abs(post.duration - 12) < 1.2,
                    String.format("post-roll as long as the replay buffer: 6 s before + 6 s after = %.2f s (want ~12)", post.duration));
        } finally {
            e.shutdown();
            lib.shutdown();
        }

        // Recordings with their own bitrate run a second encoder; if it dies, the recording carries on from the buffer.
        Settings rs = captureSettings(dir.resolve("recovery-encoder"));
        rs.codec = "h264";
        rs.replayBitrateMbps = 2;
        rs.recordBitrateMbps = 6;
        Library rlib = new Library(rs);
        rlib.load();
        CaptureEngine re = new CaptureEngine(rs, rlib);
        List<String> notes = new CopyOnWriteArrayList<>();
        AtomicReference<CaptureEngine.Status> rlast = new AtomicReference<>();
        re.onStatus(st -> { rlast.set(st); remember(notes, st.message()); });
        try {
            re.start();
            boolean live = waitFor(() -> isLive(rlast.get()), 20_000);
            Thread.sleep(2000);
            long pressed = System.currentTimeMillis();
            re.startRecording("Test");
            Thread.sleep(3000);
            long encoder = pid(rlib.bufferDir().resolve("ffmpeg-rec.pid"));
            if (encoder > 0) ProcessHandle.of(encoder).ifPresent(ProcessHandle::destroyForcibly);
            Thread.sleep(4000);
            double wall = (System.currentTimeMillis() - pressed) / 1000.0;
            Clip rec = re.stopRecording();
            boolean told = notes.stream().anyMatch(m -> m.startsWith("Recording encoder stopped"));
            long recordings = rlib.all().stream().filter(c -> c.kind == Clip.Kind.RECORDING).count();
            check(live && encoder > 0 && rec != null && recordings == 1 && rec.duration >= wall - 1 && rec.duration <= wall + 2.2 && told,
                    String.format("a recording keeps going when its own encoder dies: one %.1f s clip for %.1f s pressed (error %s)",
                            rec == null ? 0 : rec.duration, wall, told ? "shown" : "not shown"));
        } finally {
            re.shutdown();
            rlib.shutdown();
        }
    }

    private static Settings captureSettings(Path root) {
        Settings s = new Settings();
        s.clipsFolder = root.resolve("clips").toString();
        s.source = "test";
        s.fps = 30;
        s.resolution = 360;
        s.recordSystemAudio = true;
        s.recordMic = false;
        s.storageLimitGb = 0;
        return s;
    }

    /** A cut-off ffmpeg download (right name, won't start) doesn't count as installed and is removed. */
    private void brokenFfmpegTests() throws Exception {
        Path bin = Settings.appDir().resolve("ffmpeg").resolve("bin");
        Files.createDirectories(bin);
        Path broken = bin.resolve("ffmpeg-broken-test");
        Files.write(broken, new byte[]{'M', 'Z', 0, 0, 1, 2, 3}); // the start of a Windows program, then nothing
        broken.toFile().setExecutable(true);
        boolean runs = net.evadeclient.clips.core.Ffmpeg.works(broken);
        boolean real = net.evadeclient.clips.core.Ffmpeg.works(Path.of(net.evadeclient.clips.core.Ffmpeg.ffmpeg()));
        Path part = bin.resolve("ffprobe-extract-test");
        net.evadeclient.clips.core.Ffmpeg.extract(new java.io.ByteArrayInputStream(new byte[]{1, 2, 3}), part);
        check(!runs && !Files.exists(broken) && real && Files.size(part) == 3 && !Files.exists(bin.resolve("ffprobe-extract-test.part")),
                "a cut-off ffmpeg download isn't counted as installed and is deleted (so the download is offered again); the real one runs; extraction goes through a temporary file");
        Files.deleteIfExists(part);
    }

    private static boolean isLive(CaptureEngine.Status st) { return st != null && st.state() == CaptureEngine.State.LIVE; }

    private static void remember(List<String> messages, String m) {
        if (m != null && !m.isBlank() && (messages.isEmpty() || !messages.get(messages.size() - 1).equals(m))) messages.add(m);
    }

    /** The pid at the start of one of the engine's pid files, or -1. */
    private static long pid(Path file) {
        try { return Long.parseLong(Files.readString(file).trim().split("\\s+")[0]); } catch (Exception e) { return -1; }
    }

    private static boolean waitFor(java.util.function.BooleanSupplier ok, long ms) throws InterruptedException {
        long t0 = System.currentTimeMillis();
        while (!ok.getAsBoolean()) {
            if (System.currentTimeMillis() - t0 > ms) return false;
            Thread.sleep(100);
        }
        return true;
    }

    /** The library index, the storage limit, cleaning up old replays and the cover frame, each in its own folder. */
    private void libraryTests(Path dir) throws Exception {
        Path root = Files.createDirectories(dir.resolve("library-checks"));
        // One small busy clip, copied for every entry: all the same size, so the storage sums are exact.
        Path sample = root.resolve("sample.mp4");
        Ffmpeg.run(List.of("-f", "lavfi", "-i", "testsrc2=s=320x180:r=15:d=2,noise=alls=20:allf=t", "-f", "lavfi", "-i", "sine=f=440:d=2",
                "-shortest", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", sample.toString()));
        guard("library index", () -> indexTests(root.resolve("index"), sample));
        guard("storage limit", () -> storageLimitTests(root.resolve("limit"), sample));
        guard("old replay clean-up", () -> ageCleanTests(root.resolve("age"), sample));
        guard("cover frame", () -> coverTests(root.resolve("cover")));
    }

    private static Settings librarySettings(Path root) {
        Settings s = new Settings();
        s.clipsFolder = root.resolve("clips").toString();
        s.storageLimitGb = 0;
        return s;
    }

    private void indexTests(Path root, Path sample) throws Exception {
        Library lib = new Library(librarySettings(root));
        try {
            Path replays = Files.createDirectories(lib.folder(Clip.Kind.REPLAY));
            for (String n : List.of("a", "b", "c")) Files.copy(sample, replays.resolve(n + ".mp4"), StandardCopyOption.REPLACE_EXISTING);
            Path index = Files.createDirectories(lib.metaDir()).resolve("library.json");
            String good = "{\"id\":\"clip-%s\",\"file\":\"Replays/%s.mp4\",\"title\":\"%s\",\"kind\":\"REPLAY\",\"favorite\":true,\"duration\":2.0,\"tags\":[\"keep\"]}";
            // The middle entry has a field of the wrong type (as a newer or damaged version could write).
            Files.writeString(index, "[" + String.format(good, "a", "a", "Alpha") + ","
                    + "{\"id\":\"clip-b\",\"file\":\"Replays/b.mp4\",\"title\":\"Beta\",\"kind\":\"REPLAY\",\"markers\":{\"not\":\"a list\"}},"
                    + String.format(good, "c", "c", "Gamma") + "]");
            lib.load();
            Clip a = lib.get("clip-a"), c = lib.get("clip-c");
            check(a != null && c != null && "Alpha".equals(a.title) && "Gamma".equals(c.title) && a.favorite && c.favorite && c.tags.contains("keep")
                            && lib.all().size() == 3,
                    "one broken entry in library.json doesn't wipe the other clips' titles, tags and favourites (" + titles(lib) + ")");
            // Cut off mid-write: the clips are found again, and the unreadable index is kept instead of overwritten.
            Files.writeString(index, "[{\"id\":\"clip-a\",\"file\":\"Repl");
            lib.load();
            boolean backup;
            try (var files = Files.list(lib.metaDir())) {
                backup = files.anyMatch(p -> p.getFileName().toString().startsWith("library.json.broken"));
            }
            check(backup && lib.all().size() == 3, "an unreadable library.json is kept as a backup and the clips are found again ("
                    + lib.all().size() + " clips, backup " + (backup ? "kept" : "missing") + ")");
        } finally {
            lib.shutdown();
        }
    }

    private void storageLimitTests(Path root, Path sample) throws Exception {
        Settings s = librarySettings(root);
        Library lib = new Library(s);
        try {
            lib.load();
            long size = Files.size(sample);
            double gb = 1024.0 * 1024 * 1024;
            Clip ex1 = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.EXPORT), "export.mp4"), Clip.Kind.EXPORT, "Export 1", null, null, null);
            Clip ex2 = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.EXPORT), "export.mp4"), Clip.Kind.EXPORT, "Export 2", null, null, null);
            Clip imp = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.IMPORT), "import.mp4"), Clip.Kind.IMPORT, "Import", null, null, null);
            Clip old = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.REPLAY), "old.mp4"), Clip.Kind.REPLAY, "Old replay", null, null, null);
            old.created = System.currentTimeMillis() - 3_600_000;
            // The exports alone are over the limit: they're never deleted, and nothing else is deleted to make room.
            s.storageLimitGb = size * 1.5 / gb;
            Clip fresh = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.REPLAY), "fresh.mp4"), Clip.Kind.REPLAY, "New replay", null, null, null);
            check(present(lib, ex1, ex2, imp, old, fresh),
                    "storage limit: when exports alone fill it, no export, import or replay is deleted (left: " + titles(lib) + ")");
            // Room for exports, the import and 1.5 replays: the oldest replay goes, the rest stay.
            s.storageLimitGb = size * 5.5 / gb;
            Clip newest = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.REPLAY), "newest.mp4"), Clip.Kind.REPLAY, "Newest replay", null, null, null);
            boolean oldGone = lib.get(old.id) == null && !Files.exists(old.path(lib.root()));
            check(oldGone && present(lib, ex1, ex2, imp, fresh, newest),
                    "storage limit: the oldest replay makes room; exports, imports and newer replays stay (left: " + titles(lib) + ")");
        } finally {
            lib.shutdown();
        }
    }

    private void ageCleanTests(Path root, Path sample) throws Exception {
        java.lang.reflect.Method sweep = RegressionSupport.method(Library.class, "sweepOldReplays");
        if (sweep == null || !RegressionSupport.hasField(Settings.class, "replayMaxAgeDays")) {
            RegressionSupport.skip("auto-clean of old replays", "Settings.replayMaxAgeDays / Library.sweepOldReplays() aren't in this build");
            return;
        }
        Settings s = librarySettings(root);
        Library lib = new Library(s);
        try {
            lib.load();
            long day = 86_400_000L, now = System.currentTimeMillis();
            Clip oldPlain = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.REPLAY), "old.mp4"), Clip.Kind.REPLAY, "Old replay", null, null, null);
            Clip oldFav = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.REPLAY), "old-fav.mp4"), Clip.Kind.REPLAY, "Old favourite", null, null, null);
            Clip recent = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.REPLAY), "recent.mp4"), Clip.Kind.REPLAY, "Recent replay", null, null, null);
            Clip oldRec = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.RECORDING), "old-rec.mp4"), Clip.Kind.RECORDING, "Old recording", null, null, null);
            Clip oldExport = lib.addNew(copyInto(sample, lib.folder(Clip.Kind.EXPORT), "old-export.mp4"), Clip.Kind.EXPORT, "Old export", null, null, null);
            oldPlain.created = oldFav.created = oldRec.created = oldExport.created = now - 40 * day;
            recent.created = now - day;
            oldFav.favorite = true;
            RegressionSupport.set(s, "replayMaxAgeDays", 30);
            Object freed = RegressionSupport.invoke(sweep, lib);
            boolean gone = lib.get(oldPlain.id) == null && !Files.exists(oldPlain.path(lib.root()));
            boolean bytes = !(freed instanceof Number n) || n.longValue() >= Files.size(sample);
            check(gone && bytes && present(lib, oldFav, recent, oldRec, oldExport),
                    "replays older than 30 days are cleaned up; favourites, recent replays, recordings and exports stay (left: " + titles(lib)
                            + (freed instanceof Number n ? ", freed " + n.longValue() + " bytes" : "") + ")");
        } finally {
            lib.shutdown();
        }
    }

    private void coverTests(Path root) throws Exception {
        java.lang.reflect.Method setCover = RegressionSupport.method(Library.class, "setCover", Clip.class, double.class);
        if (setCover == null || !RegressionSupport.hasField(Clip.class, "coverAt")) {
            RegressionSupport.skip("cover frame", "Clip.coverAt / Library.setCover(Clip, double) aren't in this build");
            return;
        }
        Library lib = new Library(librarySettings(root));
        try {
            // Red for the first second, blue after it: the default cover (further in) is blue, a cover at 0.2 s is red.
            Path video = Files.createDirectories(lib.folder(Clip.Kind.IMPORT)).resolve("red-then-blue.mp4");
            Ffmpeg.run(List.of("-f", "lavfi", "-i", "color=c=red:s=320x180:r=30:d=1", "-f", "lavfi", "-i", "color=c=blue:s=320x180:r=30:d=3",
                    "-filter_complex", "[0:v][1:v]concat=n=2:v=1:a=0", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", video.toString()));
            lib.load();
            Clip c = lib.all().get(0);
            Path thumb = lib.thumb(c);
            boolean blue = waitFor(() -> near(centre(thumb), 0x0000ff), 20_000);
            long before = Files.exists(thumb) ? Files.getLastModifiedTime(thumb).toMillis() : 0;
            Thread.sleep(50);
            RegressionSupport.invoke(setCover, lib, c, 0.2);
            boolean red = waitFor(() -> near(centre(thumb), 0xff0000), 20_000);
            long after = Files.exists(thumb) ? Files.getLastModifiedTime(thumb).toMillis() : 0;
            Object at = RegressionSupport.get(c, "coverAt");
            check(blue && red && after > before && at instanceof Number n && Math.abs(n.doubleValue() - 0.2) < 1e-9,
                    "choosing the frame at 0.2 s as the cover redraws the library thumbnail from it (default cover " + (blue ? "blue" : "not found")
                            + ", after choosing " + (red ? "red" : "unchanged") + ", coverAt " + at + ")");
        } finally {
            lib.shutdown();
        }
    }

    /** Posting a shared clip to a Discord webhook (a local server stands in for Discord). */
    private void webhookTest() throws Exception {
        java.lang.reflect.Method post = RegressionSupport.methodNamed(net.evadeclient.clips.core.CloudShare.class, "postWebhook", 3);
        if (post == null) {
            RegressionSupport.skip("posting to a Discord webhook", "CloudShare.postWebhook(url, clip, link) isn't in this build");
            return;
        }
        Class<?>[] types = post.getParameterTypes();
        if (types[0] != String.class || types[1] != Clip.class || types[2] != String.class) {
            RegressionSupport.skip("posting to a Discord webhook", "postWebhook takes " + java.util.Arrays.toString(types) + ", not (url, clip, link)");
            return;
        }
        List<String> got = new CopyOnWriteArrayList<>();
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            got.add(ex.getRequestMethod());
            got.add(String.valueOf(ex.getRequestURI().getRawQuery()));
            got.add(new String(ex.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            byte[] reply = "{\"id\":\"1\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, reply.length);
            ex.getResponseBody().write(reply);
            ex.close();
        });
        server.start();
        try {
            Clip c = new Clip();
            c.id = "hook";
            c.title = "Clutch 1v3";
            c.game = "Minecraft";
            c.shareId = "abc123";
            c.shareUrl = "https://clips.evadeclient.com/c/abc123?k=k3yS3cret";
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/api/webhooks/123/token";
            Object cloud = java.lang.reflect.Modifier.isStatic(post.getModifiers()) ? null : new net.evadeclient.clips.core.CloudShare(new Settings());
            RegressionSupport.invoke(post, cloud, url, c, c.shareUrl);
            String method = got.size() > 0 ? got.get(0) : "", query = got.size() > 1 ? got.get(1) : "", body = got.size() > 2 ? got.get(2) : "";
            String content = "";
            boolean noPings = false;
            try {
                var j = com.google.gson.JsonParser.parseString(body).getAsJsonObject();
                content = j.has("content") ? j.get("content").getAsString() : "";
                noPings = j.has("allowed_mentions") && j.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").isEmpty();
            } catch (RuntimeException ignored) {}
            check("POST".equals(method) && query.contains("wait=true") && content.contains("Clutch 1v3") && content.contains("/c/abc123")
                            && !body.contains("k3yS3cret") && noPings,
                    "a shared clip posts to a Discord webhook with its title and link, no private key and no pings (\"" + content.replace("\n", " / ") + "\")");
        } finally {
            server.stop(0);
        }
    }

    private static Path copyInto(Path file, Path dir, String name) throws java.io.IOException {
        Files.createDirectories(dir);
        Path p = Library.unique(dir, name);
        Files.copy(file, p);
        return p;
    }

    private static boolean present(Library lib, Clip... clips) {
        for (Clip c : clips) if (lib.get(c.id) == null || !Files.exists(c.path(lib.root()))) return false;
        return true;
    }

    private static String titles(Library lib) {
        return lib.all().stream().map(c -> c.title).sorted().toList().toString();
    }

    /** The colour at the centre of an image file (-1 while it's missing or half-written). */
    private static int centre(Path img) {
        try {
            var im = javax.imageio.ImageIO.read(img.toFile());
            return im == null ? -1 : im.getRGB(im.getWidth() / 2, im.getHeight() / 2) & 0xffffff;
        } catch (Exception e) {
            return -1;
        }
    }

    private static boolean near(int rgb, int want) {
        return rgb >= 0 && Math.abs((rgb >> 16 & 255) - (want >> 16 & 255)) < 60 && Math.abs((rgb >> 8 & 255) - (want >> 8 & 255)) < 60
                && Math.abs((rgb & 255) - (want & 255)) < 60;
    }

    private static int code(java.net.http.HttpClient http, String url) throws Exception {
        return http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).build(), java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    /** Share of pixels close to {@code rgb} in a box. */
    private static double share(java.awt.image.BufferedImage img, int x0, int y0, int x1, int y1, int rgb) {
        int hit = 0, total = 0;
        for (int y = y0; y < y1; y += 2) for (int x = x0; x < x1; x += 2) {
            int p = img.getRGB(x, y);
            total++;
            if (Math.abs((p >> 16 & 255) - (rgb >> 16 & 255)) < 40 && Math.abs((p >> 8 & 255) - (rgb >> 8 & 255)) < 40 && Math.abs((p & 255) - (rgb & 255)) < 40) hit++;
        }
        return hit / (double) Math.max(1, total);
    }

    private static double whiteShareBox(java.awt.image.BufferedImage img, int x0, int y0, int x1, int y1) {
        return share(img, x0, y0, Math.min(x1, img.getWidth()), Math.min(y1, img.getHeight()), 0xffffff);
    }

    /** Share links + phone gallery against a running Evade Clips Share server (CLIPS_SHARE_URL). */
    private void shareTests(Library lib, Path dir) throws Exception {
        String base = System.getProperty("clips.shareUrl");
        if (base == null || base.isBlank()) { System.out.println("  SKIP  share links (set CLIPS_SHARE_URL to a running clips-share server)"); return; }
        Settings s = new Settings();
        s.cloudUrl = base;
        var cloud = new net.evadeclient.clips.core.CloudShare(s);
        cloud.partSizeOverride = 5 * 1024 * 1024;
        // A busy 3-track clip, big enough to need several upload parts.
        Path big = dir.resolve("big.mp4");
        Ffmpeg.run(List.of("-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=8,noise=alls=30:allf=t", "-f", "lavfi", "-i", "sine=f=440:d=8",
                "-f", "lavfi", "-i", "sine=f=220:d=8", "-map", "0", "-map", "1", "-map", "2", "-c:v", "libx264", "-preset", "ultrafast", "-b:v", "12M",
                "-c:a", "aac", "-metadata:s:a:0", "handler_name=Game", "-metadata:s:a:1", "handler_name=Mic", big.toString()));
        Clip c = lib.importFiles(List.of(big), true).get(0);
        for (int i = 0; i < 100 && !Files.exists(lib.thumb(c)); i++) Thread.sleep(100);
        c.edit = EditSpec.whole(c.duration);
        c.edit.captions.add(new EditSpec.Caption("shared!", 0, 2, "top", "meme"));
        String url = cloud.share(c, lib, null, null);
        check(url.startsWith(base + "/c/"), "share link created (" + url + ")");
        var http = java.net.http.HttpClient.newHttpClient();
        var pageRes = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        String pg = pageRes.body();
        String videoUrl = base + "/v/" + c.shareId + ".mp4";
        check(pageRes.statusCode() == 200 && pg.contains("og:video:type\" content=\"video/mp4") && pg.contains("/v/" + c.shareId + ".mp4\"")
                && pg.contains("og:image") && pg.contains("twitter:player:stream"), "share page has Discord/Twitter video embed tags");
        var full = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(videoUrl)).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
        Path got = dir.resolve("downloaded.mp4");
        Files.write(got, full.body());
        Ffmpeg.MediaInfo gi = Ffmpeg.probe(got);
        check(full.statusCode() == 200 && full.headers().firstValue("content-type").orElse("").equals("video/mp4")
                        && gi.audioTracks() == 1 && Math.abs(gi.duration() - c.duration) < 0.3 && "h264".equals(Ffmpeg.capture(List.of(Ffmpeg.ffprobe(), "-v", "error", "-select_streams", "v:0",
                        "-show_entries", "stream=codec_name", "-of", "csv=p=0", got.toString()), 10).trim()),
                String.format("edited 2-track clip is shared as a version that plays anywhere: %.1f MB, H.264, %d mixed audio track, %.2f s", full.body().length / 1e6, gi.audioTracks(), gi.duration()));
        var part = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(videoUrl)).header("Range", "bytes=100-199").build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
        var tail = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(videoUrl)).header("Range", "bytes=-50").build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
        byte[] fb = full.body();
        check(part.statusCode() == 206 && java.util.Arrays.equals(part.body(), java.util.Arrays.copyOfRange(fb, 100, 200))
                        && part.headers().firstValue("content-range").orElse("").equals("bytes 100-199/" + fb.length)
                        && tail.statusCode() == 206 && java.util.Arrays.equals(tail.body(), java.util.Arrays.copyOfRange(fb, fb.length - 50, fb.length)),
                "video is served in byte ranges (seeking in Discord, browsers and phones)");
        var th = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/t/" + c.shareId + ".jpg")).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
        check(th.statusCode() == 200 && th.body().length > 1000, "thumbnail for the link preview");
        String gallery = cloud.galleryUrl();
        var g1 = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(gallery)).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        var g2 = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(gallery.replaceAll("t=.*", "t=wrong"))).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        check(g1.statusCode() == 200 && g1.body().contains("/c/" + c.shareId) && g2.statusCode() == 404, "phone gallery lists the clip; a wrong link shows nothing");
        String again = cloud.share(c, lib, null, null);
        check(again.equals(url), "sharing an unchanged clip reuses its link");
        var bad = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/clips")).header("Authorization", "Bearer " + s.cloudAccount + ".nope").build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        var over = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/uploads")).header("Authorization", "Bearer " + s.cloudAccount + "." + s.cloudKey)
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"size\":60000000}")).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        check(bad.statusCode() == 401 && over.statusCode() == 413, "wrong key refused (401); upload past the storage quota refused (413)");
        // A big unedited H.264 clip is uploaded as-is, in several parts, and comes back byte-for-byte.
        Path raw = dir.resolve("raw.mp4");
        Ffmpeg.run(List.of("-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=8,noise=alls=30:allf=t", "-f", "lavfi", "-i", "sine=f=440:d=8",
                "-c:v", "libx264", "-preset", "ultrafast", "-b:v", "14M", "-c:a", "aac", "-movflags", "+faststart", raw.toString()));
        Clip rc = lib.importFiles(List.of(raw), true).get(0);
        for (int i = 0; i < 100 && !Files.exists(lib.thumb(rc)); i++) Thread.sleep(100);
        cloud.share(rc, lib, null, null);
        byte[] orig = Files.readAllBytes(rc.path(lib.root()));
        var back = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/v/" + rc.shareId + ".mp4")).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
        check(cloud.lastParts >= 2 && java.util.Arrays.equals(orig, back.body()),
                String.format("a %.1f MB clip uploads in %d parts and downloads byte-for-byte identical", orig.length / 1e6, cloud.lastParts));
        cloud.unshare(rc, lib);

        // Privacy: a private clip's page and video need the owner's gallery token.
        Path raw2 = rc.path(lib.root());
        Clip pc = lib.importFiles(List.of(Files.copy(raw2, dir.resolve("private.mp4"), java.nio.file.StandardCopyOption.REPLACE_EXISTING)), false).get(0);
        for (int i = 0; i < 100 && !Files.exists(lib.thumb(pc)); i++) Thread.sleep(100);
        pc.sharePrivate = true;
        String purl = cloud.share(pc, lib, null, null);
        int anon = code(http, base + "/c/" + pc.shareId), anonV = code(http, base + "/v/" + pc.shareId + ".mp4"), owner = code(http, purl);
        cloud.setVisibility(pc, lib, false);
        int afterPublic = code(http, base + "/c/" + pc.shareId);
        check(anon == 404 && anonV == 404 && owner == 200 && afterPublic == 200 && pc.shareUrl.equals(base + "/c/" + pc.shareId),
                "private clips need the owner's link; making it public opens it (" + anon + "/" + anonV + "/" + owner + "/" + afterPublic + ")");

        // Reports and takedowns: the owner is told which clip and why; the link explains it.
        var rep = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/report")).header("Content-Type", "application/json")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"clip\":\"" + pc.shareId + "\",\"reason\":\"copyright\",\"details\":\"my song\"}")).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        String adminTok = System.getProperty("clips.shareAdmin", "test-admin");
        var reports = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/admin/reports")).header("Authorization", "Admin " + adminTok).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        var rm = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/admin/remove")).header("Authorization", "Admin " + adminTok)
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"clip\":\"" + pc.shareId + "\",\"reason\":\"copyright\",\"note\":\"Music claim by Label X\"}")).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        var gonePage = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/c/" + pc.shareId)).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        var notes = cloud.newNotices();
        var notesAgain = cloud.newNotices();
        check(rep.statusCode() == 200 && reports.body().contains("my song") && rm.statusCode() == 200 && gonePage.statusCode() == 410
                        && gonePage.body().contains("copyright") && notes.size() == 1 && notes.get(0).get("title").getAsString().equals(pc.title)
                        && notes.get(0).get("note").getAsString().contains("Label X") && notesAgain.isEmpty(),
                "report → takedown: the link says why, and the owner gets one notice naming the clip and reason");

        // Phone upload (gallery token) is pulled into the library.
        String acct = s.cloudAccount;
        String gauth = "Gallery " + acct + "." + s.cloudViewToken;
        byte[] phoneBytes = Files.readAllBytes(raw2);
        var st = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/uploads")).header("Authorization", gauth)
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"title\":\"Phone clip\",\"game\":\"Minecraft\",\"size\":" + phoneBytes.length + "}")).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        var sj = com.google.gson.JsonParser.parseString(st.body()).getAsJsonObject();
        String pid = sj.get("clip").getAsString(), up = sj.get("uploadId").getAsString();
        var part1 = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/uploads/" + pid + "/1?uploadId=" + java.net.URLEncoder.encode(up, "UTF-8")))
                .header("Authorization", gauth).PUT(java.net.http.HttpRequest.BodyPublishers.ofByteArray(phoneBytes)).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        String etag = com.google.gson.JsonParser.parseString(part1.body()).getAsJsonObject().get("etag").getAsString();
        http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/uploads/" + pid + "/complete")).header("Authorization", gauth)
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"uploadId\":\"" + up + "\",\"parts\":[{\"partNumber\":1,\"etag\":\"" + etag + "\"}]}")).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        var galleryDelete = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/clips/" + pid)).header("Authorization", gauth).DELETE().build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        List<Clip> pulled = cloud.pullPhoneUploads(lib);
        List<Clip> pulledAgain = cloud.pullPhoneUploads(lib);
        check(galleryDelete.statusCode() == 401 && pulled.size() == 1 && pulled.get(0).title.equals("Phone clip") && pulled.get(0).game.equals("Minecraft")
                        && pulled.get(0).tags.contains("phone") && java.util.Arrays.equals(Files.readAllBytes(pulled.get(0).path(lib.root())), phoneBytes) && pulledAgain.isEmpty(),
                "a phone upload lands in the library once, byte-for-byte; the gallery link can upload but not delete");

        // The subdomain's landing page: launcher first, Minecraft only, and every download from evadeclient.com (one copy
        // of each file, so the two sites can't offer different builds under one version).
        var home = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/")).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        var noFollow = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
        var dlRes = noFollow.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/downloads/Evade-Clips.exe")).build(), java.net.http.HttpResponse.BodyHandlers.discarding());
        String dlTo = dlRes.headers().firstValue("Location").orElse("");
        var priv = noFollow.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/privacy")).build(), java.net.http.HttpResponse.BodyHandlers.discarding());
        var robots = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/robots.txt")).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        var built = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/version.json")).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        String hb = home.body();
        check(home.statusCode() == 200 && hb.contains("Get the Evade Launcher") && hb.contains("https://evadeclient.com/downloads/Evade-Installer.exe")
                        && !hb.contains("href=\"/downloads/") && !hb.contains("CS2") && !hb.contains("League")
                        && dlRes.statusCode() == 302 && dlTo.equals("https://evadeclient.com/downloads/Evade-Clips.exe"),
                "landing page: launcher first, Minecraft only, downloads redirect to evadeclient.com (" + dlRes.statusCode() + " → " + dlTo + ")");
        check(priv.statusCode() == 301 && priv.headers().firstValue("Location").orElse("").startsWith("https://evadeclient.com/privacy")
                        && robots.statusCode() == 200 && robots.body().contains("User-agent: *") && robots.body().contains("Disallow: /g/")
                        && built.statusCode() == 200 && built.body().contains("\"clips\""),
                "subdomain has /privacy, a real robots.txt and /version.json");

        cloud.unshare(pulled.get(0), lib);
        String id = c.shareId;
        cloud.unshare(c, lib);
        var gone = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/c/" + id)).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        var goneV = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/v/" + id + ".mp4")).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
        check(gone.statusCode() == 404 && goneV.statusCode() == 404 && cloud.list().getAsJsonArray("clips").isEmpty() && cloud.list().get("used").getAsLong() == 0,
                "stop sharing removes the page, the video and the storage use");
    }

    private static java.awt.image.BufferedImage frame(Path video, double t, Path dir) throws Exception {
        Path png = dir.resolve("frame-" + video.getFileName() + "-" + t + ".png");
        Ffmpeg.run(List.of("-ss", Library.fmt(t), "-i", video.toString(), "-frames:v", "1", png.toString()));
        return javax.imageio.ImageIO.read(png.toFile());
    }

    /** Share of near-white pixels in rows y0..y1. */
    private static double whiteShare(java.awt.image.BufferedImage img, int y0, int y1) {
        int white = 0, total = 0;
        for (int y = y0; y < y1; y += 2) for (int x = 0; x < img.getWidth(); x += 2) {
            int rgb = img.getRGB(x, y);
            total++;
            if ((rgb >> 16 & 255) > 235 && (rgb >> 8 & 255) > 235 && (rgb & 255) > 235) white++;
        }
        return white / (double) Math.max(1, total);
    }

    private static EditSpec simpleTrim(Clip c) {
        EditSpec t = EditSpec.whole(c.duration);
        t.segments.get(0).start = 2;
        t.segments.get(0).end = 6;
        return t;
    }

    private int finish() {
        System.out.println();
        System.out.println(failures.isEmpty() ? "ALL " + passed + " CHECKS PASSED" : failures.size() + " FAILED, " + passed + " passed");
        return failures.isEmpty() ? 0 : 1;
    }

    /**
     * "What you hear" (Windows speaker recording). The Windows part can't run here, so a stand-in source plays a tone
     * in two half-second bursts and delivers nothing in between, as Windows does when nothing plays. Real ffmpeg
     * reads the stream the way capture does: it must come out at real time, with the bursts and silence around them.
     */
    private void speakerTests(Path dir) throws Exception {
        byte[] g = net.evadeclient.clips.core.WasapiLoopback.guidBytes("BCDE0395-E52F-467C-8E3D-C4579291692E");
        byte[] want = {(byte) 0x95, 0x03, (byte) 0xDE, (byte) 0xBC, 0x2F, (byte) 0xE5, 0x7C, 0x46, (byte) 0x8E, 0x3D, (byte) 0xC4, 0x57, (byte) 0x92, (byte) 0x91, 0x69, 0x2E};
        check(java.util.Arrays.equals(g, want), "speaker recording: Windows component IDs are laid out the way Windows reads them");

        long t0 = System.nanoTime();
        long[] given = {0};
        net.evadeclient.clips.core.LoopbackAudio.Source tone = new net.evadeclient.clips.core.LoopbackAudio.Source() {
            public int rate() { return 48000; }
            public int read(float[] st) {
                double now = (System.nanoTime() - t0) / 1e9;
                boolean on = (now > 0.8 && now < 1.3) || (now > 2.0 && now < 2.5);
                long due = (long) (now * 48000);
                if (!on) { given[0] = due; return 0; } // nothing playing: Windows delivers nothing
                int n = (int) Math.min(due - given[0], st.length / 2);
                for (int i = 0; i < n; i++) {
                    float v = (float) (0.5 * Math.sin(2 * Math.PI * 1000 * (given[0] + i) / 48000.0));
                    st[i * 2] = v; st[i * 2 + 1] = v;
                }
                given[0] += n;
                return n;
            }
            public void close() {}
        };
        var loop = net.evadeclient.clips.core.LoopbackAudio.start(() -> tone);
        Path wav = dir.resolve("speakers.wav");
        List<String> cmd = new ArrayList<>(List.of(Ffmpeg.ffmpeg(), "-hide_banner", "-loglevel", "error", "-y"));
        cmd.addAll(loop.stream().ffmpegInput());
        cmd.addAll(List.of("-t", "3", wav.toString()));
        long start = System.nanoTime();
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String err = new String(p.getInputStream().readAllBytes());
        p.waitFor();
        double took = (System.nanoTime() - start) / 1e9;
        loop.stop();
        Process sd = new ProcessBuilder(Ffmpeg.ffmpeg(), "-hide_banner", "-i", wav.toString(), "-af", "silencedetect=n=-30dB:d=0.2", "-f", "null", "-")
                .redirectErrorStream(true).start();
        String log = new String(sd.getInputStream().readAllBytes());
        sd.waitFor();
        // the loud parts are the gaps between silences
        List<Double> ends = new ArrayList<>(), starts = new ArrayList<>();
        var m1 = java.util.regex.Pattern.compile("silence_end: ([0-9.]+)").matcher(log);
        while (m1.find()) ends.add(Double.parseDouble(m1.group(1)));
        var m2 = java.util.regex.Pattern.compile("silence_start: ([0-9.]+)").matcher(log);
        while (m2.find()) starts.add(Double.parseDouble(m2.group(1)));
        List<Double> bursts = new ArrayList<>();
        for (double e : ends) for (double s : starts) if (s > e) { bursts.add(s - e); break; }
        double length = 0;
        try { length = Double.parseDouble(Ffmpeg.capture(List.of(Ffmpeg.ffprobe(), "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", wav.toString()), 10).trim()); } catch (Exception ignored) {}
        boolean ok = err.isBlank() && Math.abs(length - 3) < 0.1 && took > 2.5 && took < 4.5
                && bursts.size() == 2 && bursts.stream().allMatch(b -> Math.abs(b - 0.5) < 0.1);
        check(ok, String.format(java.util.Locale.ROOT, "speaker recording streams to ffmpeg at real time (%.2f s of sound in %.2f s), with the two 0.5 s bursts (%s) and silence between%s",
                length, took, bursts, err.isBlank() ? "" : " (" + err.trim() + ")"));
    }
}
