package net.evadeclient.clips.ui;

import net.evadeclient.clips.core.Ffmpeg;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What the editor's player shows while paused. */
class VideoPlayerTest {
    @TempDir Path dir;

    /** A recording's sound can outlast its picture: at the end there is no new frame, so the last one is shown. */
    @Test
    void theEndOfAClipShowsItsLastFrame() throws Exception {
        assumeTrue(Ffmpeg.available(), "ffmpeg isn't installed");
        Path f = dir.resolve("a.mp4");
        // black, then white from 2 s on; the sound goes on for 1.5 s after the picture
        Ffmpeg.run(List.of("-f", "lavfi", "-i", "color=black:s=320x180:r=30:d=2", "-f", "lavfi", "-i", "color=white:s=320x180:r=30:d=1",
                "-f", "lavfi", "-i", "sine=440:d=4.5", "-filter_complex", "[0:v][1:v]concat=n=2:v=1[v]", "-map", "[v]", "-map", "2:a",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", f.toString()));
        Path png = dir.resolve("end.png");
        net.evadeclient.clips.core.Library.still(f, 4.5, "null", png);
        assertTrue(grey(javax.imageio.ImageIO.read(png.toFile())) > 200, "a screenshot at the end is the last frame");
        LinkedBlockingQueue<BufferedImage> frames = new LinkedBlockingQueue<>();
        VideoPlayer p = new VideoPlayer((img, t) -> frames.add(img));
        try {
            p.open(f, 4.5, 30, true, 320, 180);
            assertTrue(grey(frames.poll(10, TimeUnit.SECONDS)) < 60, "the first frame is black");
            p.seek(4.5);
            BufferedImage last = frames.poll(10, TimeUnit.SECONDS);
            assertNotNull(last, "nothing shown at the end");
            assertTrue(grey(last) > 200, "the last frame is white");
        } finally {
            p.close();
        }
    }

    private static int grey(BufferedImage i) { assertNotNull(i); return i.getRGB(i.getWidth() / 2, i.getHeight() / 2) & 0xff; }
}
