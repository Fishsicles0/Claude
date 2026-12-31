package net.evadeclient.clips.core;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Files in the clips folder that aren't videos, and montages from long recordings (needs ffmpeg). */
class LibraryFilesTest {
    @TempDir Path dir;
    private Settings s;
    private Library lib;

    @BeforeEach
    void open() {
        assumeTrue(Ffmpeg.available(), "ffmpeg isn't installed");
        s = new Settings();
        s.clipsFolder = dir.resolve("clips").toString();
        lib = new Library(s);
        lib.load();
    }

    @AfterEach
    void close() { if (lib != null) lib.shutdown(); }

    private String scanLog() {
        PrintStream err = System.err;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        System.setErr(new PrintStream(out, true));
        try { lib.rescan(); } finally { System.setErr(err); }
        return out.toString();
    }

    @Test
    void anEmptyVideoIsReadOnceUntilItChanges() throws Exception {
        Path f = lib.folder(Clip.Kind.REPLAY).resolve("cut-off.ts");
        Files.createDirectories(f.getParent());
        Files.createFile(f);
        assertTrue(scanLog().contains("cut-off.ts"));
        assertFalse(scanLog().contains("cut-off.ts"), "read again although nothing changed");
        Files.delete(f);
        Ffmpeg.run(List.of("-y", "-f", "lavfi", "-i", "testsrc=s=320x180:r=30:d=1", "-pix_fmt", "yuv420p", f.toString()));
        scanLog();
        assertEquals(1, lib.all().size(), "a real video under the same name is found");
    }

    @Test
    void aFailedImportLeavesNothingBehind() throws Exception {
        Path fake = dir.resolve("notes.mp4");
        Files.writeString(fake, "not a video");
        assertTrue(lib.importFiles(List.of(fake), false).isEmpty());
        assertTrue(Files.exists(fake), "the original stays");
        assertFalse(Files.exists(lib.folder(Clip.Kind.IMPORT).resolve("notes.mp4")));
    }

    /** A montage of a late moment shows that moment: the picture is grey 100 before 20 s and 200 from there on. */
    @Test
    void aMontageTakesTheRightMoment() throws Exception {
        Path src = lib.folder(Clip.Kind.RECORDING).resolve("long.mp4");
        Files.createDirectories(src.getParent());
        Ffmpeg.run(List.of("-y", "-f", "lavfi", "-i", "color=0x646464:s=320x180:r=30:d=20", "-f", "lavfi", "-i", "color=0xC8C8C8:s=320x180:r=30:d=10",
                "-filter_complex", "[0][1]concat=n=2", "-pix_fmt", "yuv420p", src.toString()));
        Clip c = lib.addExisting(src, Clip.Kind.RECORDING, "Long", "Minecraft");
        c.edit = EditSpec.whole(c.duration);
        c.edit.segments.get(0).start = 19;
        c.edit.segments.get(0).end = 21;
        Exporter.Options o = new Exporter.Options();
        o.gpu = false;
        o.transition = "none";
        Path out = dir.resolve("m.mp4");
        Exporter.montage(List.of(c), lib.root(), o, out, null, null);
        assertEquals(2, Ffmpeg.probe(out).duration(), 0.1);
        assertEquals(100, grey(out, 0.8), 6);
        assertEquals(200, grey(out, 1.2), 6);
    }

    /** Presets with their own frame rate never finished once the clip had a zoom, a punch or a shake. */
    @Test
    @org.junit.jupiter.api.Timeout(value = 60, threadMode = org.junit.jupiter.api.Timeout.ThreadMode.SEPARATE_THREAD)
    void zoomedClipsExportWithEveryPreset() throws Exception {
        Path src = dir.resolve("zoom.mp4");
        Ffmpeg.run(List.of("-y", "-f", "lavfi", "-i", "testsrc=s=320x180:r=30:d=2", "-f", "lavfi", "-i", "sine=d=2", "-pix_fmt", "yuv420p", "-c:a", "aac", src.toString()));
        Clip c = lib.addExisting(src, Clip.Kind.RECORDING, "Zoom", "Minecraft");
        for (String fit : List.of("crop", "blur", "split")) for (Exporter.Preset p : List.of(Exporter.Preset.SHORTS, Exporter.Preset.YOUTUBE, Exporter.Preset.DISCORD, Exporter.Preset.GIF)) {
            EditSpec e = EditSpec.whole(c.duration);
            e.splitAt(1);
            e.aspect = "9:16";
            e.fitMode = fit;
            e.zooms.add(new EditSpec.ZoomKey(0.2, 1, 0.5, 0.5));
            e.zooms.add(new EditSpec.ZoomKey(1, 2, 0.3, 0.6));
            e.effects.add(new EditSpec.Effect("punch", 0.5, ""));
            e.effects.add(new EditSpec.Effect("shake", 1.2, ""));
            Exporter.Options o = new Exporter.Options();
            o.gpu = false;
            o.preset = p;
            if (p != Exporter.Preset.GIF) o.maxHeight = 180;
            Path out = dir.resolve("z-" + fit + "-" + p + "." + p.ext);
            Exporter.export(c.path(lib.root()), c, e, o, out, null, null);
            assertEquals(2, Ffmpeg.probe(out).duration(), 0.15, fit + " " + p);
        }
    }

    /** A four second clip whose sound is only {@code sound} seconds long. */
    private Clip clip(String name, double sound) throws Exception {
        Path src = Files.createDirectories(lib.folder(Clip.Kind.RECORDING)).resolve(name + ".mkv");
        Ffmpeg.run(List.of("-y", "-f", "lavfi", "-i", "testsrc=s=320x180:r=30:d=4", "-f", "lavfi", "-i", "sine=d=" + sound, "-pix_fmt", "yuv420p", "-c:a", "aac", src.toString()));
        return lib.addExisting(src, Clip.Kind.RECORDING, name, "Minecraft");
    }

    /** A slow-motion ramp, a rewind near the end and a very short ramp (its pieces are shorter than atempo's window). */
    private static EditSpec busy() {
        EditSpec e = EditSpec.whole(4);
        e.splitAt(0.8); e.splitAt(1); e.splitAt(2.2); e.splitAt(3.6);
        e.segments.get(1).rampTo = 2;
        e.segments.get(2).rampTo = 0.25;
        e.segments.get(4).rewind = true;
        return e;
    }

    private static double streamLength(Path f, String type) throws Exception {
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-i", f.toString(), "-map", "0:" + type, "-f", "null", "-progress", "pipe:1", "-").redirectError(ProcessBuilder.Redirect.DISCARD).start();
        double last = -1;
        for (String l : new String(p.getInputStream().readAllBytes()).split("\\R")) if (l.startsWith("out_time_us=") && !l.endsWith("N/A")) last = Long.parseLong(l.substring(12)) / 1e6;
        return last;
    }

    /** Ramps came out up to half too short, some stalled the export, and sound that ends early failed it. */
    @Test
    @org.junit.jupiter.api.Timeout(value = 90, threadMode = org.junit.jupiter.api.Timeout.ThreadMode.SEPARATE_THREAD)
    void rampsAndRewindsKeepTheirLengthEvenWhenTheSoundEndsEarly() throws Exception {
        for (double sound : new double[] {4, 2}) {
            Clip c = clip("busy" + (int) sound, sound);
            EditSpec e = busy();
            for (Exporter.Preset p : List.of(Exporter.Preset.SOURCE, Exporter.Preset.GIF)) for (boolean loud : new boolean[] {false, true}) {
                if (p == Exporter.Preset.GIF && loud) continue;
                Exporter.Options o = new Exporter.Options();
                o.gpu = false;
                o.preset = p;
                o.normalize = loud;
                Path out = dir.resolve("b" + sound + p + loud + "." + p.ext);
                Exporter.export(c.path(lib.root()), c, e, o, out, null, null);
                assertEquals(e.outputDuration(), streamLength(out, "v"), 0.1, "picture " + sound + " " + p + " " + loud);
                if (p != Exporter.Preset.GIF) assertEquals(e.outputDuration(), streamLength(out, "a"), 0.13, "sound " + sound + " " + loud);
            }
        }
    }

    /** A short, almost silent clip came out as loud hiss, and a silent one failed. */
    @Test
    void evenLoudnessLeavesShortQuietClipsQuiet() throws Exception {
        for (String sound : List.of("anoisesrc=d=1.5:a=0.0001", "anullsrc=d=1.5")) {
            Path src = dir.resolve("quiet.mkv"), out = dir.resolve("quiet-out.mp4");
            Ffmpeg.run(List.of("-y", "-f", "lavfi", "-i", "testsrc=s=320x180:r=30:d=1.5", "-f", "lavfi", "-i", sound, "-pix_fmt", "yuv420p", "-c:a", "pcm_f32le", src.toString()));
            Clip c = lib.addExisting(src, Clip.Kind.RECORDING, "Quiet", "Minecraft");
            Exporter.Options o = new Exporter.Options();
            o.gpu = false;
            o.normalize = true;
            Exporter.export(c.path(lib.root()), c, EditSpec.whole(1.5), o, out, null, null);
            Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-i", out.toString(), "-vn", "-ac", "1", "-f", "s16le", "-").redirectError(ProcessBuilder.Redirect.DISCARD).start();
            byte[] pcm = p.getInputStream().readAllBytes();
            int peak = 0;
            for (int i = 0; i + 1 < pcm.length; i += 2) peak = Math.max(peak, Math.abs((short) (pcm[i] & 255 | pcm[i + 1] << 8)));
            assertTrue(pcm.length > 100_000 && peak < 100, sound + ": " + pcm.length + " bytes, peak " + peak);
        }
    }

    /** With the clips drive unplugged for a moment, a rescan forgot every clip, and the next save wiped the index. */
    @Test
    void aMissingClipsFolderDoesNotForgetTheClips() throws Exception {
        Clip c = clip("keep", 4);
        c.title = "My best fight";
        lib.save();
        Path away = dir.resolve("unplugged");
        Files.move(lib.root(), away);
        lib.rescan();
        assertThrows(java.io.IOException.class, () -> lib.makeCover(c));
        assertThrows(java.io.IOException.class, () -> lib.makeStrip(c));
        assertFalse(Files.exists(lib.root()), "wrote something where the drive used to be");
        Files.move(away, lib.root());
        lib.save();
        lib.load();
        assertEquals(List.of("My best fight"), lib.all().stream().map(x -> x.title).toList());
        // The app started before the drive was there, and saves a clip once it is.
        Files.move(lib.root(), away);
        lib.load();
        Files.move(away, lib.root());
        lib.save();
        assertEquals(List.of("My best fight"), lib.all().stream().map(x -> x.title).toList());
    }

    /** An index damaged by a power cut comes back as it was the last time the app opened it. */
    @Test
    void aDamagedIndexIsRestoredFromTheLastGoodCopy() throws Exception {
        Clip c = clip("keep", 4);
        c.title = "My best fight";
        lib.save();
        lib.load();
        Files.write(lib.metaDir().resolve("library.json"), new byte[4096]); // what NTFS leaves behind
        lib.load();
        assertEquals(List.of("My best fight"), lib.all().stream().map(x -> x.title).toList());
    }

    /** Old replays aren't "deleted" (forgotten) while the drive they're on is away. */
    @Test
    void anUnpluggedDriveIsNotCleanedUp() throws Exception {
        Clip c = clip("old", 4);
        c.kind = Clip.Kind.REPLAY;
        c.created = 1;
        lib.save();
        Path away = dir.resolve("unplugged");
        Files.move(lib.root(), away);
        s.replayMaxAgeDays = 7;
        lib.sweepOldReplays();
        lib.save();
        assertEquals(1, lib.all().size());
        assertFalse(Files.exists(lib.root()), "wrote something where the drive used to be");
    }

    /** A screenshot or cover at the very end (or where only sound is left) had no frame to show. */
    @Test
    void aStillAtTheEndShowsTheLastFrame() throws Exception {
        Clip c = clip("end", 5); // the sound goes on for a second after the picture
        for (double t : new double[] {0, 3.9, 4, 4.5, c.duration, c.duration + 1}) {
            Path png = dir.resolve("still-" + t + ".png");
            Library.still(c.path(lib.root()), t, "null", png);
            assertTrue(Files.exists(png) && Files.size(png) > 1000, "no picture at " + t);
        }
    }

    private int grey(Path video, double at) throws Exception {
        Path png = dir.resolve("f" + at + ".png");
        Ffmpeg.run(List.of("-y", "-ss", Library.fmt(at), "-i", video.toString(), "-frames:v", "1", png.toString()));
        var img = javax.imageio.ImageIO.read(png.toFile());
        return img.getRGB(img.getWidth() / 2, img.getHeight() / 2) & 255;
    }
}
