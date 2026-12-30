package net.evadeclient.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.cosmetics.*;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.module.Module;
import net.evadeclient.util.ClickTracker;
import net.evadeclient.util.GameUi;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/**
 * Real in-game footage for the ad videos, 60 fps at any size. Each game tick is drawn three times (0, 1/3, 2/3 of the
 * way through it) without running extra ticks, so the game's own motion plays at real speed however slow this machine
 * is; menu, HUD and cosmetic animations follow {@link FootageClock}. Frames go straight into ffmpeg.
 * <p>
 * {@code JAVA_TOOL_OPTIONS="-Devade.footage.w=1920 -Devade.footage.h=1080 -Devade.footage.skin=evade_ace"
 * xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest -Pfootage=ad_duel}
 * <p>
 * Options: {@code -Devade.footage.shaders=HIGH} (Evade Shaders), {@code -Devade.footage.gui=3},
 * {@code -Devade.footage.short=true} (a tenth of each scene, to look at the framing first).
 */
final class FootageAds {
    private static final int W = Integer.getInteger("evade.footage.w", 1920), H = Integer.getInteger("evade.footage.h", 1080);
    private static final boolean SHORT = Boolean.getBoolean("evade.footage.short");
    private final Footage f;
    private final ClientGameTestContext ctx;
    private final TestSingleplayerContext sp;
    private final Path root;

    FootageAds(Footage f, ClientGameTestContext ctx, TestSingleplayerContext sp, Path root) { this.f = f; this.ctx = ctx; this.sp = sp; this.root = root; }

    // ------------------------------------------------------------------ the camera

    /** Where the player looks this tick and looked last tick: the view is eased between them on every frame. */
    private float yaw0, pitch0, yaw1, pitch1;
    private boolean freeLook;
    private long clockBase = 1_000_000_000L;

    private void roll(String name, int ticks, IntConsumer tick, IntConsumer frame) throws Exception {
        if (SHORT) ticks = Math.max(6, ticks / 10);
        ctx.getInput().resizeWindow(W, H);          // full size only while filming: waiting at 1080p takes minutes here
        ctx.runOnClient(c -> { c.options.guiScale().set(Integer.getInteger("evade.footage.gui", 3)); c.resizeDisplay(); });
        ctx.waitTicks(2);
        Files.createDirectories(root);
        Path out = root.resolve(name + ".mp4");
        Process ff = new ProcessBuilder("ffmpeg", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", W + "x" + H,
                "-framerate", "60", "-i", "-", "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p", "-c:v", "libx264", "-preset", "veryfast", "-crf", "9",
                "-g", "30", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-movflags", "+faststart", out.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        BlockingQueue<byte[]> q = new ArrayBlockingQueue<>(12);
        AtomicInteger written = new AtomicInteger();
        Thread writer = new Thread(() -> {
            try (OutputStream os = ff.getOutputStream()) {
                for (byte[] b; (b = q.take()).length > 0; ) { os.write(b); written.incrementAndGet(); }
            } catch (Exception e) { System.out.println("[ads] writer: " + e); }
        }, "footage-writer");
        writer.start();
        var make = DeltaTracker.DefaultValue.class.getDeclaredConstructor(float.class);
        make.setAccessible(true);
        long t0 = System.currentTimeMillis();
        int n = 0;
        FootageClock.on = true;
        FootageClock.nanos = clockBase;
        ctx.runOnClient(c -> { yaw0 = yaw1 = c.player.getYRot(); pitch0 = pitch1 = c.player.getXRot(); FootageClock.thread = Thread.currentThread(); });
        for (int t = 0; t < ticks; t++) {
            yaw0 = yaw1; pitch0 = pitch1;
            tick.accept(t);
            ctx.waitTick();
            ctx.runOnClient(c -> { if (!freeLook) { yaw1 = c.player.getYRot(); pitch1 = c.player.getXRot(); } });
            for (int s = 0; s < 3; s++) {
                int fr = n++;
                float d = s / 3f;
                FootageClock.nanos = clockBase + fr * 1_000_000_000L / 60;
                if (frame != null) frame.accept(fr);
                ctx.runOnClient(c -> {
                    if (!freeLook) {
                        c.player.setYRot(yaw0 + Mth.wrapDegrees(yaw1 - yaw0) * (s1(d)));
                        c.player.setXRot(Mth.lerp(s1(d), pitch0, pitch1));
                    }
                    FootageClock.drawing = true;
                    try (var lines = c.levelRenderer.collectPerFrameGizmos()) { c.gameRenderer.render(make(make, d), true); } finally { FootageClock.drawing = false; }
                    Screenshot.takeScreenshot(c.getMainRenderTarget(), img -> {
                        int[] px = img.getPixelsABGR();
                        ByteBuffer b = ByteBuffer.allocate(px.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                        b.asIntBuffer().put(px);
                        img.close();
                        try { q.put(b.array()); } catch (InterruptedException ignored) {}
                    });
                    if (!freeLook) { c.player.setYRot(yaw1); c.player.setXRot(pitch1); }
                });
            }
            if (t % 20 == 0) System.out.println("[ads] " + name + " tick " + t + "/" + ticks + " " + (System.currentTimeMillis() - t0) / 1000 + " s");
        }
        for (int i = 0; i < 200 && written.get() + q.size() < n; i++) ctx.waitTick();
        q.put(new byte[0]);
        writer.join();
        ff.waitFor();
        clockBase = FootageClock.nanos + 1_000_000_000L / 60;
        FootageClock.on = false;
        ctx.runOnClient(Footage::release);
        small();
        System.out.println("[ads] " + name + ": " + written.get() + "/" + n + " frames in " + (System.currentTimeMillis() - t0) / 1000 + " s, ffmpeg " + ff.exitValue());
    }

    private static float s1(float d) { return d; }

    private static DeltaTracker make(java.lang.reflect.Constructor<DeltaTracker.DefaultValue> k, float d) {
        try { return k.newInstance(d); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    private static float ease(float x) { x = Mth.clamp(x, 0, 1); return x * x * (3 - 2 * x); }

    private void on(String... mods) {
        ctx.runOnClient(c -> { for (String n : mods) { Module m = EvadeClient.modules.get(n); if (m != null) m.setEnabled(true); else System.out.println("[ads] no mod " + n); } });
    }

    private void hud(boolean shown) { ctx.runOnClient(c -> GameUi.setHudHidden(!shown)); }

    // ------------------------------------------------------------------ scenes

    private void small() { ctx.getInput().resizeWindow(W / 5, H / 5); }

    void run(String only) throws Exception {
        small();
        ctx.runOnClient(c -> {
            c.options.guiScale().set(Integer.getInteger("evade.footage.gui", 3));
            c.options.fov().set(Integer.getInteger("evade.footage.fov", 85));
            c.options.renderDistance().set(Integer.getInteger("evade.footage.rd", 10));
            c.options.fovEffectScale().set(0.4);
            c.resizeDisplay();
            c.getToastManager().clear();
        });
        String shaders = System.getProperty("evade.footage.shaders", "");
        if (!shaders.isEmpty()) {
            Path src = EvadeShadersTest.packSource();
            EvadeShadersTest.installPack(ctx, src);
            java.util.Properties o = new java.util.Properties();
            o.putAll(EvadeShadersTest.profiles(src).get(shaders));
            // sharper shadows than the profile: thin wings show the shadow map's grid otherwise ("name=value,name=value")
            for (String kv : System.getProperty("evade.footage.shaderopts", "").split(",")) if (kv.contains("=")) o.setProperty(kv.split("=")[0], kv.split("=")[1]);
            System.out.println("[ads] shaders " + shaders + " " + EvadeShadersTest.apply(ctx, EvadeShadersTest.PACK_FILE, o));
        }
        for (String s : only.split(",")) {
            System.out.println("[ads] scene " + s);
            switch (s) {
                case "ad_duel" -> duel();
                case "ad_map" -> new FootageMap(ctx, this).run();
                case "ad_toggle" -> toggles();
                case "ad_crystal" -> crystal();
                case "ad_menu" -> menu();
                case "ad_hudedit" -> hudEdit();
                case "ad_looks" -> looks();
                case "ad_emotes" -> emotes();
                case "ad_zoom" -> zoom();
                default -> System.out.println("[ads] unknown scene " + s);
            }
        }
    }

    private void pvpHud() {
        ctx.runOnClient(c -> { Module h = EvadeClient.modules.get("Hitboxes"); if (h != null) h.setEnabled(false); });
        on("Keystrokes", "CPS", "Armor HUD", "Cooldowns", "Potion Effects", "Combo Counter", "Toggle Sprint", "Watermark");
        f.cmd("item replace entity @p weapon.offhand with air");
        f.cmd("effect give @p strength 90 1 true");
        f.cmd("effect give @p speed 90 1 true");
        f.cmd("xp set @p 0 levels");
        f.cmd("xp set @p 0 points");
    }

    private void foe(double x, double y, double z, String name, String skin, String armor) { f.foe(x, y, z, name, skin, armor, false); }

    /** Sword PvP against three players, golden hour, the real PvP HUD on. */
    private void duel() throws Exception {
        BlockPos p = f.spot(0, 0);
        f.player(p, 0, System.getProperty("evade.footage.time", "1200"));
        pvpHud();
        foe(p.getX() + 0.5, p.getY(), p.getZ() + 7, "Vex", "evade_foe1", "diamond");
        foe(p.getX() - 4.5, p.getY(), p.getZ() + 13, "Orin", "evade_foe2", "iron");
        foe(p.getX() + 5.5, p.getY(), p.getZ() + 14, "Juno", "evade_foe3", "iron");
        f.cmd("effect clear @e[tag=foe]");
        ctx.waitTicks(5);
        clearUi();
        roll("ad_duel", Integer.getInteger("evade.footage.ticks", 260), t -> {
            f.chase(0.19);
            ctx.runOnClient(c -> { float before = c.player.getAttackStrengthScale(0); f.fight(c, t); clicks(c, before, t); });
        }, null);
    }

    /** The same fight with a clean screen: Keystrokes, Toggle Sprint, Armor HUD and Hitboxes are switched on one by one. */
    private void toggles() throws Exception {
        BlockPos p = f.spot(0, 0);
        f.player(p, 0, System.getProperty("evade.footage.time", "1200"));
        pvpHud();
        String[] mods = {"Keystrokes", "Toggle Sprint", "Armor HUD", "Hitboxes"};
        int[] at = {28, 46, 65, 83};
        ctx.runOnClient(c -> { for (String n : new String[]{"Keystrokes", "CPS", "Armor HUD", "Cooldowns", "Potion Effects", "Combo Counter", "Toggle Sprint", "Watermark", "Hitboxes"}) { Module m = EvadeClient.modules.get(n); if (m != null) m.setEnabled(false); } });
        f.cmd("effect clear @p strength");
        f.cmd("effect clear @p speed");
        foe(p.getX() + 0.5, p.getY(), p.getZ() + 8, "Vex", "evade_foe1", "netherite");
        foe(p.getX() - 4.5, p.getY(), p.getZ() + 15, "Orin", "evade_foe2", "diamond");
        ctx.waitTicks(5);
        clearUi();
        roll("ad_toggle", Integer.getInteger("evade.footage.ticks", 156), t -> {
            for (int i = 0; i < at.length; i++) if (t == at[i]) on(mods[i]);
            f.chase(0.17);
            ctx.runOnClient(c -> { f.fight(c, t); clicks(c, 0, t); });
        }, null);
    }

    /** The click a real mouse would have made, for Keystrokes and CPS. */
    private void clicks(Minecraft c, float before, int t) {
        boolean near = !Footage.foes(c).isEmpty() && Footage.foes(c).stream().anyMatch(e -> e.distanceToSqr(c.player) < 16);
        if (near && t % 3 == 0) ClickTracker.onButton(0, 1);
        else ClickTracker.onButton(0, 0);
        ClickTracker.onButton(1, 0);
        // The footage clock starts behind the real one, so a key's fade can start far above 1: put it back.
        try {
            var ks = EvadeClient.modules.get("Keystrokes");
            var fd = ks.getClass().getDeclaredField("fade"); fd.setAccessible(true);
            float[] v = (float[]) fd.get(ks);
            for (int i = 0; i < v.length; i++) if (v[i] > 1) v[i] = 0;
        } catch (ReflectiveOperationException e) { System.out.println("[ads] " + e); }
    }

    /** For FootageMap: no HUD, a normal lens, far enough to see a whole site. */
    void mapView() {
        ctx.runOnClient(c -> {
            c.options.bobView().set(false);
            c.options.fovEffectScale().set(0.0);
            c.options.fov().set(Integer.getInteger("evade.footage.fov", 60));
            c.options.renderDistance().set(Integer.getInteger("evade.footage.rd", 14));
            c.options.simulationDistance().set(5);
        });
        hud(false);
    }

    void rollFree(String name, int ticks, IntConsumer frame) throws Exception {
        freeLook = true;
        roll(name, ticks, t -> {}, frame);
        freeLook = false;
    }

    private void clearUi() {
        ctx.runOnClient(c -> { ClickTracker.clear(); if (EvadeClient.modules.get("Hitboxes") instanceof net.evadeclient.module.visuals.Hitboxes h) { h.lookVector.set(false); h.lineWidth.set(3.0); } });
        f.cmd("kill @e[type=item]");
        ctx.runOnClient(c -> { c.gui.getChat().clearMessages(false); c.getToastManager().clear(); });
    }

    private void crystal() throws Exception {
        BlockPos p = f.spot(400, 0);
        f.player(p, 0, System.getProperty("evade.footage.time", "3000"));
        int x = p.getX(), y = p.getY(), z = p.getZ();
        f.cmd(String.format("fill %d %d %d %d %d %d obsidian", x - 3, y - 1, z - 2, x + 3, y - 1, z + 7));
        f.cmd(String.format("fill %d %d %d %d %d %d air", x - 3, y, z - 2, x + 3, y + 3, z + 7));
        pvpHud();
        on("Totem Counter");
        f.foe(x + 0.5, y, z + 4.2, "Vex", "evade_foe1", "netherite", true);
        BlockPos pad = new BlockPos(x, y - 1, z + 2);
        double homeZ = z + 0.5;
        clearUi();
        roll("ad_crystal", Integer.getInteger("evade.footage.ticks", 190), t -> {
            f.chase(0.14);
            if (t % 46 == 45) f.cmd("item replace entity @e[tag=foe] weapon.offhand with totem_of_undying");
            int cycle = t % 46;
            ctx.runOnClient(c -> {
                var foes = Footage.foes(c);
                c.options.keyUp.setDown(c.player.getZ() < homeZ - 0.4 && cycle > 24);
                var at = net.minecraft.world.phys.Vec3.atCenterOf(pad);
                Footage.aim(c, cycle < 20 ? at.add(0, 0.5, 0) : foes.isEmpty() ? at.add(0, 1, 0) : foes.get(0).getEyePosition(), 14f);
                boolean click = false;
                if (cycle == 12) c.player.getInventory().setSelectedSlot(2);
                else if (cycle == 18) {
                    c.gameMode.useItemOn(c.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(at.add(0, 0.5, 0), net.minecraft.core.Direction.UP, pad, false));
                    c.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                } else if (cycle == 19) c.player.getInventory().setSelectedSlot(0);
                else if (cycle >= 20 && cycle <= 30 && cycle % 2 == 0) {
                    var cr = c.level.getEntitiesOfClass(net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, c.player.getBoundingBox().inflate(8), e -> true);
                    if (!cr.isEmpty()) { c.gameMode.attack(c.player, cr.get(0)); c.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND); click = true; }
                } else if (cycle > 32 && !foes.isEmpty() && foes.get(0).distanceToSqr(c.player) < 13 && c.player.getAttackStrengthScale(0) >= 1f) {
                    c.gameMode.attack(c.player, foes.get(0));
                    c.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    click = true;
                }
                clicks(c, 0, 1);
                ClickTracker.onButton(0, click ? 1 : 0);
            });
        }, null);
    }

    // ---- the menu

    /** Cursor script: {frame, x, y, click?} in window pixels; the pointer eases from one stop to the next. */
    private void cursor(int[][] stops, int fr) {
        int i = 0;
        while (i < stops.length - 1 && stops[i + 1][0] <= fr) i++;
        int[] a = stops[i], b = stops[Math.min(i + 1, stops.length - 1)];
        float k = a == b ? 1 : ease((fr - a[0]) / (float) Math.max(1, b[0] - a[0]));
        double x = Mth.lerp(k, a[1], b[1]), y = Mth.lerp(k, a[2], b[2]);
        ctx.getInput().setCursorPos(x, y);
        track.add(String.format(Locale.ROOT, "[%d,%.1f,%.1f,%d]", fr, x, y, held ? 1 : 0));
        for (int[] s : stops) if (s.length > 3 && s[0] == fr) {
            if (s[3] == 1) ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            if (s[3] == 2) { ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT); held = true; }
            if (s[3] == 3) { ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT); held = false; }
            clicked.add(fr);
        }
    }

    private final List<String> track = new ArrayList<>();
    private final List<Integer> clicked = new ArrayList<>();
    private boolean held;

    private void saveTrack(String name) throws Exception {
        Files.writeString(root.resolve(name + ".json"), "{\"cursor\":[" + String.join(",", track) + "],\"clicks\":" + clicked + "}");
        track.clear();
        clicked.clear();
    }

    /** Reads "frame,x,y[,action];..." from a system property, so the pointer's path can be changed without a rebuild. */
    private static int[][] path(String prop, String def) {
        String[] parts = System.getProperty(prop, def).trim().split("\\s*;\\s*");
        int[][] out = new int[parts.length][];
        for (int i = 0; i < parts.length; i++) out[i] = java.util.Arrays.stream(parts[i].split("\\s*,\\s*")).mapToInt(Integer::parseInt).toArray();
        return out;
    }

    /** The real Evade menu over the world: open it, look round and switch mods on. */
    private void menu() throws Exception {
        BlockPos p = f.spot(0, 0);
        f.player(p, 20, System.getProperty("evade.footage.time", "1200"));
        pvpHud();
        clearUi();
        int[][] way = path("evade.footage.path", "0,1500,900;70,1500,900");
        roll("ad_menu", Integer.getInteger("evade.footage.ticks", 120), t -> {
            if (t == 6) ctx.setScreen(EvadeMenu::new);
        }, fr -> cursor(way, fr));
        saveTrack("ad_menu");
        ctx.setScreen(() -> null);
        ctx.waitTicks(4);
    }

    private void hudEdit() throws Exception {
        BlockPos p = f.spot(0, 0);
        f.player(p, 20, System.getProperty("evade.footage.time", "1200"));
        pvpHud();
        clearUi();
        int[][] way = path("evade.footage.path", "0,1500,900;70,1500,900");
        ctx.setScreen(() -> new net.evadeclient.gui.HudEditorScreen(null));
        roll("ad_hudedit", Integer.getInteger("evade.footage.ticks", 120), t -> ctx.runOnClient(c -> clicks(c, 0, 1)), fr -> cursor(way, fr));
        saveTrack("ad_hudedit");
        ctx.setScreen(() -> null);
        ctx.waitTicks(4);
    }

    // ---- cosmetics

    private Path site() {
        Path s = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (s != null && !Files.exists(s.resolve("site/cosmetics/catalog.json"))) s = s.getParent();
        if (s == null) throw new AssertionError("site/cosmetics not found");
        return s.resolve("site/cosmetics");
    }

    /** The live catalogue with these items' files put in the cosmetics cache (same hashes, so nothing is downloaded). */
    private void load(List<String> ids) throws Exception {
        Path site = site();
        JsonObject cat = JsonParser.parseString(Files.readString(site.resolve("catalog.json"))).getAsJsonObject();
        JsonArray items = new JsonArray();
        for (var e : cat.getAsJsonArray("items")) {
            var o = e.getAsJsonObject();
            String id = o.get("id").getAsString();
            if (!ids.contains(id)) continue;
            o.getAsJsonObject("assets").addProperty("base", "https://evadeclient.com/cosmetics/" + id + "/");
            items.add(o);
            Path cache = CosmeticAssets.cacheDir().resolve(id);
            Files.createDirectories(cache);
            try (var fs = Files.list(site.resolve(id))) { for (Path x : fs.toList()) Files.copy(x, cache.resolve(x.getFileName()), StandardCopyOption.REPLACE_EXISTING); }
        }
        cat.add("items", items);
        ctx.runOnClient(c -> {
            Wardrobe.setTestMode(true);
            Wardrobe.resetForTest();
            CosmeticsApi.transport = (method, path, body, token) -> {
                var r = new JsonObject();
                if (path.equals("me")) r = JsonParser.parseString("{\"owned\":[],\"equipped\":{}}").getAsJsonObject();
                else if (path.startsWith("players")) r.add("players", new JsonObject());
                else r.addProperty("ok", true);
                return java.util.concurrent.CompletableFuture.completedFuture(r);
            };
            CosmeticsCatalog.ignoreRemoteForTest = false;
            CosmeticsCatalog.loadBundled();
            CosmeticsCatalog.mergeRemote(cat);
            var m = net.evadeclient.module.misc.Cosmetics.get();
            m.setEnabled(true);
            m.showMine.set(true);
            m.hideInCombat.set(false);
            for (String id : ids) { var it = CosmeticsCatalog.get(id); if (it == null) System.out.println("[ads] no cosmetic " + id); else CosmeticAssets.request(it); }
        });
        for (int i = 0; i < 300; i++) {
            ctx.waitTick();
            if (ctx.computeOnClient(c -> ids.stream().map(CosmeticsCatalog::get).allMatch(it -> it == null || CosmeticAssets.state(it) == CosmeticAssets.State.READY))) break;
        }
        for (String id : ids) ctx.runOnClient(c -> { var it = CosmeticsCatalog.get(id); if (it != null && CosmeticAssets.state(it) != CosmeticAssets.State.READY) System.out.println("[ads] not ready " + id + " " + CosmeticAssets.error(it)); });
    }

    private void stage(String time) {
        f.cmd("effect give @p slow_falling 30 0 true");
        f.cmd("tp @p 1136 160 1136");
        ctx.waitTicks(200);
        BlockPos p = f.spot(1136, 1136);
        f.player(p, 68, time);
        f.cmd("clear @p");
        f.cmd("effect clear @p");
        for (String a : new String[]{"head", "chest", "legs", "feet"}) f.cmd("item replace entity @p armor." + a + " with air");
        f.cmd("item replace entity @p weapon.offhand with air");
        for (String b : new String[]{"tall_grass", "short_grass", "large_fern", "fern", "bush", "sweet_berry_bush", "firefly_bush"})
            f.cmd(String.format("fill %d %d %d %d %d %d air replace %s", p.getX() - 10, p.getY() - 4, p.getZ() - 10, p.getX() + 10, p.getY() + 6, p.getZ() + 10, b));
        ctx.runOnClient(c -> {
            var clip = EvadeClient.modules.get(net.evadeclient.module.visuals.CameraClip.class);
            if (clip != null) clip.setEnabled(false);
            c.options.bobView().set(false);
            c.options.fovEffectScale().set(0.0);
        });
        hud(false);
    }

    private void body(Minecraft c, float yaw) {
        c.player.setYBodyRot(yaw); c.player.yBodyRotO = yaw;
        c.player.setYHeadRot(yaw); c.player.yHeadRotO = yaw;
    }

    /** One outfit after another, the player standing still while the camera moves round slowly. */
    private void looks() throws Exception {
        // name|front or back|id,id,...
        String def = "saint|back|sword_saint_wings,ram_horns;glass|back|stained_glass_wings,moonphase_headband;koi|back|koi_fin_wings;moth|back|luna_moth_wings;fae|back|fae_wings;mecha|back|mecha_wings"
                + ";potion|back|potion_rack,plague_doctor;angel|back|angel_999_cape;dragon|back|imperial_dragon_cape";
        String[] sets = System.getProperty("evade.footage.looks", def).split(";");
        List<String> ids = new ArrayList<>();
        for (String s : sets) for (String id : s.split("\\|")[2].split(",")) if (!ids.contains(id)) ids.add(id);
        stage(System.getProperty("evade.footage.time", "12250"));
        load(ids);
        float base0 = Float.parseFloat(System.getProperty("evade.footage.yaw", "72"));
        float pitch = Float.parseFloat(System.getProperty("evade.footage.pitch", "6"));
        float swing = Float.parseFloat(System.getProperty("evade.footage.swing", "34"));
        int ticks = Integer.getInteger("evade.footage.ticks", 50);
        for (String s : sets) {
            String[] a = s.split("\\|");
            boolean front = a[1].equals("front");
            ctx.runOnClient(c -> {
                Wardrobe.takeOffAll();
                for (String id : a[2].split(",")) {
                    var it = CosmeticsCatalog.get(id);
                    if (it != null) System.out.println("[ads] wear " + id + " " + Wardrobe.equip(it.slot, id, -1));
                }
                c.options.setCameraType(front ? CameraType.THIRD_PERSON_FRONT : CameraType.THIRD_PERSON_BACK);
                body(c, base0);
            });
            if (a.length > 3) f.cmd("time set " + a[3]);
            float base = a.length > 4 ? Float.parseFloat(a[4]) : base0;
            ctx.waitTicks(20);
            freeLook = true;
            int total = SHORT ? Math.max(6, ticks / 10) * 3 : ticks * 3;
            roll("ad_look_" + a[0], ticks, t -> ctx.runOnClient(c -> { if (front) return; body(c, base); }), fr -> ctx.runOnClient(c -> {
                float k = fr / (float) total;
                float eased = k * (2 - k);              // starts quick, settles
                float yaw = base + swing * (1 - 2 * eased) * 0.5f;
                c.player.setYRot(yaw); c.player.yRotO = yaw;
                c.player.setXRot(pitch); c.player.xRotO = pitch;
                body(c, base);
            }));
            freeLook = false;
        }
        ctx.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
    }

    private void emotes() throws Exception {
        String[] list = System.getProperty("evade.footage.emotes", "backflip,breakdance,air_guitar,floss").split(",");
        List<String> ids = new ArrayList<>(List.of(list));
        String wear = System.getProperty("evade.footage.wear", "");
        for (String w : wear.split(",")) if (!w.isEmpty()) ids.add(w);
        stage(System.getProperty("evade.footage.time", "12250"));
        load(ids);
        float base = Float.parseFloat(System.getProperty("evade.footage.yaw", "250"));
        ctx.runOnClient(c -> { for (String w : wear.split(",")) if (!w.isEmpty()) { var it = CosmeticsCatalog.get(w); if (it != null) Wardrobe.equip(it.slot, w, -1); } });
        int ticks = Integer.getInteger("evade.footage.ticks", 50);
        for (String e : list) {
            ctx.runOnClient(c -> { c.options.setCameraType(CameraType.THIRD_PERSON_FRONT); c.player.setYRot(base); c.player.setXRot(4); body(c, base); });
            ctx.waitTicks(10);
            freeLook = true;
            FootageClock.on = true; FootageClock.nanos = clockBase;
            ctx.runOnClient(c -> { Emotes.moveCamera = false; System.out.println("[ads] emote " + e + " " + Emotes.play(CosmeticsCatalog.get(e))); });
            roll("ad_emote_" + e, ticks, t -> {}, fr -> ctx.runOnClient(c -> { c.player.setYRot(base); c.player.yRotO = base; c.player.setXRot(4); c.player.xRotO = 4; body(c, base); }));
            ctx.runOnClient(c -> Emotes.stop());
            freeLook = false;
        }
        ctx.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
    }

    /** Zoom in on something far off and back out. */
    private void zoom() throws Exception {
        BlockPos p = f.spot(0, 0);
        f.player(p, 20, System.getProperty("evade.footage.time", "1200"));
        pvpHud();
        clearUi();
        // The rival stands on a lookout, clear of the grass, so the zoom has something to land on.
        int x = p.getX(), y = p.getY() + 9, z = p.getZ() + 46;
        f.cmd(String.format("fill %d %d %d %d %d %d stone_bricks", x - 1, y - 24, z - 1, x + 1, y - 2, z + 1));
        f.cmd(String.format("fill %d %d %d %d %d %d polished_andesite", x - 2, y - 1, z - 2, x + 2, y - 1, z + 2));
        foe(x + 0.5, y, z + 0.5, "Vex", "evade_foe1", "diamond");
        f.cmd("data merge entity @e[tag=foe,limit=1] {NoAI:1b,NoGravity:1b}");
        f.cmd("effect clear @e[tag=foe]");
        ctx.waitTicks(5);
        roll("ad_zoom", 84, t -> {
            ctx.runOnClient(c -> { Footage.aim(c, new net.minecraft.world.phys.Vec3(x + 0.5, y + 1.0, z + 0.5), 12f); clicks(c, 0, 1); });
            if (t == 16) ctx.getInput().holdKey(InputConstants.KEY_Z);
            if (t == 60) ctx.getInput().releaseKey(InputConstants.KEY_Z);
        }, null);
    }
}
