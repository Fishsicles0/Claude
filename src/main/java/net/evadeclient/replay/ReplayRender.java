package net.evadeclient.replay;

import net.evadeclient.util.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.evadeclient.EvadeClient;
import net.evadeclient.util.Notifications;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Renders a replay to video, frame by frame: the game's clock is taken over so every frame is exactly 1/fps of
 * a second of the replay (following speed keyframes), however long each frame takes to draw. Frames are read
 * straight off the GPU and piped to ffmpeg (Evade Clips' copy, or one on the PATH) as H.264 MP4; without ffmpeg
 * the built-in encoder is used. Any resolution: the game renders at the chosen size even if the window is smaller.
 * Game audio is mixed in step with the frames (see {@link ReplayAudio}) and muxed into the MP4.
 * <p>
 * Also: an image sequence instead of a video (one PNG per frame, the sound as a WAV), a depth map in step with the
 * picture (white near, black far), and 360° / VR 3D 360° videos: each video frame is then 6 (or 12) square game
 * frames, one per cube face (per eye), drawn at the same moment of the replay and stitched by {@link Sphere}.
 */
public final class ReplayRender {
    private static final Minecraft mc = Minecraft.getInstance();
    private static volatile ReplayRender current;

    private final ReplayPlayer player;
    private final int fps, from, to, quality;
    /** Size of the video (or images) made; the game draws at renderW x renderH (a cube face, for 360°). */
    private final int width, height, renderW, renderH;
    private final Path out;
    private final boolean png, sphere, stereo, depthOn;
    /** Game frames per video frame: 1, 6 (360°) or 12 (VR 3D 360°), and which one this is. */
    private final int passes;
    private int pass;
    private Sphere stitcher;
    private final byte[][] faces;
    /** Move the replay on by one video frame before the next game frame (the last one was fully captured). */
    private boolean advanceNext;
    /** 360°: views still to draw (not captured) before the first frame, while the world all round is built. */
    private int warmup;
    private int warmupFrames;
    private float[] pendingDepth;
    private int depthW, depthH;
    private float depthFar = 256, depthRange = 192;
    /** 26.x draws with reversed depth (1 at the camera, 0 far away); 1.21 the usual way round. */
    private static final boolean REVERSED_DEPTH =
            //#if MC26
            //$$ true;
            //#else
            false;
            //#endif
    private Process depthFfmpeg;
    private OutputStream depthPipe;
    private Path depthOut;
    private long depthFrames;
    /** Sound: "sounds" (game sounds), "music" (game sounds and music) or "off". */
    private final String audioMode;
    private boolean audioOn;
    private ReplayAudio.Capture audio;
    private Path videoFile;
    private String ffmpegPath;
    private String warning;
    private int origW, origH;
    private boolean started;
    private int settled;
    private long clockMs, frames;
    /** Where the clock and the replay stood when rendering began: every frame's time is counted from here. */
    private long clockStart;
    private double timeStart;
    private double replayTime;
    private Process ffmpeg;
    private OutputStream pipe;
    private org.jcodec.api.SequenceEncoder jcodec;
    /** Frames for the encoder thread: picture (one per game frame) and depth (one per video frame). */
    private record Item(byte[] color, int pass, float[] depth, int w, int h) {
        static final Item END = new Item(null, -1, null, 0, 0);
    }
    private final BlockingQueue<Item> queue = new ArrayBlockingQueue<>(14);
    private Thread writer;
    private volatile Throwable writeError;
    private volatile int pendingReadbacks;
    private boolean finishing;
    private String error;
    private final long startedAt = System.currentTimeMillis();

    private ReplayRender(ReplayPlayer player, ReplayProject.Render r, Path out) {
        this.player = player;
        this.fps = Math.max(10, Math.min(240, r.fps));
        int ww = mc.getWindow().getWidth(), wh = mc.getWindow().getHeight();
        this.png = r.png();
        this.sphere = r.sphere();
        this.stereo = r.stereo();
        this.depthOn = r.depth && !sphere;
        if (sphere) {
            // 360°: the chosen size's long side is the sphere's width (4K by default); each cube face a third of it,
            // so the stitched picture keeps all its detail
            int w = r.width > 0 ? Math.max(r.width, r.height) : 3840;
            w = Math.max(1024, Math.min(8192, w)) & ~7;
            this.width = w;
            this.height = stereo ? w : w / 2;
            int face = Math.min(4096, (w / 3) & ~1);
            this.renderW = this.renderH = face;
            this.passes = stereo ? 12 : 6;
        } else {
            this.width = (r.width > 0 ? r.width : ww) & ~1;
            this.height = (r.height > 0 ? r.height : wh) & ~1;
            this.renderW = width;
            this.renderH = height;
            this.passes = 1;
        }
        this.faces = new byte[passes][];
        ReplayProject pr = player.project;
        pr.sort();
        int a = r.from >= 0 ? r.from : pr.hasPath() ? (int) Math.floor(pr.camera.get(0).tick) : player.startTick();
        int b = r.to >= 0 ? r.to : pr.hasPath() ? (int) Math.ceil(pr.camera.get(pr.camera.size() - 1).tick) : player.endTick();
        this.from = Math.max(player.startTick(), Math.min(a, player.endTick()));
        this.to = Math.max(this.from + 1, Math.min(b, player.endTick()));
        this.quality = Math.max(12, Math.min(35, r.quality));
        this.out = out;
        this.audioMode = r.audio == null ? "sounds" : r.audio;
    }

    public static boolean rendering() { return current != null; }
    public static ReplayRender current() { return current; }

    /** Starts rendering the current replay with its project's render settings. */
    public static Path start() {
        ReplayPlayer p = ReplayPlayer.current();
        if (p == null || current != null) return null;
        Path dir = mc.gameDirectory.toPath().resolve("evade").resolve("renders");
        ReplayProject.Render settings = p.project.render;
        String name = p.meta.name.replaceAll("[\\\\/:*?\"<>|]+", "_") + " " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH.mm.ss"))
                + (settings.sphere() ? (settings.stereo() ? " 360 3D" : " 360") : "");
        // an image sequence goes in a folder of its own
        ReplayRender r = new ReplayRender(p, settings, dir.resolve(settings.png() ? name : name + ".mp4"));
        current = r;
        // the sound engine moves to the loopback device before the seek, so it's settled by the first frame
        if (!r.audioMode.equals("off")) {
            r.audioOn = ReplayAudio.enable();
            if (!r.audioOn) r.warning = "no sound (your audio system can't render offline)";
        }
        mc.setScreen(null);
        p.setPlaying(false);
        p.seek(r.from);
        return r.out;
    }

    public int from() { return from; }
    public int to() { return to; }
    public Path output() { return out; }
    public double progress() { return Math.max(0, Math.min(1, (player.tick() - from) / (double) Math.max(1, to - from))); }
    public long frames() { return frames; }
    public boolean hasAudio() { return audioOn; }

    // ------------------------------------------------------------------ the clock

    /** The time the game's frame loop sees: real time normally, a fixed step per frame while rendering. */
    public static long clock(long real) {
        ReplayRender r = current;
        if (r == null) return real;
        return r.nextClock(real);
    }

    /** The clock {@link #clock} handed out last this frame, for a second read of the same frame (26.x UI time). */
    public static long sameClock(long real) {
        ReplayRender r = current;
        return r != null && r.started ? r.clockMs : real;
    }

    private long nextClock(long real) {
        if (!started) {
            // wait for the seek to the start and for the world to be fully drawn, then take over the clock
            if (player.seeking() || mc.level == null || mc.screen != null || mc.levelRenderer == null
                    || !mc.levelRenderer.hasRenderedAllSections()) { settled = 0; return real; }
            if (++settled < 20) return real;
            try { begin(); } catch (Exception e) { fail("Couldn't start rendering: " + e.getMessage()); return real; }
            clockMs = clockStart = real;
            replayTime = timeStart = player.tick();
            return clockMs;
        }
        // the 360° views (and a frame whose picture couldn't be read yet) are all drawn at the same moment
        if (!advanceNext) return clockMs;
        advanceNext = false;
        // each video frame moves the replay on by 1/fps of a second, scaled by the speed keyframes
        replayTime = player.project.advance(replayTime, 1.0 / fps);
        ReplayAudio.setTimeScale(player.project.render.slowSound ? player.project.speedAt(replayTime) : 1);
        // counted from the start, not frame by frame: the clock is whole milliseconds, and rounding 16.67 up to 17
        // every frame ran a 60 fps video 2% fast (a slow-motion one up to 20%), away from its sound and keyframes
        clockMs = clockStart + Math.round((replayTime - timeStart) * 50);
        return clockMs;
    }

    private void begin() throws IOException {
        Files.createDirectories(out.getParent());
        origW = mc.getWindow().getWidth();
        origH = mc.getWindow().getHeight();
        if (renderW != origW || renderH != origH) resize(renderW, renderH);
        if (sphere) {
            stitcher = new Sphere(renderW, width, stereo ? 2 : 1);
            // turn round every way a few times first, so the world behind the camera is built before the first frame
            warmup = passes * 4;
        }
        if (png) Files.createDirectories(out);
        player.setSpeed(1);
        player.setPlaying(true);
        String ff = findFfmpeg();
        ffmpegPath = ff;
        videoFile = out;
        if (audioOn) {
            // whatever played while seeking to the start would all come out at once on the first frame
            mc.getSoundManager().stop();
            String base = out.getFileName().toString().replaceAll("\\.mp4$", "");
            audio = new ReplayAudio.Capture(out.resolveSibling("." + base + ".audio.pcm"));
            if (ff != null && !png) videoFile = out.resolveSibling("." + base + ".video.mp4");
        }
        if (depthOn) {
            String base = out.getFileName().toString().replaceAll("\\.mp4$", "") + " depth";
            depthOut = png || ff == null ? out.resolveSibling(base) : out.resolveSibling(base + ".mp4");
        }
        // 360° frames are stitched top row first; frames straight off the GPU come bottom row first
        String flip = sphere ? "null" : "vflip";
        if (ff != null) {
            List<String> cmd = new ArrayList<>(List.of(ff, "-hide_banner", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgba",
                    "-s", width + "x" + height, "-r", String.valueOf(fps), "-i", "-", "-vf", flip));
            if (png) cmd.addAll(List.of("-f", "image2", "-start_number", "1", out.resolve("frame_%06d.png").toString()));
            else {
                cmd.addAll(List.of("-c:v", "libx264", "-preset", "medium", "-crf", String.valueOf(quality), "-pix_fmt", "yuv420p"));
                // a 360° video keeps its index at the end, where the 360° tag is added afterwards without moving anything
                if (!sphere) cmd.addAll(List.of("-movflags", "+faststart"));
                cmd.add(videoFile.toString());
            }
            ffmpeg = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            pipe = ffmpeg.getOutputStream();
            if (depthOn) {
                Files.createDirectories(png ? depthOut : depthOut.getParent());
                List<String> dc = new ArrayList<>(List.of(ff, "-hide_banner", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "gray16le",
                        "-s", renderW + "x" + renderH, "-r", String.valueOf(fps), "-i", "-", "-vf", "vflip"));
                if (png) dc.addAll(List.of("-pix_fmt", "gray16be", "-f", "image2", "-start_number", "1", depthOut.resolve("depth_%06d.png").toString()));
                else dc.addAll(List.of("-c:v", "libx264", "-preset", "medium", "-crf", String.valueOf(quality), "-pix_fmt", "yuv420p",
                        "-movflags", "+faststart", depthOut.toString()));
                depthFfmpeg = new ProcessBuilder(dc).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                depthPipe = depthFfmpeg.getOutputStream();
            }
        } else if (!png) {
            jcodec = org.jcodec.api.SequenceEncoder.createSequenceEncoder(out.toFile(), fps);
        }
        if (depthOn && depthPipe == null) Files.createDirectories(depthOut);
        writer = new Thread(this::writeLoop, "Evade replay encoder");
        writer.setDaemon(true);
        writer.start();
        started = true;
    }

    // ------------------------------------------------------------------ frames

    /** After each frame is drawn: copy it off the GPU (asynchronously, in order) and queue it for the encoder. */
    public static void onFrameDrawn() {
        ReplayRender r = current;
        if (r == null || r.finishing) return;
        if (ReplayPlayer.current() != r.player) { r.fail("Render stopped: the replay was closed"); return; }
        if (!r.started) return;
        if (Keys.keyDown(InputConstants.KEY_ESCAPE)) { r.fail(CANCELLED); return; }
        if (r.writeError != null) { r.fail("Encoding failed: " + r.writeError.getMessage()); return; }
        if (r.warmup > 0) {
            // keep turning until every side has been built (up to ~10 s of frames on a slow machine)
            boolean built = mc.levelRenderer != null && mc.levelRenderer.hasRenderedAllSections();
            if (--r.warmup <= 0 && !built && ++r.warmupFrames < 600) r.warmup = r.passes;
            r.pass = (r.pass + 1) % r.passes;
            return;
        }
        // not read (the window is still settling at the render size): this view is drawn again next frame
        if (!r.capture()) return;
        if (r.pass == 0 && r.pendingDepth != null) {
            try { r.queue.put(new Item(null, 0, r.pendingDepth, r.depthW, r.depthH)); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        r.pendingDepth = null;
        if (++r.pass < r.passes) return;
        r.pass = 0;
        r.advanceNext = true;
        r.frames++;
        if (r.audio != null) {
            if (r.audioMode.equals("sounds")) mc.getMusicManager().stopPlaying();
            try { r.audio.advance(1.0 / r.fps); }
            catch (Exception e) { r.fail("Recording the sound failed: " + e.getMessage()); return; }
        }
        if (r.player.tick() >= r.to) r.finish();
        else if (r.frames % 15 == 0) mc.getWindow().setTitle(String.format(Locale.ROOT, "Evade - rendering %d%% (Esc to cancel)", Math.round(r.progress() * 100)));
    }

    /** Reads this game frame's picture off the GPU (asynchronously). False if it couldn't be read this frame. */
    private boolean capture() {
        RenderTarget fb = mc.getMainRenderTarget();
        GpuTexture tex = fb.getColorTexture();
        if (tex == null) return false;
        int w = fb.width, h = fb.height;
        if (w != renderW || h != renderH) return false; // a resize is still settling
        int px = tex.getFormat().pixelSize();
        int thisPass = pass;
        GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Evade replay frame", 9, (long) w * h * px);
        CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
        pendingReadbacks++;
        enc.copyTextureToBuffer(tex, buffer, 0L, () -> {
            try (GpuBuffer.MappedView view = enc.mapBuffer(buffer, true, false)) {
                byte[] frame = new byte[w * h * 4];
                if (px == 4) view.data().get(0, frame);
                else for (int i = 0; i < w * h; i++) {
                    int c = view.data().getInt(i * px);
                    frame[i * 4] = (byte) c; frame[i * 4 + 1] = (byte) (c >> 8); frame[i * 4 + 2] = (byte) (c >> 16); frame[i * 4 + 3] = (byte) 255;
                }
                queue.put(new Item(frame, thisPass, null, w, h));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                buffer.close();
                pendingReadbacks--;
            }
        }, 0);
        return true;
    }

    private void writeLoop() {
        try {
            long images = 0;
            while (true) {
                Item it = queue.take();
                if (it == Item.END) break;
                if (it.depth() != null) { writeDepth(it); continue; }
                byte[] f = it.color();
                if (sphere) {
                    faces[it.pass()] = f;
                    if (it.pass() != passes - 1) continue;
                    f = stitcher.stitch(faces);
                }
                if (pipe != null) pipe.write(f);
                else if (png) writePng(f, !sphere, out.resolve(String.format(Locale.ROOT, "frame_%06d.png", ++images)));
                else encodeJcodec(f, !sphere);
            }
            if (pipe != null) {
                pipe.close();
                if (ffmpeg.waitFor() != 0) throw new IOException("ffmpeg stopped early (is the disk full?)");
            }
            if (depthPipe != null) { depthPipe.close(); depthFfmpeg.waitFor(); }
            if (jcodec != null) jcodec.finish();
        } catch (Throwable t) {
            writeError = t;
            // keep emptying the queue until the end: the game may be waiting for room in it right now
            try { while (queue.take() != Item.END) { } } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    /**
     * One depth frame: the depth buffer's values turned into distance from the camera, white at the camera fading to
     * black at the edge of the render distance (and the sky) along a square-root curve, 16 bits a pixel.
     */
    private void writeDepth(Item it) throws IOException {
        float[] d = it.depth();
        int n = it.w() * it.h();
        double near = 0.05, far = depthFar, range = Math.max(16, Math.min(depthRange, far));
        byte[] g = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            // depth is linear in 1/distance: 0 at the near plane and 1 at the far one (the other way round when reversed)
            double dv = REVERSED_DEPTH ? d[i] : 1 - d[i];
            double dist = near * far / (near + dv * (far - near));
            // square root: more of the 16 bits go to what's near, where the detail is (linear left a near scene all white)
            int v = (int) Math.round(Math.max(0, Math.min(1, 1 - Math.sqrt(dist / range))) * 65535);
            g[i * 2] = (byte) v;
            g[i * 2 + 1] = (byte) (v >> 8);
        }
        depthFrames++;
        if (depthPipe != null) { depthPipe.write(g); return; }
        // no ffmpeg: 16-bit PNGs (rows are bottom first)
        var img = new java.awt.image.BufferedImage(it.w(), it.h(), java.awt.image.BufferedImage.TYPE_USHORT_GRAY);
        short[] px = ((java.awt.image.DataBufferUShort) img.getRaster().getDataBuffer()).getData();
        for (int y = 0; y < it.h(); y++) {
            int src = (it.h() - 1 - y) * it.w(), dst = y * it.w();
            for (int x = 0; x < it.w(); x++) px[dst + x] = (short) ((g[(src + x) * 2] & 0xFF) | (g[(src + x) * 2 + 1] << 8));
        }
        javax.imageio.ImageIO.write(img, "png", depthOut.resolve(String.format(Locale.ROOT, "depth_%06d.png", depthFrames)).toFile());
    }

    /** One frame as a PNG without ffmpeg. */
    private void writePng(byte[] rgba, boolean bottomFirst, Path file) throws IOException {
        var img = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        int[] px = ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
        for (int y = 0; y < height; y++) {
            int src = (bottomFirst ? height - 1 - y : y) * width * 4, dst = y * width;
            for (int x = 0; x < width; x++, src += 4)
                px[dst + x] = (rgba[src] & 0xFF) << 16 | (rgba[src + 1] & 0xFF) << 8 | (rgba[src + 2] & 0xFF);
        }
        javax.imageio.ImageIO.write(img, "png", file.toFile());
    }

    private void encodeJcodec(byte[] rgba, boolean bottomFirst) throws IOException {
        var pic = org.jcodec.common.model.Picture.create(width, height, org.jcodec.common.model.ColorSpace.RGB);
        byte[] d = pic.getPlaneData(0);
        for (int y = 0; y < height; y++) {
            int src = (bottomFirst ? height - 1 - y : y) * width * 4, dst = y * width * 3;
            for (int x = 0; x < width; x++, src += 4, dst += 3) {
                d[dst] = (byte) ((rgba[src] & 0xFF) - 128);
                d[dst + 1] = (byte) ((rgba[src + 1] & 0xFF) - 128);
                d[dst + 2] = (byte) ((rgba[src + 2] & 0xFF) - 128);
            }
        }
        jcodec.encodeNativeFrame(pic);
    }

    // ------------------------------------------------------------------ 360° and depth, read by the render hooks

    /** A 360° render is drawing its views (each game frame is one cube face). */
    public static boolean sphereView() {
        ReplayRender r = current;
        return r != null && r.started && r.sphere && !r.finishing;
    }

    /** The cube face being drawn this game frame: 0 front, 1 right, 2 back, 3 left, 4 up, 5 down. */
    public static int sphereFace() { ReplayRender r = current; return r == null ? 0 : r.pass % 6; }

    /** For VR 3D: -1 the left eye, +1 the right eye; 0 for a normal 360° render. */
    public static int sphereEye() { ReplayRender r = current; return r == null || !r.stereo ? 0 : r.pass < 6 ? -1 : 1; }

    /** This game frame starts a new video frame (the first view of it). */
    public static boolean firstView() { ReplayRender r = current; return r == null || r.pass == 0; }

    /**
     * After the world is drawn, before the hand and the HUD (which clear it): reads the depth buffer for the depth map.
     */
    public static void onWorldDrawn() {
        ReplayRender r = current;
        if (r == null || !r.started || r.finishing || !r.depthOn || r.depthFailed || r.pass != 0) return;
        RenderTarget fb = mc.getMainRenderTarget();
        if (fb.width != r.renderW || fb.height != r.renderH || fb.getDepthTexture() == null) return;
        // the game's own far plane (render distance x 4, or the clouds' range), so depth values convert exactly
        int blocks = mc.options.getEffectiveRenderDistance() * 16;
        r.depthFar = Math.max(blocks * 4f, mc.options.cloudRange().get() * 16);
        r.depthRange = blocks;
        try {
            //#if MC26
            //$$ r.readDepthAsync(fb.getDepthTexture());
            //#else
            r.readDepthGl(fb.getDepthTexture());
            //#endif
        } catch (Exception e) {
            EvadeClient.LOG.warn("Replay depth map: couldn't read the depth buffer", e);
            r.depthFailed = true;
        }
    }

    private boolean depthFailed;

    /** OpenGL: copies the depth texture straight into memory (the frame waits for it; renders aren't real time). */
    private void readDepthGl(GpuTexture t) {
        //#if MC26
        //$$ throw new IllegalStateException("26.x reads depth through the GPU layer");
        //#else
        if (!(t instanceof com.mojang.blaze3d.opengl.GlTexture gt)) throw new IllegalStateException("not an OpenGL texture");
        int w = t.getWidth(0), h = t.getHeight(0);
        java.nio.FloatBuffer buf = org.lwjgl.system.MemoryUtil.memAllocFloat(w * h);
        try {
            com.mojang.blaze3d.opengl.GlStateManager._glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, 0);
            int before = com.mojang.blaze3d.opengl.GlStateManager._getInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
            com.mojang.blaze3d.opengl.GlStateManager._bindTexture(gt.glId());
            // The game leaves the row length of the last picture it read (a screenshot, an earlier video). With a wider one
            // left over, OpenGL would write past the end of buf.
            org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL12.GL_PACK_ROW_LENGTH, 0);
            org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL12.GL_PACK_SKIP_ROWS, 0);
            org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL12.GL_PACK_SKIP_PIXELS, 0);
            org.lwjgl.opengl.GL11.glGetTexImage(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_DEPTH_COMPONENT, org.lwjgl.opengl.GL11.GL_FLOAT, buf);
            com.mojang.blaze3d.opengl.GlStateManager._bindTexture(before);
            int err = org.lwjgl.opengl.GL11.glGetError();
            if (err != 0) throw new IllegalStateException("OpenGL error " + err);
            float[] d = new float[w * h];
            buf.get(d);
            pendingDepth = d;
            depthW = w;
            depthH = h;
        } finally {
            org.lwjgl.system.MemoryUtil.memFree(buf);
        }
        //#endif
    }

    /** Through the game's GPU layer (any backend): read back in order with the frames. */
    private void readDepthAsync(GpuTexture t) {
        int w = t.getWidth(0), h = t.getHeight(0);
        GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Evade replay depth", 9, (long) w * h * 4);
        CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
        pendingReadbacks++;
        enc.copyTextureToBuffer(t, buffer, 0L, () -> {
            try (GpuBuffer.MappedView view = enc.mapBuffer(buffer, true, false)) {
                float[] d = new float[w * h];
                view.data().order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(d);
                queue.put(new Item(null, 0, d, w, h));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                buffer.close();
                pendingReadbacks--;
            }
        }, 0);
    }

    // ------------------------------------------------------------------ ending

    private void finish() {
        finishing = true;
        Thread t = new Thread(() -> {
            // let the last readbacks arrive, then end the stream
            long wait = System.currentTimeMillis() + 5000;
            while (pendingReadbacks > 0 && System.currentTimeMillis() < wait) {
                try { Thread.sleep(20); } catch (InterruptedException ignored) {}
            }
            try { queue.put(Item.END); writer.join(600_000); } catch (InterruptedException ignored) {}
            String err = writeError == null ? null : "Encoding failed: " + writeError.getMessage();
            if (err == null && audio != null) err = addAudio();
            if (err == null && sphere && !png && ffmpegPath != null && !Sphere.tagMp4(out, stereo))
                warning = "couldn't mark it as 360° (YouTube's Spatial Media Metadata Injector can)";
            String result = err;
            mc.execute(() -> done(result));
        }, "Evade replay finish");
        t.setDaemon(true);
        t.start();
    }

    /** Puts the recorded sound into the video (or next to it as a WAV when there's no ffmpeg). Returns an error, or null. */
    private String addAudio() {
        try {
            audio.close();
            if (ffmpegPath == null || png) {
                // beside the video, or in the image sequence's folder
                if (png) { audio.toWav(out.resolve("sound.wav")); return null; }
                audio.toWav(out.resolveSibling(out.getFileName().toString().replaceAll("\\.mp4$", "") + ".wav"));
                warning = "sound saved next to it as a .wav (install ffmpeg to get it inside the video)";
                return null;
            }
            List<String> cmd = new ArrayList<>(List.of(ffmpegPath, "-hide_banner", "-loglevel", "error", "-y",
                    "-i", videoFile.toString(),
                    "-f", "s16le", "-ar", String.valueOf(ReplayAudio.RATE), "-ac", String.valueOf(ReplayAudio.CHANNELS), "-i", audio.file.toString(),
                    "-map", "0:v", "-map", "1:a", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-shortest"));
            if (!sphere) cmd.addAll(List.of("-movflags", "+faststart"));
            cmd.add(out.toString());
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String log = new String(p.getInputStream().readAllBytes());
            if (p.waitFor() != 0 || !Files.isRegularFile(out)) {
                EvadeClient.LOG.warn("Replay audio: muxing failed: {}", log.trim());
                Files.move(videoFile, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                warning = "no sound (couldn't add it to the video)";
            }
            return null;
        } catch (Exception e) {
            return "Adding the sound failed: " + e.getMessage();
        } finally {
            cleanTemp();
        }
    }

    private void cleanTemp() {
        try {
            if (audio != null) { audio.close(); Files.deleteIfExists(audio.file); }
            if (videoFile != null && !videoFile.equals(out)) Files.deleteIfExists(videoFile);
        } catch (IOException ignored) {}
    }

    private void fail(String why) {
        if (finishing) return;
        finishing = true;
        error = why;
        if (writer != null) {
            queue.clear();
            queue.offer(Item.END);
            if (ffmpeg != null) ffmpeg.destroy();
            if (depthFfmpeg != null) depthFfmpeg.destroy();
        }
        done(why);
    }

    private void done(String err) {
        current = null;
        if (audioOn) ReplayAudio.disable();
        if (started && (renderW != origW || renderH != origH)) resize(origW, origH);
        mc.updateTitle();
        player.setPlaying(false);
        lastResult = err == null ? out : null;
        lastError = err;
        if (err != null) {
            Notifications.push("Render", err, false);
            if (ffmpeg != null) try { ffmpeg.waitFor(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            cleanTemp();
            deleteOutput(out);
            if (depthOut != null) deleteOutput(depthOut);
            return;
        }
        if (depthOn && (depthFailed || depthFrames == 0)) {
            if (depthOut != null) deleteOutput(depthOut);
            depthOut = null;
            warning = (warning == null ? "" : warning + "; ") + "no depth map (this graphics setup can't read the depth buffer)";
        }
        long secs = (System.currentTimeMillis() - startedAt) / 1000;
        Notifications.push("Render done", frames + " frames in " + secs + " s: " + out.getFileName() + (warning != null ? " — " + warning : ""), warning == null);
        lastAudioPeak = audio != null ? audio.peak() : -1;
        EvadeClient.LOG.info("Replay rendered to {} ({} frames, {}x{} at {} fps, {}{}sound: {})", out, frames, width, height, fps,
                sphere ? (stereo ? "360 3D, " : "360, ") : "", depthOn ? "depth " + depthFrames + " frames, " : "",
                audio != null ? audio.samples() + " samples, peak " + audio.peak() : warning != null ? warning : "off");
        lastDepth = depthOn ? depthOut : null;
        // Evade Clips takes videos; an image sequence stays in its folder
        if (!png) sendToClips(out);
    }

    /** What {@link #lastError} says when the player stopped the render with Esc. */
    static final String CANCELLED = "Render cancelled";
    public static volatile Path lastResult;
    public static volatile String lastError;
    /** The last render's depth map (a video or a folder of PNGs), or null. */
    public static volatile Path lastDepth;
    /** Loudest sample in the last render's sound (-1 = rendered without sound). */
    public static volatile long lastAudioPeak = -1;

    // ------------------------------------------------------------------ helpers

    private static void deleteOutput(Path p) {
        try {
            if (Files.isDirectory(p)) {
                try (var s = Files.walk(p)) {
                    s.sorted(java.util.Comparator.reverseOrder()).forEach(f -> { try { Files.deleteIfExists(f); } catch (IOException ignored) {} });
                }
            } else Files.deleteIfExists(p);
        } catch (IOException ignored) {}
    }

    /** Renders at any size: the game draws into a framebuffer of this size whatever the window is. */
    private static void resize(int w, int h) {
        var acc = (net.evadeclient.mixin.WindowAccessor) (Object) mc.getWindow();
        acc.evade$setFramebufferWidth(w);
        acc.evade$setFramebufferHeight(h);
        mc.resizeDisplay();
    }

    static String findFfmpeg() {
        String prop = System.getProperty("evade.ffmpeg");
        if (prop != null && Files.isRegularFile(Path.of(prop))) return prop;
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        String exe = win ? "ffmpeg.exe" : "ffmpeg";
        Path clips = win && System.getenv("APPDATA") != null ? Path.of(System.getenv("APPDATA"), "EvadeClips")
                : Path.of(System.getProperty("user.home"), ".evade-clips");
        for (Path c : List.of(clips.resolve("ffmpeg").resolve("bin").resolve(exe), clips.resolve("ffmpeg").resolve(exe))) {
            if (Files.isRegularFile(c)) return c.toString();
        }
        String path = System.getenv("PATH");
        if (path != null) for (String d : path.split(java.io.File.pathSeparator)) {
            Path c = Path.of(d, exe);
            if (Files.isRegularFile(c)) return c.toString();
        }
        return null;
    }

    /** Puts the video in Evade Clips' library when it's running, so it's ready to edit and share. */
    private static void sendToClips(Path file) {
        Thread t = new Thread(() -> {
            try {
                var http = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(1)).build();
                var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:47821/import?path="
                        + java.net.URLEncoder.encode(file.toAbsolutePath().toString(), java.nio.charset.StandardCharsets.UTF_8)
                        + "&title=" + java.net.URLEncoder.encode(file.getFileName().toString().replace(".mp4", ""), java.nio.charset.StandardCharsets.UTF_8) + "&client=evade"))
                        .timeout(java.time.Duration.ofSeconds(10)).POST(java.net.http.HttpRequest.BodyPublishers.noBody()).build();
                var res = http.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 200) {
                    mc.execute(() -> Notifications.push("Evade Clips", "Render added to your library", true));
                    String id = null;
                    try {
                        var o = com.google.gson.JsonParser.parseString(res.body()).getAsJsonObject();
                        if (o.has("id") && o.get("id").isJsonPrimitive()) id = o.get("id").getAsString();
                    } catch (RuntimeException ignored) {}
                    RenderQueue.imported(file, id);
                } else RenderQueue.imported(file, null);
            } catch (Exception ignored) {
                // Evade Clips isn't running: the video is in .minecraft/evade/renders
                RenderQueue.imported(file, null);
            }
        }, "Evade render to Clips");
        t.setDaemon(true);
        t.start();
    }
}
