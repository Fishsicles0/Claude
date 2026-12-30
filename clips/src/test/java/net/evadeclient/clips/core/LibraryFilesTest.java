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

    private int grey(Path video, double at) throws Exception {
        Path png = dir.resolve("f" + at + ".png");
        Ffmpeg.run(List.of("-y", "-ss", Library.fmt(at), "-i", video.toString(), "-frames:v", "1", png.toString()));
        var img = javax.imageio.ImageIO.read(png.toFile());
        return img.getRGB(img.getWidth() / 2, img.getHeight() / 2) & 255;
    }
}
