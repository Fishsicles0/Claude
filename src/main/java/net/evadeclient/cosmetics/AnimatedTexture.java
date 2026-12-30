package net.evadeclient.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * A cosmetic texture that may be a vertical strip of animation frames (item.json {@code animation}, see
 * site-src/cosmetics/README.md). Every wearer shares one frame-sized texture per item, and it is written again only when
 * what is shown changes: a new frame, or (with {@code interpolate}) the next of a few blend steps between two frames.
 * The strip lives on the graphics card and is blended there ({@link FrameBlender}); until the game's shaders are loaded,
 * and on versions without it, the frame is blended here and uploaded. A still texture is uploaded once and never
 * touched again. All items run on one clock, so everyone wearing an item sees the same frame.
 */
public final class AnimatedTexture {
    /** Most frames an animation may have, and the largest frame side / whole strip height in pixels. */
    static final int MAX_FRAMES = 64, MAX_FRAME_SIDE = 1024, MAX_HEIGHT = 4096;

    /** One step of the frame order: which frame and for how many ticks. */
    public record Step(int frame, float ticks) {}

    /** The parsed {@code animation} object (null = a still texture). */
    public record Spec(int frames, float frametime, boolean interpolate, List<Step> order) {
        public static Spec parse(JsonElement e) {
            if (e == null || !e.isJsonObject()) return null;
            JsonObject o = e.getAsJsonObject();
            int frames = o.has("frames") ? o.get("frames").getAsInt() : 1;
            if (frames < 1 || frames > MAX_FRAMES) throw new IllegalArgumentException("animation frames must be 1.." + MAX_FRAMES);
            float ft = Math.max(0.5f, o.has("frametime") ? o.get("frametime").getAsFloat() : 1f);
            if (!Float.isFinite(ft) || ft > 20 * 60) throw new IllegalArgumentException("bad frametime");
            boolean interp = o.has("interpolate") && o.get("interpolate").getAsBoolean();
            List<Step> order = new ArrayList<>();
            if (o.has("order") && o.get("order").isJsonArray()) {
                JsonArray a = o.getAsJsonArray("order");
                if (a.size() > 256) throw new IllegalArgumentException("animation order too long");
                for (JsonElement s : a) {
                    int idx;
                    float t = ft;
                    if (s.isJsonObject()) {
                        idx = s.getAsJsonObject().get("index").getAsInt();
                        if (s.getAsJsonObject().has("time")) t = Math.max(0.5f, s.getAsJsonObject().get("time").getAsFloat());
                    } else idx = s.getAsInt();
                    if (idx < 0 || idx >= frames) throw new IllegalArgumentException("animation order names a missing frame");
                    order.add(new Step(idx, t));
                }
            }
            if (order.isEmpty()) for (int i = 0; i < frames; i++) order.add(new Step(i, ft));
            return new Spec(frames, ft, interp, List.copyOf(order));
        }

        float cycleTicks() {
            float sum = 0;
            for (Step s : order) sum += s.ticks;
            return sum;
        }
    }

    public final Identifier id;
    public final int frameW, frameH, frames;
    private final Spec spec;
    private int[] strip;                  // the frames as raw pixels (null for a still texture: the GPU copy is all there is)
    private int[] blend;                         // scratch for a blended frame
    private DynamicTexture tex;                  // null once the graphics card does the blending
    //#if MC26
    //#else
    private FrameBlender gpu;
    //#endif
    private final String name;
    private int shownKey = -1;
    /** Past its first frame (made while loading): being drawn, so worth its place on the graphics card. */
    private boolean onScreen;
    private long lastFrameNo = -1;
    /** Uploads since load (tests and the profiler read this). */
    public int uploads;
    /** The frame drawn at the last update, for tests. */
    public int shownFrame;
    /** Some pixels are partly see-through (glass): bones using it are drawn translucent, sorted. */
    public final boolean partialAlpha;

    /**
     * Unpacks a texture and its raw pixels (any thread). The caller closes the image, or hands it to a texture.
     */
    static CosmeticAssets.Picture unpack(byte[] png) throws IOException {
        NativeImage img = NativeImage.read(png);
        try {
            if (img.getHeight() > MAX_HEIGHT || img.getWidth() > MAX_FRAME_SIDE)
                throw new IOException("texture too large (" + img.getWidth() + "x" + img.getHeight() + ")");
            boolean partial = false;
            int[] raw = img.getPixelsABGR();             // one bulk read; alpha is the top byte in either order
            for (int c : raw) {
                int al = c >>> 24;
                if (al > 12 && al < 243) { partial = true; break; }
            }
            return new CosmeticAssets.Picture(img, raw, partial);
        } catch (IOException | RuntimeException e) {
            img.close();
            throw e;
        }
    }

    /**
     * Takes over {@code pic} (from {@link #unpack}); with a spec its height must be exactly {@code frames} frames of {@code frameW x frameW*aspect}.
     * {@code aspect} is the model's UV height / width (1 for thumbnails).
     */
    AnimatedTexture(Identifier id, CosmeticAssets.Picture pic, Spec spec, float aspect, String name) throws IOException {
        NativeImage img = pic.img();
        try {
            int w = img.getWidth(), h = img.getHeight();
            int n = spec == null ? 1 : spec.frames();
            if (h % n != 0) throw new IOException("texture height " + h + " is not " + n + " equal frames");
            int fh = h / n;
            if (spec != null && n > 1 && aspect > 0 && Math.abs(fh - w * aspect) > 0.51f)
                throw new IOException("frame is " + w + "x" + fh + ", the model's UV space wants " + w + "x" + Math.round(w * aspect));
            this.name = name;
            this.partialAlpha = pic.partialAlpha();
            this.id = id;
            this.frameW = w;
            this.frameH = fh;
            this.frames = n;
            this.spec = n > 1 ? spec : null;
            if (this.spec == null) {
                // still: the image itself becomes the texture (one upload, no CPU copy kept beyond the texture's own)
                strip = null;
                tex = new DynamicTexture(() -> name, img);
                uploads = 1;
            } else {
                strip = pic.raw();
                img.close();
                tex = new DynamicTexture(() -> name, w, fh, false);
                copyFrame(0, 0, 0);
            }
            Minecraft.getInstance().getTextureManager().register(id, tex);
        } catch (IOException | RuntimeException e) {
            img.close();
            throw e;
        }
    }

    /** Main and graphics memory it takes: the strip (on either side), the frame on the CPU and its GPU copy. */
    long bytes() {
        boolean strips = strip != null;
        //#if MC26
        //#else
        strips |= gpu != null;
        //#endif
        return (strips ? 4L * frameW * frameH * frames : 0) + 8L * frameW * frameH;
    }

    public boolean animated() { return spec != null; }
    /** Blends between its frames (so a few frames still move smoothly). */
    public boolean blends() { return spec != null && spec.interpolate(); }
    /** Plays its frames in a hand-timed order (item.json animation "order"). */
    public boolean ordered() {
        if (spec == null) return false;
        if (spec.order().size() != spec.frames()) return true;
        for (int i = 0; i < spec.frames(); i++) {
            Step st = spec.order().get(i);
            if (st.frame() != i || st.ticks() != spec.frametime()) return true;
        }
        return false;
    }

    /** Tests: a frame-sized picture shown in place of the art (null = the art again), and the art it covers. */
    private int[] override, saved;

    /**
     * Tests: shows {@code argb} (frameW x frameH, row by row) instead of the art, the animation held, until called
     * with null, which puts the art back. Render thread.
     */
    public void overrideForTest(int[] argb) {
        //#if MC26
        //#else
        if (gpu != null) {
            if (argb != null) {
                if (argb.length != frameW * frameH) throw new IllegalArgumentException("override is not one frame");
                gpu.showForTest(argb);
            }
            override = argb;
            shownKey = -1;
            lastFrameNo = -1;
            return;
        }
        //#endif
        NativeImage dst = tex.getPixels();
        if (dst == null) return;
        if (argb != null) {
            if (argb.length != frameW * frameH) throw new IllegalArgumentException("override is not one frame");
            if (override == null && strip == null) {
                saved = new int[frameW * frameH];
                for (int y = 0; y < frameH; y++) for (int x = 0; x < frameW; x++) saved[y * frameW + x] = dst.getPixel(x, y);
            }
            override = argb;
            for (int y = 0; y < frameH; y++) for (int x = 0; x < frameW; x++) dst.setPixel(x, y, argb[y * frameW + x]);
            tex.upload();
            return;
        }
        if (override == null) return;
        override = null;
        if (saved != null) {
            for (int y = 0; y < frameH; y++) for (int x = 0; x < frameW; x++) dst.setPixel(x, y, saved[y * frameW + x]);
            saved = null;
            tex.upload();
        }
        shownKey = -1;
        lastFrameNo = -1;
    }

    /** Ticks on the shared clock (20 per second, fractional). */
    public static double clockTicks() { return Util.getNanos() / 50_000_000.0; }

    /**
     * Brings the GPU copy up to date for now; costs nothing unless the visible frame (or blend step) changed. Call it
     * before drawing; many calls in one frame are free.
     */
    public void update() { update(0L); }

    private long movedAt;

    /**
     * Same, but only once {@code restNanos} have passed since it last moved. Moving a large texture is the dearest thing
     * a cosmetic does, so players further off ask less often; anyone close asks every frame and keeps it smooth.
     */
    public void update(long restNanos) {
        if (spec == null || override != null) return;
        if (restNanos > 0 && Util.getNanos() - movedAt < restNanos) return;
        long frameNo = renderFrame();
        if (frameNo == lastFrameNo) return;
        lastFrameNo = frameNo;
        update(clockTicks());
    }

    /** Same, at an explicit time in ticks (tests, the Wardrobe). */
    public void update(double ticks) {
        if (spec == null || override != null) return;
        double cycle = spec.cycleTicks();
        double t = ticks % cycle;
        if (t < 0) t += cycle;
        List<Step> order = spec.order();
        int i = 0;
        while (i < order.size() - 1 && t >= order.get(i).ticks()) { t -= order.get(i).ticks(); i++; }
        Step cur = order.get(i), next = order.get((i + 1) % order.size());
        int a = cur.frame(), b = next.frame(), step = 0, steps = 1;
        if (spec.interpolate() && a != b) {
            // a few blend steps per frame: about 30 changes a second, smooth to the eye, cheap to upload
            steps = Math.max(2, Math.min(12, Math.round(cur.ticks() * 1.5f)));
            step = (int) Math.min(steps - 1, Math.floor(t / cur.ticks() * steps));
        }
        int key = (a * MAX_FRAMES + b) * 16 + step;
        if (key == shownKey) return;
        shownKey = key;
        onScreen = true;
        shownFrame = a;
        long t0 = System.nanoTime();
        copyFrame(a, b, step / (float) steps);
        movedAt = Util.getNanos();
        CosmeticsPerf.textureNanos += System.nanoTime() - t0;
        CosmeticsPerf.textureUploads++;
    }

    /**
     * Fills the frame texture with frame {@code a} blended toward {@code b} by {@code f}, and uploads it once. Works on
     * plain int arrays and writes the frame into the texture's memory in one bulk copy (per-pixel get/set calls were
     * slow enough to cost real frame rate with many animated items on screen).
     */
    private void copyFrame(int a, int b, float f) {
        //#if MC26
        //#else
        if (gpu == null && tex != null && strip != null && onScreen && FrameBlender.ready(frameH * frames)) {
            gpu = new FrameBlender(name, strip, frameW, frameH, frames);
            gpu.show(a, b, f);
            Minecraft.getInstance().getTextureManager().register(id, gpu);   // closes the uploaded one it replaces
            tex = null;
            strip = null;
            blend = null;
            uploads++;
            return;
        }
        if (gpu != null) {
            gpu.show(a, b, f);
            uploads++;
            return;
        }
        //#endif
        NativeImage dst = tex.getPixels();
        if (dst == null || strip == null) return;
        int n = frameW * frameH, oa = a * n, ob = b * n;
        java.nio.IntBuffer out = org.lwjgl.system.MemoryUtil.memIntBuffer(dst.getPointer(), n);
        if (f <= 0f || a == b) {
            out.put(strip, oa, n);
        } else {
            if (blend == null) blend = new int[n];
            int wb = Math.round(f * 256), wa = 256 - wb;
            int[] px = strip, bl = blend;
            for (int i = 0; i < n; i++) {
                int ca = px[oa + i], cb = px[ob + i];
                if (ca == cb) { bl[i] = ca; continue; }
                int rb = (((ca & 0x00ff00ff) * wa + (cb & 0x00ff00ff) * wb) >>> 8) & 0x00ff00ff;
                int ag = (((ca >>> 8) & 0x00ff00ff) * wa + ((cb >>> 8) & 0x00ff00ff) * wb) & 0xff00ff00;
                bl[i] = rb | ag;
            }
            out.put(bl, 0, n);
        }
        tex.upload();
        uploads++;
    }

    private static long renderFrame() {
        // one update per rendered frame at most, whichever player or screen asks first
        return Util.getNanos() / 4_000_000L;   // 4 ms buckets: never more than 250 checks a second
    }

    /** Frame index and blend for GUI drawing of a strip (thumbnails): {frame a, frame b, blend 0..1}. */
    public static float[] frameAt(Spec spec, double ticks) {
        if (spec == null || spec.frames() <= 1) return new float[]{0, 0, 0};
        double cycle = spec.cycleTicks();
        double t = ticks % cycle;
        List<Step> order = spec.order();
        int i = 0;
        while (i < order.size() - 1 && t >= order.get(i).ticks()) { t -= order.get(i).ticks(); i++; }
        Step cur = order.get(i), next = order.get((i + 1) % order.size());
        return new float[]{cur.frame(), next.frame(), spec.interpolate() ? (float) (t / cur.ticks()) : 0f};
    }
}
