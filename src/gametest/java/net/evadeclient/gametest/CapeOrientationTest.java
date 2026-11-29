package net.evadeclient.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.cosmetics.CosmeticAssets;
import net.evadeclient.cosmetics.CosmeticItem;
import net.evadeclient.cosmetics.CosmeticsApi;
import net.evadeclient.cosmetics.CosmeticsCatalog;
import net.evadeclient.cosmetics.Slot;
import net.evadeclient.cosmetics.Wardrobe;
import net.evadeclient.module.misc.Cosmetics;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.option.Perspective;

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
 * ({@code "rotation"} on a face, the generator's {@code rect = np.rot90(face, rotation)}) is worn and photographed from
 * behind; the part of the shot the item covers (a diff against the same view with nothing worn) is compared with the
 * face's art taken back out of the texture upright, and with that art turned 90 / 180 / 270 degrees. The
 * upright art has to match best: a face drawn sideways or upside down (the v2.9.2 "Snow Peak points left" bug) fails.
 * Screenshots: build/run/clientGameTest/screenshots/capeorient-*.png. Quick run: {@code -Devade.capetest=true}.
 */
public final class CapeOrientationTest {
    /** Compared at the face's proportions (a cape is 10 x 16 units), two samples a unit. */
    private static final int CW = 20, CH = 32;
    /** Left out on each side (the collar, the thin edges and the arms showing past them), a fraction of the size. */
    private static final float TRIM = 0.08f;
    private static final String[] TURNS = {"0", "90", "180", "270"};

    private CapeOrientationTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("FAILED: " + what);
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    /** {@code -Devade.capetest=true}: a world, this test, and stop. */
    static void focused(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            sp.getServer().runCommand("time set day");
            ctx.waitTicks(20);
            run(ctx, sp);
        }
        EvadeClient.LOG.info("[gametest] capetest: done, stopping");
        Runtime.getRuntime().halt(0);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        int fov = ctx.computeOnClient(c -> c.options.getFov().getValue());
        server.runCommand("tp @a 0 -60 0 0 0");
        server.runCommand("clear @a");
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
            c.options.sneakKey.setPressed(false);
            c.player.setSneaking(false);
            c.player.setYaw(0f);
            c.player.setPitch(0f);
            c.player.setBodyYaw(0f);
            c.player.setHeadYaw(0f);
            c.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            c.options.hudHidden = true;
            c.options.getFov().setValue(30);   // the cape large on screen, so its art can be told apart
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
        StringBuilder bad = new StringBuilder(), scores = new StringBuilder();
        for (String id : turned) {
            ctx.runOnClient(c -> {
                Wardrobe.resetForTest();
                check(Wardrobe.equip(Slot.CAPE, id, -1), "Cape orientation: equip " + id);
            });
            ctx.waitTicks(12);
            BufferedImage img = shot(ctx, "capeorient-" + id);
            CosmeticItem item = ctx.computeOnClient(c -> CosmeticsCatalog.get(id));
            float[] seen = region(bg, img);
            if (seen == null) { bad.append(id).append("=not-drawn "); continue; }
            float[][] art = faceArt(id, item, "north");
            if (art == null) { bad.append(id).append("=no-art "); continue; }
            // the art upright (as the generator painted it and the thumbnail shows it) against it turned a quarter,
            // half and three quarters round
            float[] sc = new float[4];
            int best = 0;
            for (int k = 0; k < 4; k++) {
                sc[k] = ncc(seen, sample(trim(transform(art, k, false))));
                if (sc[k] > sc[best]) best = k;
            }
            scores.append(String.format(Locale.ROOT, "%s %.2f/%.2f/%.2f/%.2f; ", id, sc[0], sc[1], sc[2], sc[3]));
            if (best != 0 || sc[0] < 0.25f) bad.append(id).append(" looks turned ").append(TURNS[best]).append(" (").append(String.format(Locale.ROOT, "%.2f", sc[best])).append(") ");
        }
        ctx.runOnClient(c -> {
            Wardrobe.resetForTest();
            c.options.hudHidden = false;
            c.options.setPerspective(Perspective.FIRST_PERSON);
            c.options.getFov().setValue(fov);
        });
        EvadeClient.LOG.info("[gametest] cape orientation (match upright / 90 / 180 / 270): {}", scores);
        check(bad.isEmpty(), "Cape orientation: all " + turned.size() + " capes show their art upright from behind, like their thumbnails (" + bad.toString().trim() + ")");
    }

    // ------------------------------------------------------------------ model and texture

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
        int w = Math.min(bg.getWidth(), img.getWidth()), h = Math.min(bg.getHeight(), img.getHeight());
        boolean[][] diff = new boolean[h][w];
        int[] rows = new int[h], cols = new int[w];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int a = bg.getRGB(x, y), b = img.getRGB(x, y);
            int d = Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255));
            if (d > 30) { diff[y][x] = true; rows[y]++; cols[x]++; }
        }
        int minRow = Math.max(3, w / 200), minCol = Math.max(3, h / 200);
        int y0 = -1, y1 = -1, x0 = -1, x1 = -1;
        for (int y = 0; y < h; y++) if (rows[y] >= minRow) { if (y0 < 0) y0 = y; y1 = y; }
        for (int x = 0; x < w; x++) if (cols[x] >= minCol) { if (x0 < 0) x0 = x; x1 = x; }
        if (y0 < 0 || x0 < 0 || y1 - y0 < 16 || x1 - x0 < 8) return null;
        float[][] crop = new float[y1 - y0 + 1][(x1 - x0 + 1) * 3];
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            int p = img.getRGB(x, y);
            crop[y - y0][(x - x0) * 3] = ((p >> 16) & 255) / 255f;
            crop[y - y0][(x - x0) * 3 + 1] = ((p >> 8) & 255) / 255f;
            crop[y - y0][(x - x0) * 3 + 2] = (p & 255) / 255f;
        }
        return sample(trim(crop));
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
