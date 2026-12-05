package net.evadeclient.gametest;

import net.evadeclient.util.GameUi;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.cosmetics.AnimatedTexture;
import net.evadeclient.cosmetics.CosmeticAssets;
import net.evadeclient.cosmetics.CosmeticItem;
import net.evadeclient.cosmetics.CosmeticModel;
import net.evadeclient.cosmetics.CosmeticsApi;
import net.evadeclient.cosmetics.CosmeticsCatalog;
import net.evadeclient.cosmetics.Slot;
import net.evadeclient.cosmetics.Wardrobe;
import net.evadeclient.module.misc.Cosmetics;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Per-face UV rotation, checked on the real player: every bundled item whose model turns a face's art in the texture
 * ({@code "rotation"} on a face; the generator stores the face as {@code rect = np.rot90(face, rotation)}) is worn and
 * photographed from behind. Then a probe replaces its texture: each face painted red | green over blue | yellow as seen
 * from outside and turned into its rect the generator's way. The outer face has to read R G / B Y on screen: drawn
 * sideways, upside down or mirrored (v2.9.2 under Sodium: "Snow Peak points left") it reads otherwise and fails. The real
 * art's match against its own face art turned 0 / 90 / 180 / 270 is logged too. The region is found by a diff against
 * the same view with nothing worn. Sodium (libs/test-mods) must be loaded for this to cover the v2.9.2 case.
 * Screenshots: build/run/clientGameTest/screenshots/capeorient-*.png. Quick run: {@code -Devade.capetest=true}.
 */
public final class CapeOrientationTest {
    /** Compared at the face's proportions (a cape is 10 x 16 units), two samples a unit. */
    private static final int CW = 20, CH = 32;
    /** Left out on each side (the collar, the thin edges and the arms showing past them), a fraction of the size. */
    private static final float TRIM = 0.08f;

    private CapeOrientationTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    /** {@code -Devade.capetest=true}: a world, this test, and stop. */
    static void focused(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            sp.getServer().runCommand("time set day");
            ctx.waitTicks(20);
            if (Boolean.getBoolean("evade.capeseq")) { // -Devade.capeseq=true: the full suite's cosmetics tests first, in order
                CosmeticsTest.run(ctx, sp);
                CosmeticsFreeTest.run(ctx, sp);
                CosmeticsQualityTest.run(ctx, sp);
            }
            run(ctx, sp);
        }
        EvadeClient.LOG.info("[gametest] capetest: done, stopping");
        Runtime.getRuntime().halt(0);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        int fov = ctx.computeOnClient(c -> c.options.fov().get());
        var clouds = ctx.computeOnClient(c -> c.options.cloudStatus().get());
        // a still scene: the shots are diffed against the empty one, so nothing else may move (clouds drift, the sky
        // darkens, rain falls); earlier tests in the full suite leave all of these on
        server.runCommand("time set day");
        server.runCommand("weather clear");
        server.runCommand("gamerule doDaylightCycle false");
        server.runCommand("gamerule advance_time false");
        server.runCommand("tp @a 0 -60 0 0 0");
        server.runCommand("clear @a");
        // nothing else in view may move between the empty shot and the probes: earlier tests leave dropped items
        // (bobbing and spinning next to the player) and other entities behind
        server.runCommand("kill @e[type=!player]");
        server.runCommand("effect clear @a");
        ctx.runOnClient(c -> {
            Wardrobe.setTestMode(true);
            Wardrobe.resetForTest();
            CosmeticsApi.transport = CapeOrientationTest::mock;
            CosmeticsCatalog.ignoreRemoteForTest = true;
            CosmeticsCatalog.loadBundled();
            Cosmetics m = Cosmetics.get();
            m.setEnabled(true);
            m.showMine.set(true);
            m.hideInCombat.set(false);
            m.particles.set(0.0);
            CosmeticAssets.preloadBundled();
            c.options.keyShift.setDown(false);
            c.player.setShiftKeyDown(false);
            c.player.setYRot(0f);
            c.player.setXRot(0f);
            c.player.setYBodyRot(0f);
            c.player.setYHeadRot(0f);
            c.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            GameUi.setHudHidden(true);
            c.options.fov().set(45);
            c.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);   // the cape larger on screen (all of it in view), so its art can be told apart
        });
        ctx.waitTicks(30);

        // every bundled item with a turned face
        List<String> turned = new ArrayList<>();
        List<String> uncovered = new ArrayList<>();
        for (String id : ctx.computeOnClient(c -> CosmeticsCatalog.all().stream().filter(i -> i.bundled && i.hasModel()).map(i -> i.id).toList())) {
            JsonObject model = json("/assets/evade/cosmetics/" + id + "/model.json");
            if (model == null || !turnsFaces(model)) continue;
            Slot slot = ctx.computeOnClient(c -> CosmeticsCatalog.get(id).slot);
            if (slot == Slot.CAPE) turned.add(id); else uncovered.add(id + "(" + slot + ")");
        }
        check(uncovered.isEmpty(), "Cape orientation: every item with turned faces is a cape this test covers (extend it for " + uncovered + ")");
        check(turned.size() >= 4 && turned.contains("snow_peak_cape") && turned.contains("void_eye_cape"),
                "Cape orientation: " + turned.size() + " capes turn their faces' art in the texture");

        // Sodium (in libs/test-mods) redraws vanilla cuboids from their box-UV arguments: the case that broke v2.9.2
        EvadeClient.LOG.info("[gametest] cape orientation: Sodium {}", net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium") ? "loaded" : "NOT loaded (run scripts/fetch-test-mods.py)");
        BufferedImage bg = shot(ctx, "capeorient-none");
        StringBuilder bad = new StringBuilder(), probes = new StringBuilder(), scores = new StringBuilder();
        for (String id : turned) {
            ctx.runOnClient(c -> {
                Wardrobe.resetForTest();
                // white: a colourable cape's tint would shift the probe's colours
                check(Wardrobe.equip(Slot.CAPE, id, 0xFFFFFF), "Cape orientation: equip " + id);
            });
            ctx.waitTicks(12);
            CosmeticItem item = ctx.computeOnClient(c -> CosmeticsCatalog.get(id));
            // 1. the real art, against its own upright face art turned 0 / 90 / 180 / 270 (logged: busy or repeating
            //    art can't always tell its turns apart, so the probe below is what decides)
            BufferedImage img = shot(ctx, "capeorient-" + id);
            float[] seen = region(bg, img);
            float[][] art = faceArt(id, item, "north");
            if (seen != null && art != null) {
                float[] sc = new float[4];
                for (int k = 0; k < 4; k++) sc[k] = ncc(seen, sample(trim(transform(art, k, false))));
                scores.append(String.format(Locale.ROOT, "%s %.2f/%.2f/%.2f/%.2f; ", id, sc[0], sc[1], sc[2], sc[3]));
            }
            // 2. a probe in place of the art: every face painted, as seen from outside, red | green over blue | yellow,
            //    and put in its rect turned by its rotation exactly as the generator does. From behind, the outer face
            //    has to read red | green over blue | yellow; anything else names the turn (or mirror) it was drawn with.
            JsonObject model = json("/assets/evade/cosmetics/" + id + "/model.json");
            boolean set = ctx.computeOnClient(c -> {
                CosmeticModel cm = CosmeticAssets.model(item);
                if (cm == null || cm.texture() == null) return false;
                AnimatedTexture t = cm.texture();
                t.overrideForTest(probe(model, t.frameW, t.frameH));
                if (cm.glow() != null) cm.glow().overrideForTest(new int[cm.glow().frameW * cm.glow().frameH]);   // no glow
                return true;
            });
            if (!set) { bad.append(id).append("=no-texture "); continue; }
            ctx.waitTicks(3);
            BufferedImage pimg = shot(ctx, "capeorient-probe-" + id);
            // Late in the full suite the probe texture can take a few more frames to reach the GPU (the old art is still
            // on screen): read once more after a longer wait before calling it wrong. A real turn reads the same twice.
            String first = readProbe(bg, pimg);
            if (!first.equals("upright")) {
                EvadeClient.LOG.info("[gametest] cape orientation: {} first read {}, reading again", id, first);
                ctx.waitTicks(10);
                pimg = shot(ctx, "capeorient-probe2-" + id);
            }
            ctx.runOnClient(c -> {
                CosmeticModel cm = CosmeticAssets.model(item);
                cm.texture().overrideForTest(null);
                if (cm.glow() != null) cm.glow().overrideForTest(null);
            });
            String read = readProbe(bg, pimg);
            probes.append(id).append('=').append(read).append(' ');
            if (!read.equals("upright")) bad.append(id).append(" drawn ").append(read).append(' ');
        }
        ctx.runOnClient(c -> {
            Wardrobe.resetForTest();
            GameUi.setHudHidden(false);
            c.options.setCameraType(CameraType.FIRST_PERSON);
            c.options.fov().set(fov);
            c.options.cloudStatus().set(clouds);
        });
        server.runCommand("gamerule doDaylightCycle true");   // back to the default for the tests after this one
        server.runCommand("gamerule advance_time true");
        EvadeClient.LOG.info("[gametest] cape orientation, real art vs its face art turned 0/90/180/270: {}", scores);
        EvadeClient.LOG.info("[gametest] cape orientation, probe: {}", probes);
        check(bad.isEmpty(), "Cape orientation: all " + turned.size() + " capes show their outer face upright and unmirrored from behind, as the generator (and the thumbnails) paint it (" + bad.toString().trim() + ")");
        if (Boolean.getBoolean("evade.capestop")) { // -Devade.capestop=true: the full suite up to here, then stop
            EvadeClient.LOG.info("[gametest] capestop: done, stopping");
            Runtime.getRuntime().halt(0);
        }
    }

    // ------------------------------------------------------------------ the probe

    /** Probe colours: a face's top-left, top-right, bottom-left and bottom-right quarters. */
    private static final float[][] QUARTERS = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {1, 1, 0}};
    private static final String[] QUARTER_NAMES = {"R", "G", "B", "Y"};

    /**
     * A frame-sized ARGB picture: mid grey, and every face of every cube painted with the four quarters as seen from
     * outside, placed in its UV rect turned {@code rotation} quarter turns counter-clockwise ({@code np.rot90}).
     */
    static int[] probe(JsonObject model, int frameW, int frameH) {
        var t = model.getAsJsonArray("texture");
        float s = frameW / t.get(0).getAsFloat();
        int[] out = new int[frameW * frameH];
        java.util.Arrays.fill(out, 0xFF808080);
        // a cape ships as panels hung one under the other (bones "cape", "cape_1" ...: 3.2's cloth motion), one cloth
        // cut in strips: its side faces are painted as one face over the whole cloth, so the quarters fall where a single
        // cube's would
        float clothY0 = Float.MAX_VALUE, clothY1 = -Float.MAX_VALUE;
        for (JsonElement be : model.getAsJsonArray("bones")) {
            var cubes = be.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes == null || !isCloth(be.getAsJsonObject())) continue;
            for (JsonElement ce : cubes) {
                var o = ce.getAsJsonObject().getAsJsonArray("origin"); var sz = ce.getAsJsonObject().getAsJsonArray("size");
                clothY0 = Math.min(clothY0, o.get(1).getAsFloat());
                clothY1 = Math.max(clothY1, o.get(1).getAsFloat() + sz.get(1).getAsFloat());
            }
        }
        for (JsonElement be : model.getAsJsonArray("bones")) {
            var cubes = be.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes == null) continue;
            boolean cloth = isCloth(be.getAsJsonObject()) && clothY1 > clothY0;
            for (JsonElement ce : cubes) {
                JsonObject c = ce.getAsJsonObject();
                if (!c.has("faces")) continue;
                float cy0 = c.getAsJsonArray("origin").get(1).getAsFloat(), ch = c.getAsJsonArray("size").get(1).getAsFloat();
                for (var e : c.getAsJsonObject("faces").entrySet()) {
                    JsonObject f = e.getValue().getAsJsonObject();
                    var uv = f.getAsJsonArray("uv");
                    int x0 = Math.round(uv.get(0).getAsFloat() * s), y0 = Math.round(uv.get(1).getAsFloat() * s);
                    int x1 = Math.round(uv.get(2).getAsFloat() * s), y1 = Math.round(uv.get(3).getAsFloat() * s);
                    int r = Math.floorMod(Math.round((f.has("rotation") ? f.get("rotation").getAsFloat() : 0) / 90f), 4);
                    int rw = x1 - x0, rh = y1 - y0;
                    if (rw <= 0 || rh <= 0) continue;
                    int fw = r % 2 == 0 ? rw : rh, fh = r % 2 == 0 ? rh : rw;
                    float[][] face = new float[fh][fw * 3];
                    boolean side = cloth && !e.getKey().equals("up") && !e.getKey().equals("down");
                    for (int y = 0; y < fh; y++) for (int x = 0; x < fw; x++) {
                        boolean low = side ? (cy0 + (y + 0.5f) / fh * ch - clothY0) * 2 >= (clothY1 - clothY0) : y * 2 >= fh;
                        System.arraycopy(QUARTERS[(low ? 2 : 0) + (x * 2 >= fw ? 1 : 0)], 0, face[y], x * 3, 3);
                    }
                    float[][] rect = transform(face, r, false);
                    for (int y = 0; y < rh; y++) for (int x = 0; x < rw; x++) {
                        int px = x0 + x, py = y0 + y;
                        if (px < 0 || py < 0 || px >= frameW || py >= frameH) continue;
                        float[] p = rect[y];
                        out[py * frameW + px] = 0xFF000000 | Math.round(p[x * 3] * 255) << 16 | Math.round(p[x * 3 + 1] * 255) << 8 | Math.round(p[x * 3 + 2] * 255);
                    }
                }
            }
        }
        return out;
    }

    /**
     * What the probe looks like on screen: "upright" when the covered region reads R G / B Y, else the turn (or
     * mirror) that would give what it reads, or the four colours read.
     */
    private static String readProbe(BufferedImage bg, BufferedImage img) {
        int[] box = box(bg, img);
        if (box == null) return "not-drawn";
        int x0 = box[0], y0 = box[1], w = box[2] - box[0] + 1, h = box[3] - box[1] + 1;
        String[] got = new String[4];
        for (int q = 0; q < 4; q++) {
            // the middle of each quarter (clear of the collar, the edges and the line between quarters)
            float fx = q % 2 == 0 ? 0.25f : 0.75f, fy = q < 2 ? 0.3f : 0.72f;
            double r = 0, g = 0, b = 0;
            int n = 0;
            for (int y = Math.round(y0 + h * (fy - 0.1f)); y <= Math.round(y0 + h * (fy + 0.1f)); y++)
                for (int x = Math.round(x0 + w * (fx - 0.1f)); x <= Math.round(x0 + w * (fx + 0.1f)); x++) {
                    int p = img.getRGB(x, y);
                    r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; n++;
                }
            double sum = Math.max(1, r + g + b);
            double[] c = {r / sum, g / sum, b / sum};
            int best = 0;
            double bestD = 9;
            for (int k = 0; k < 4; k++) {
                double ks = QUARTERS[k][0] + QUARTERS[k][1] + QUARTERS[k][2], d = 0;
                for (int ch = 0; ch < 3; ch++) d += Math.pow(c[ch] - QUARTERS[k][ch] / ks, 2);
                if (d < bestD) { bestD = d; best = k; }
            }
            got[q] = QUARTER_NAMES[best];
        }
        String seen = String.join("", got);
        // the 2x2 quarters under each turn / mirror of the face
        for (int k = 0; k < 8; k++) {
            float[][] q = new float[2][6];
            for (int i = 0; i < 4; i++) System.arraycopy(new float[]{i, 0, 0}, 0, q[i / 2], (i % 2) * 3, 3);
            float[][] t = transform(q, k % 4, k >= 4);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 4; i++) b.append(QUARTER_NAMES[Math.round(t[i / 2][(i % 2) * 3])]);
            if (b.toString().equals(seen)) return k == 0 ? "upright" : (k >= 4 ? "mirrored " : "turned ") + (k % 4) * 90;
        }
        return "as " + seen;
    }

    // ------------------------------------------------------------------ model and texture

    private static boolean isCloth(JsonObject bone) {
        return bone.has("name") && bone.get("name").getAsString().matches("cape(_\\d+)?");
    }

    private static boolean turnsFaces(JsonObject model) {
        for (JsonElement be : model.getAsJsonArray("bones")) {
            var cubes = be.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes == null) continue;
            for (JsonElement ce : cubes) {
                JsonObject c = ce.getAsJsonObject();
                if (!c.has("faces")) continue;
                for (var f : c.getAsJsonObject("faces").entrySet())
                    if (f.getValue().getAsJsonObject().has("rotation") && f.getValue().getAsJsonObject().get("rotation").getAsInt() % 360 != 0) return true;
            }
        }
        return false;
    }

    /**
     * The face's art as seen from outside (rows top to bottom, RGB), averaged over the animation's frames: its rect cut
     * from the texture and turned back ({@code face = np.rot90(rect, -rotation)}).
     */
    private static float[][] faceArt(String id, CosmeticItem item, String face) {
        JsonObject model = json("/assets/evade/cosmetics/" + id + "/model.json");
        BufferedImage tex = image("/assets/evade/cosmetics/" + id + "/texture.png");
        if (model == null || tex == null) return null;
        var t = model.getAsJsonArray("texture");
        float tw = t.get(0).getAsFloat();
        JsonObject f = null;
        for (JsonElement be : model.getAsJsonArray("bones")) for (JsonElement ce : be.getAsJsonObject().getAsJsonArray("cubes")) {
            JsonObject c = ce.getAsJsonObject();
            if (c.has("faces") && c.getAsJsonObject("faces").has(face)) { f = c.getAsJsonObject("faces").getAsJsonObject(face); break; }
        }
        if (f == null) return null;
        int frames = item.animation() == null ? 1 : item.animation().frames();
        float s = tex.getWidth() / tw;
        int fh = tex.getHeight() / frames;
        var uv = f.getAsJsonArray("uv");
        int x0 = Math.round(uv.get(0).getAsFloat() * s), y0 = Math.round(uv.get(1).getAsFloat() * s);
        int x1 = Math.round(uv.get(2).getAsFloat() * s), y1 = Math.round(uv.get(3).getAsFloat() * s);
        int w = x1 - x0, h = y1 - y0;
        float[][] rect = new float[h][w * 3];
        for (int fr = 0; fr < frames; fr++) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = tex.getRGB(x0 + x, fr * fh + y0 + y);
            rect[y][x * 3] += ((p >> 16) & 255) / (255f * frames);
            rect[y][x * 3 + 1] += ((p >> 8) & 255) / (255f * frames);
            rect[y][x * 3 + 2] += (p & 255) / (255f * frames);
        }
        int rot = Math.floorMod(Math.round((f.has("rotation") ? f.get("rotation").getAsFloat() : 0) / 90f), 4);
        return transform(rect, (4 - rot) % 4, false);
    }

    /** {@code img} turned {@code quarters} times counter-clockwise (like np.rot90), mirrored left-right first if asked. */
    static float[][] transform(float[][] img, int quarters, boolean mirror) {
        float[][] a = img;
        if (mirror) {
            int h = a.length, w = a[0].length / 3;
            float[][] m = new float[h][w * 3];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) System.arraycopy(a[y], x * 3, m[y], (w - 1 - x) * 3, 3);
            a = m;
        }
        for (int q = 0; q < quarters; q++) {
            int h = a.length, w = a[0].length / 3;
            float[][] r = new float[w][h * 3];
            // np.rot90 (counter-clockwise): out[i][j] = in[j][w - 1 - i]
            for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) System.arraycopy(a[j], (w - 1 - i) * 3, r[i], j * 3, 3);
            a = r;
        }
        return a;
    }

    /** The middle of {@code img}: TRIM left out on each side. */
    private static float[][] trim(float[][] img) {
        int h = img.length, w = img[0].length / 3, dy = Math.round(h * TRIM), dx = Math.round(w * TRIM);
        float[][] out = new float[h - 2 * dy][];
        for (int y = 0; y < out.length; y++) out[y] = java.util.Arrays.copyOfRange(img[y + dy], dx * 3, (w - dx) * 3);
        return out;
    }

    /** Area-averaged down to CW x CH (RGB). */
    private static float[] sample(float[][] img) {
        int h = img.length, w = img[0].length / 3;
        float[] out = new float[CW * CH * 3];
        int[] n = new int[CW * CH];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int cx = Math.min(CW - 1, x * CW / w), cy = Math.min(CH - 1, y * CH / h), i = cy * CW + cx;
            for (int ch = 0; ch < 3; ch++) out[i * 3 + ch] += img[y][x * 3 + ch];
            n[i]++;
        }
        for (int i = 0; i < CW * CH; i++) for (int ch = 0; ch < 3; ch++) out[i * 3 + ch] /= Math.max(1, n[i]);
        return out;
    }

    /** Normalised cross-correlation (-1..1). */
    private static float ncc(float[] a, float[] b) {
        double ma = 0, mb = 0;
        for (int i = 0; i < a.length; i++) { ma += a[i]; mb += b[i]; }
        ma /= a.length; mb /= b.length;
        double ab = 0, aa = 0, bb = 0;
        for (int i = 0; i < a.length; i++) {
            double x = a[i] - ma, y = b[i] - mb;
            ab += x * y; aa += x * x; bb += y * y;
        }
        return (float) (ab / Math.sqrt(Math.max(1e-12, aa * bb)));
    }

    // ------------------------------------------------------------------ screen

    private static BufferedImage shot(ClientGameTestContext ctx, String name) {
        Path p = ctx.takeScreenshot(name);
        try {
            return ImageIO.read(p.toFile());
        } catch (IOException e) {
            throw new AssertionError("FAILED: Cape orientation: reading " + p + ": " + e);
        }
    }

    /**
     * What the cape covers: the bounding box of the pixels that changed from {@code bg} (rows and columns with a few
     * changed pixels, so a stray particle doesn't stretch it), sampled down to CW x CH. Null when nothing changed.
     */
    private static float[] region(BufferedImage bg, BufferedImage img) {
        int[] b = box(bg, img);
        if (b == null) return null;
        float[][] crop = new float[b[3] - b[1] + 1][(b[2] - b[0] + 1) * 3];
        for (int y = b[1]; y <= b[3]; y++) for (int x = b[0]; x <= b[2]; x++) {
            int p = img.getRGB(x, y);
            crop[y - b[1]][(x - b[0]) * 3] = ((p >> 16) & 255) / 255f;
            crop[y - b[1]][(x - b[0]) * 3 + 1] = ((p >> 8) & 255) / 255f;
            crop[y - b[1]][(x - b[0]) * 3 + 2] = (p & 255) / 255f;
        }
        return sample(trim(crop));
    }

    /**
     * The bounding box {x0, y0, x1, y1} of the changed area (vs {@code bg}) that holds the player: the connected
     * region of changed pixels around the middle of the screen, so anything changing elsewhere (a cloud, a toast,
     * a particle) can't stretch it. Null when nothing there changed.
     */
    private static int[] box(BufferedImage bg, BufferedImage img) {
        int w = Math.min(bg.getWidth(), img.getWidth()), h = Math.min(bg.getHeight(), img.getHeight());
        boolean[] diff = new boolean[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int a = bg.getRGB(x, y), b = img.getRGB(x, y);
            int d = Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255));
            diff[y * w + x] = d > 30;
        }
        // the seed: the changed pixel nearest the player's back (the screen's middle column, two thirds down)
        int seed = -1;
        long bestD = Long.MAX_VALUE;
        int cx = w / 2, cy = h * 2 / 3;
        for (int y = h / 3; y < h; y++) for (int x = w / 3; x < w - w / 3; x++) {
            if (!diff[y * w + x]) continue;
            long d = (long) (x - cx) * (x - cx) + (long) (y - cy) * (y - cy);
            if (d < bestD) { bestD = d; seed = y * w + x; }
        }
        if (seed < 0) return null;
        // its connected region (8-neighbours; a 2 px gap is bridged, so thin dark seams don't split the cape)
        boolean[] seen = new boolean[w * h];
        int[] stack = new int[w * h];
        int sp = 0, x0 = w, y0 = h, x1 = -1, y1 = -1;
        stack[sp++] = seed;
        seen[seed] = true;
        while (sp > 0) {
            int p = stack[--sp], px = p % w, py = p / w;
            x0 = Math.min(x0, px); x1 = Math.max(x1, px); y0 = Math.min(y0, py); y1 = Math.max(y1, py);
            for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
                int nx = px + dx, ny = py + dy;
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                int q = ny * w + nx;
                if (!seen[q] && diff[q]) { seen[q] = true; stack[sp++] = q; }
            }
        }
        if (y1 - y0 < 16 || x1 - x0 < 8) return null;
        return new int[]{x0, y0, x1, y1};
    }

    // ------------------------------------------------------------------ files

    private static JsonObject json(String res) {
        try (InputStream in = CapeOrientationTest.class.getResourceAsStream(res)) {
            return in == null ? null : JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            return null;
        }
    }

    private static BufferedImage image(String res) {
        try (InputStream in = CapeOrientationTest.class.getResourceAsStream(res)) {
            return in == null ? null : ImageIO.read(in);
        } catch (IOException e) {
            return null;
        }
    }

    private static CompletableFuture<JsonObject> mock(String method, String path, JsonObject body, String token) {
        JsonObject r = new JsonObject();
        if (path.equals("me")) r = JsonParser.parseString("{\"owned\":[],\"equipped\":{}}").getAsJsonObject();
        else if (path.startsWith("players")) r.add("players", new JsonObject());
        else r.addProperty("ok", true);
        return CompletableFuture.completedFuture(r);
    }
}
