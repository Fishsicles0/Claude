package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.module.ModuleManager;
import net.evadeclient.util.Guard;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.management.ObjectName;

/**
 * Long-session stability: joining and leaving servers and worlds, changing dimension, being sent back to the
 * configuration phase (what a proxy does when you change server) and reloading resource packs, over and over with
 * (almost) every mod on. Afterwards the worlds left behind must be gone from memory, and the heap, graphics objects
 * and threads must not have grown with the number of rounds.
 *
 * <p>JAVA_TOOL_OPTIONS=-Devade.stabilityonly=true runs only this; -Devade.stability.stages=rejoin,reload picks stages and
 * -Devade.stability.rounds=N sets the rounds (6 or more). -Devade.stability.dump=DIR writes a heap dump when a world stays in memory.
 */
public final class StabilityTest {
    private StabilityTest() {}

    private static final int ROUNDS = Math.max(6, Integer.getInteger("evade.stability.rounds", 12));
    private static final List<WeakReference<Object>> WORLDS = new ArrayList<>();

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static boolean stage(String name) {
        String only = System.getProperty("evade.stability.stages");
        return only == null || List.of(only.split(",")).contains(name);
    }

    static void run(ClientGameTestContext ctx) {
        Map<String, Boolean> before = ctx.computeOnClient(c -> {
            Map<String, Boolean> was = new LinkedHashMap<>();
            for (Module m : EvadeClient.modules.all()) {
                was.put(m.getName(), m.isEnabled());
                if (skip(m)) continue;
                try { m.setEnabled(true); } catch (RuntimeException e) { EvadeClient.LOG.warn("[stability] {} won't switch on", m.getName(), e); }
            }
            ModuleManager.CRASHED.clear();
            Guard.CAUGHT.clear();
            return was;
        });
        try {
            if (stage("rejoin")) rejoin(ctx);
            if (stage("reconfigure")) reconfigure(ctx);
            if (stage("worlds")) worlds(ctx);
            if (stage("dimensions")) dimensions(ctx);
            if (stage("reload")) reload(ctx);
            if (stage("packs")) packs(ctx);
            if (stage("kicks")) kicks(ctx);
            if (System.getProperty("evade.stability.stages", "").contains("look")) look(ctx, before);
            List<String> crashed = ctx.computeOnClient(c -> { List<String> l = new ArrayList<>(ModuleManager.CRASHED); l.addAll(Guard.CAUGHT); return l; });
            check(crashed.isEmpty(), "Stability: no mod failed in any of it (" + crashed + ")");
        } finally {
            ctx.runOnClient(c -> { for (Module m : EvadeClient.modules.all()) if (before.containsKey(m.getName())) m.setEnabled(before.get(m.getName())); });
        }
    }

    /** Mods that would end the session, stop the game's clock or only make sense by hand. */
    private static boolean skip(Module m) {
        return Set.of("Auto Reconnect", "Minimal Mode", "Hide HUD", "HUD Toggle", "Replay", "Clips", "Title Screen").contains(m.getName());
    }

    // ------------------------------------------------------------------ stages

    /** Only when asked for: a picture of every Evade screen, the HUD and vanilla's own screens, to look at next to other mods. */
    private static void look(ClientGameTestContext ctx, Map<String, Boolean> before) {
        // As a player has it: the mods that are on by default.
        ctx.runOnClient(c -> { for (Module m : EvadeClient.modules.all()) if (before.containsKey(m.getName())) m.setEnabled(before.get(m.getName())); });
        ctx.waitTicks(10);
        ctx.takeScreenshot("look-title");
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            sp.getServer().runCommand("time set day");
            sp.getServer().runCommand("give @a minecraft:diamond_sword");
            sp.getServer().runCommand("summon minecraft:horse ~2 ~ ~2 {Tame:1b,NoAI:1b,equipment:{saddle:{id:\"minecraft:saddle\"}}}");
            ctx.waitTicks(40);
            ctx.takeScreenshot("look-hud");
            sp.getServer().runCommand("gamemode survival @a");
            sp.getServer().runCommand("ride @p mount @e[type=minecraft:horse,limit=1]");
            ctx.waitTicks(20);
            ctx.takeScreenshot("look-riding");
            sp.getServer().runCommand("ride @p dismount");
            ctx.waitTicks(5);
            Map<String, java.util.function.Supplier<net.minecraft.client.gui.screens.Screen>> screens = new LinkedHashMap<>(FuzzTest.screens());
            screens.put("inventory", () -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
            screens.put("pause", () -> new net.minecraft.client.gui.screens.PauseScreen(true));
            for (var e : screens.entrySet()) {
                ctx.setScreen(e.getValue()::get);
                ctx.waitTicks(8);
                ctx.takeScreenshot("look-" + e.getKey().replace(' ', '-'));
                ctx.setScreen(() -> null);
                ctx.waitTick();
            }
        }
    }

    private static void rejoin(ClientGameTestContext ctx) {
        try (var server = ctx.worldBuilder().createServer(patient())) {
            Snap first = null;
            for (int i = 1; i <= ROUNDS; i++) {
                try (var conn = server.connect()) {
                    conn.getClientWorld().waitForChunksRender();
                    if (i == 1) {
                        server.runCommand("summon minecraft:pig 2 -59 4");
                        server.runCommand("summon minecraft:tnt 3 -59 6 {fuse:32000}");
                        server.runCommand("give @a minecraft:diamond_sword");
                    }
                    ctx.waitTicks(20);
                    note(ctx);
                    // Leaving with a menu open is what a kick or a server restart does.
                    if (i % 3 == 0) ctx.runOnClient(c -> c.setScreen(new net.evadeclient.gui.EvadeMenu()));
                    ctx.waitTicks(5);
                }
                ctx.waitFor(c -> c.level == null && c.getConnection() == null, 20 * 30);
                ctx.waitTicks(10);
                if (i == 4 || (first == null && i == ROUNDS)) first = snap(ctx, "after " + i + " joins");
            }
            ctx.waitTicks(400); // the test's own server, in the same memory, still unloads the chunks around you
            left(ctx, "leaving a server");
            grown(first, settled(ctx, first, "after " + ROUNDS + " joins", ROUNDS - 4), ROUNDS - 4, "joining and leaving a server " + ROUNDS + " times");
        }
    }

    /** A proxy's server switch: play, configuration, play again on the same connection. */
    /**
     * The test server runs in the same process as the game: chunks it is still making would count as the game's memory
     * (over 1,400 half-made ones, 16 MB, on a slow machine). Waits until their number stands still for 2 seconds.
     */
    private static void settle(ClientGameTestContext ctx, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
        int last = -1, still = 0;
        for (int i = 0; i < 120 && still < 4; i++) {
            int n = server.computeOnServer(s -> {
                int sum = 0;
                for (var l : s.getAllLevels()) sum += l.getChunkSource().getLoadedChunksCount() + l.getChunkSource().getPendingTasksCount();
                return sum;
            });
            still = n == last ? still + 1 : 0;
            last = n;
            ctx.waitTicks(10);
        }
        EvadeClient.LOG.info("[stability] the server's chunks stand still at {}", last);
    }

    private static void reconfigure(ClientGameTestContext ctx) {
        WORLDS.clear();
        try (var server = ctx.worldBuilder().createServer(patient()); var conn = server.connect()) {
            conn.getClientWorld().waitForChunksRender();
            Snap first = null;
            for (int i = 1; i <= ROUNDS; i++) {
                note(ctx);
                boolean menu = i % 2 == 0;
                if (menu) ctx.runOnClient(c -> c.setScreen(new net.evadeclient.gui.EvadeMenu()));
                server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).connection.switchToConfig());
                ctx.waitFor(c -> c.level == null, 20 * 30);
                ctx.waitTicks(10);
                server.runOnServer(s -> {
                    for (var con : List.copyOf(s.getConnection().getConnections()))
                        if (con.getPacketListener() instanceof net.minecraft.server.network.ServerConfigurationPacketListenerImpl cfg) cfg.returnToWorld();
                });
                ctx.waitFor(c -> c.level != null && c.player != null && c.screen == null, 20 * 60);
                ctx.waitTicks(20);
                if (i == 4) { settle(ctx, server); first = snap(ctx, "after 4 switches"); }
            }
            ctx.waitTicks(20);
            left(ctx, "a proxy server switch");
            settle(ctx, server);
            if (first != null) grown(first, settled(ctx, first, "after " + ROUNDS + " switches", ROUNDS - 4), ROUNDS - 4, "switching server behind a proxy " + ROUNDS + " times");
        }
        ctx.waitFor(c -> c.level == null && c.getConnection() == null, 20 * 30);
    }

    private static void worlds(ClientGameTestContext ctx) {
        WORLDS.clear();
        Snap first = null;
        int n = Math.max(4, ROUNDS / 2);
        for (int i = 1; i <= n; i++) {
            try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
                sp.getClientWorld().waitForChunksRender();
                ctx.waitTicks(20);
                note(ctx);
            }
            ctx.waitTicks(10);
            if (i == 2) first = snap(ctx, "after 2 worlds");
        }
        ctx.waitTicks(20);
        left(ctx, "leaving a singleplayer world");
        grown(first, settled(ctx, first, "after " + n + " worlds", n - 2), n - 2, "opening and leaving " + n + " worlds");
    }

    private static void dimensions(ClientGameTestContext ctx) {
        WORLDS.clear();
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            sp.getServer().runCommand("gamemode creative @a");
            Snap first = null;
            for (int i = 1; i <= ROUNDS; i++) {
                note(ctx);
                String dim = i % 2 == 1 ? "the_nether" : "overworld";
                sp.getServer().runCommand("execute in minecraft:" + dim + " run tp @a 0 100 0");
                ctx.waitFor(c -> c.level != null && c.level.dimension().identifier().getPath().equals(dim), 20 * 60);
                ctx.waitTicks(30);
                if (i == 4) first = snap(ctx, "after 4 dimension changes");
            }
            ctx.waitTicks(20);
            left(ctx, "changing dimension", 2); // vanilla keeps two: the search index the session's first, the F3 screen a chunk of another
            if (first != null) grown(first, settled(ctx, first, "after " + ROUNDS + " dimension changes", ROUNDS - 4), ROUNDS - 4, "changing dimension " + ROUNDS + " times");
        }
        ctx.waitTicks(10);
    }

    private static void reload(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            Snap first = null;
            if (Boolean.getBoolean("evade.stability.textures")) snap(ctx, "before the first reload");
            int n = Math.max(6, ROUNDS * 2 / 3);
            for (int i = 1; i <= n; i++) {
                var done = ctx.computeOnClient(c -> c.reloadResourcePacks());
                ctx.waitFor(c -> done.isDone() && c.getOverlay() == null, 20 * 120);
                ctx.waitTicks(20);
                // Draw the menu and the Wardrobe too, so their pictures are loaded again each time.
                ctx.runOnClient(c -> c.setScreen(new net.evadeclient.gui.EvadeMenu()));
                ctx.waitTicks(10);
                ctx.runOnClient(c -> c.setScreen(null));
                if (i == 3) first = snap(ctx, "after 3 reloads");
                else if (Boolean.getBoolean("evade.stability.textures")) snap(ctx, "after reload " + i);
            }
            if (System.getProperty("evade.stability.dump") != null) dump(Path.of(System.getProperty("evade.stability.dump"), "reloads.hprof"));
            grown(first, settled(ctx, first, "after " + n + " reloads", n - 3), n - 3, "reloading resource packs " + n + " times");
            // ImmediatelyFast's big font pages: only for fonts really in use, not all 300 of Evade's (FontPages).
            int big = ctx.computeOnClient(c -> { int k = 0; for (var t : sizes().entrySet()) if (t.getKey().equals("2048x2048") || t.getKey().equals("1024x1024")) k += (int) t.getValue()[0]; return k; });
            check(big < 80, "Stability: Evade's fonts don't each take a big page (" + big + " pictures of 1024 x 1024 or 2048 x 2048)");
            ctx.takeScreenshot("evade-stability-after-reloads");
        }
        ctx.waitTicks(10);
    }

    // ------------------------------------------------------------------ broken resource packs

    private interface Broken { byte[] of(String path, byte[] real); }

    /** Packs with every picture, text file or shader damaged in some way: ugly is fine, a crash or a dead mod isn't. */
    private static void packs(ClientGameTestContext ctx) {
        byte[] dot = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");
        java.nio.charset.Charset utf = java.nio.charset.StandardCharsets.UTF_8;
        Map<String, Broken> cases = new LinkedHashMap<>();
        cases.put("cut-off pictures", (p, real) -> sprite(p) ? java.util.Arrays.copyOf(real, real.length / 2) : null);
        cases.put("empty pictures", (p, real) -> sprite(p) ? new byte[0] : null);
        cases.put("one-pixel pictures", (p, real) -> p.endsWith(".png") ? dot : null);
        cases.put("cut-off json", (p, real) -> json(p) ? java.util.Arrays.copyOf(real, real.length / 2) : null);
        cases.put("json of the wrong kind", (p, real) -> json(p) ? "[1, null, {\"x\": []}]".getBytes(utf) : null);
        cases.put("nonsense animations", (p, real) -> p.endsWith(".png") && p.length() % 3 == 0 ? new byte[]{1} : null); // see below: writes .mcmeta
        cases.put("every picture cut off", (p, real) -> p.endsWith(".png") ? java.util.Arrays.copyOf(real, real.length / 2) : null); // the game itself refuses this one
        cases.put("broken shaders", (p, real) -> p.endsWith(".fsh") || p.endsWith(".vsh") || p.endsWith(".glsl") ? "void main( { nonsense".getBytes(utf) : null);
        cases.put("broken fonts", (p, real) -> p.endsWith(".ttf") || p.endsWith(".otf") ? java.util.Arrays.copyOf(real, real.length / 3) : null);
        String only = System.getProperty("evade.stability.pack", "");
        List<String> bad = new ArrayList<>();
        Path dir = ctx.computeOnClient(c -> c.getResourcePackDirectory());
        List<String> selected = ctx.computeOnClient(c -> List.copyOf(c.getResourcePackRepository().getSelectedIds()));
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            for (var e : cases.entrySet()) {
                if (!only.isEmpty() && !List.of(only.split(",")).contains(e.getKey().replace(' ', '-'))) continue;
                String name = "evade-test-" + e.getKey().replace(' ', '-');
                Path root = dir.resolve(name);
                int files = ctx.computeOnClient(c -> write(c, root, e.getKey(), e.getValue()));
                EvadeClient.LOG.info("[stability] pack with {}: {} files", e.getKey(), files);
                Set<String> before = failed(ctx);
                use(ctx, selected, "file/" + name);
                boolean kept = ctx.computeOnClient(c -> c.getResourcePackRepository().getSelectedIds().contains("file/" + name));
                draw(ctx, "evade-pack-" + e.getKey().replace(' ', '-'));
                Set<String> now = failed(ctx);
                now.removeAll(before);
                for (String f : now) bad.add(e.getKey() + ": " + f);
                EvadeClient.LOG.info("[stability] pack with {}: {}, failed: {}", e.getKey(), kept ? "in use" : "refused by the game", now);
                use(ctx, selected, null);
                delete(root);
            }
            // Things people leave in the folder: a cut-off zip, an empty one, a folder without pack.mcmeta, a text file called .zip.
            List<Path> litter = List.of(dir.resolve("evade-test-cut.zip"), dir.resolve("evade-test-empty.zip"), dir.resolve("evade-test- folder #1 {0} %s"), dir.resolve("evade-test-text.zip"));
            try {
                Files.write(litter.get(0), new byte[]{'P', 'K', 3, 4, 20, 0, 0, 0, 8, 0, 1, 2, 3});
                Files.write(litter.get(1), new byte[0]);
                Files.createDirectories(litter.get(2).resolve("assets/minecraft/textures"));
                Files.writeString(litter.get(3), "not a zip");
            } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            Set<String> before = failed(ctx);
            use(ctx, selected, null);
            ctx.setScreen(() -> new net.evadeclient.gui.PackFeaturesScreen(null));
            ctx.waitTicks(20);
            draw(ctx, "evade-pack-litter");
            Set<String> now = failed(ctx);
            now.removeAll(before);
            for (String f : now) bad.add("litter: " + f);
            for (Path p : litter) delete(p);
        }
        check(bad.isEmpty(), "Stability: " + cases.size() + " kinds of broken resource pack and a messy pack folder break nothing of Evade's (" + bad + ")");
        ctx.runOnClient(c -> { ModuleManager.CRASHED.clear(); Guard.CAUGHT.clear(); });
        ctx.waitTicks(10);
    }

    /** Pictures the game puts together in sheets: a damaged one is shown as the pink and black square. */
    private static boolean sprite(String p) {
        return p.endsWith(".png") && (p.startsWith("textures/gui/sprites") || p.startsWith("textures/block") || p.startsWith("textures/item") || p.startsWith("textures/particle"));
    }

    /** The game refuses a pack whose fonts, particles or locator bar styles don't load; it lives with the rest. */
    private static boolean json(String p) {
        return p.endsWith(".json") && (p.startsWith("models/") || p.startsWith("blockstates/") || p.startsWith("items/") || p.startsWith("lang/") || p.startsWith("equipment/"));
    }

    private static Set<String> failed(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> { Set<String> l = new java.util.LinkedHashSet<>(ModuleManager.CRASHED); l.addAll(Guard.CAUGHT); return l; });
    }

    private static void use(ClientGameTestContext ctx, List<String> selected, String extra) {
        var done = ctx.computeOnClient(c -> {
            var repo = c.getResourcePackRepository();
            repo.reload();
            List<String> l = new ArrayList<>(selected);
            if (extra != null) l.add(extra);
            repo.setSelected(l);
            return c.reloadResourcePacks();
        });
        // A pack the game refuses leaves this future open for good: it loads again without any packs instead.
        ctx.waitTicks(5);
        ctx.waitFor(c -> c.getOverlay() == null, 20 * 60);
        ctx.waitTicks(20);
        if (extra == null && !done.isDone()) throw new AssertionError("FAILED: the game's own packs don't load any more");
    }

    private static void draw(ClientGameTestContext ctx, String shot) {
        ctx.takeScreenshot(shot);
        List<java.util.function.Supplier<net.minecraft.client.gui.screens.Screen>> l = List.of(net.evadeclient.gui.EvadeMenu::new,
                () -> new net.evadeclient.gui.HudEditorScreen(null), () -> new net.evadeclient.cosmetics.WardrobeScreen(null),
                () -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
        for (int i = 0; i < l.size(); i++) {
            var s = l.get(i);
            ctx.setScreen(s::get);
            ctx.waitTicks(10);
            if (i == 0) ctx.takeScreenshot(shot + "-menu");
            ctx.setScreen(() -> null);
            ctx.waitTicks(2);
        }
    }

    private static int write(net.minecraft.client.Minecraft c, Path root, String what, Broken broken) {
        int n = 0;
        try {
            Files.createDirectories(root);
            Files.writeString(root.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"" + what + "\",\"min_format\":1,\"max_format\":9999,\"supported_formats\":[1,9999],\"pack_format\":64}}");
            for (String top : List.of("textures", "font", "lang", "models", "blockstates", "items", "atlases", "equipment", "particles", "shaders", "post_effect", "waypoint_style", "cosmetics", "")) {
                var found = top.isEmpty() ? Map.<net.minecraft.resources.Identifier, net.minecraft.server.packs.resources.Resource>of() : c.getResourceManager().listResources(top, id -> true);
                for (var e : found.entrySet()) {
                    byte[] real;
                    try (var in = e.getValue().open()) { real = in.readAllBytes(); }
                    byte[] b = broken.of(e.getKey().getPath(), real);
                    if (b == null) continue;
                    boolean meta = what.equals("nonsense animations");
                    Path to = root.resolve("assets").resolve(e.getKey().getNamespace()).resolve(e.getKey().getPath() + (meta ? ".mcmeta" : ""));
                    Files.createDirectories(to.getParent());
                    if (meta) Files.writeString(to, n % 2 == 0 ? "{\"animation\":{\"frametime\":0,\"width\":7,\"height\":-3,\"frames\":[99999]}}" : "{\"animation\":[], \"gui\":{\"scaling\":{\"type\":\"nine_slice\",\"width\":0,\"height\":0,\"border\":50}}}");
                    else Files.write(to, b);
                    n++;
                }
            }
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        return n;
    }

    /** Only ever given the packs this test wrote. */
    private static void delete(Path p) {
        if (!p.getFileName().toString().startsWith("evade-test-")) throw new IllegalArgumentException(p.toString());
        try (var walk = Files.walk(p)) {
            for (Path x : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(x);
        } catch (java.io.IOException e) { EvadeClient.LOG.warn("[stability] couldn't delete {}", p, e); }
    }

    // ------------------------------------------------------------------ sudden disconnects

    /** Kicked with every screen open, the server gone while joining, and servers that say nothing or nonsense. */
    private static void kicks(ClientGameTestContext ctx) {
        List<String> bad = new ArrayList<>();
        Set<String> before = failed(ctx);
        int n = 0;
        try (var server = ctx.worldBuilder().createServer(patient())) {
            Map<String, java.util.function.Supplier<net.minecraft.client.gui.screens.Screen>> screens = new LinkedHashMap<>(FuzzTest.screens());
            screens.put("no screen", () -> null);
            screens.put("inventory", () -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
            String only = System.getProperty("evade.stability.kick", "");
            for (var e : screens.entrySet()) {
                if (!only.isEmpty() && !only.equals(e.getKey())) continue;
                try (var conn = server.connect()) {
                    conn.getClientWorld().waitForChunksRender();
                    ctx.setScreen(e.getValue()::get);
                    ctx.waitTicks(3);
                    server.runOnServer(s -> { for (var p : List.copyOf(s.getPlayerList().getPlayers())) p.connection.disconnect(net.minecraft.network.chat.Component.literal("Kicked by the test \u00a7c%s {0}")); });
                    ctx.waitFor(c -> c.level == null && c.getConnection() == null, 20 * 30);
                    ctx.waitTicks(5);
                    String after = ctx.computeOnClient(c -> c.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen ? "" : String.valueOf(c.screen));
                    if (!after.isEmpty()) bad.add(e.getKey() + ": shows " + after + " after a kick");
                    ctx.setScreen(TitleScreen::new);
                    n++;
                } catch (Throwable t) { // the test's own close() may complain that it's disconnected already
                    if (ctx.computeOnClient(c -> c.level != null)) bad.add(e.getKey() + ": " + t);
                }
                ctx.waitTicks(3);
            }
        }
        Set<String> now = failed(ctx);
        now.removeAll(before);
        bad.addAll(now);
        check(bad.isEmpty(), "Stability: kicked with " + n + " different screens open, always back at the disconnect screen, nothing failed (" + bad + ")");

        // Servers that go wrong while joining.
        bad.clear();
        byte[] junk = new byte[4096];
        new java.util.Random(7).nextBytes(junk);
        Map<String, byte[]> answers = new LinkedHashMap<>();
        answers.put("hangs up", new byte[0]);
        answers.put("answers nonsense", junk);
        answers.put("answers a web page", "HTTP/1.1 400 Bad Request\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        answers.put("isn't there", null);
        for (var e : answers.entrySet()) {
            try (var socket = new java.net.ServerSocket(0, 5, java.net.InetAddress.getLoopbackAddress())) {
                int port = socket.getLocalPort();
                if (e.getValue() == null) socket.close();
                else {
                    Thread t = new Thread(() -> {
                        try {
                            while (true) try (var s = socket.accept()) { Thread.sleep(100); s.getOutputStream().write(e.getValue()); s.getOutputStream().flush(); Thread.sleep(100); } catch (java.net.SocketException x) { if (socket.isClosed()) return; }
                        } catch (Exception done) { }
                    }, "stability-bad-server");
                    t.setDaemon(true);
                    t.start();
                }
                ctx.runOnClient(c -> {
                    var data = new net.minecraft.client.multiplayer.ServerData("Bad server", "127.0.0.1:" + port, net.minecraft.client.multiplayer.ServerData.Type.OTHER);
                    net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), c, net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(data.ip), data, false, null);
                });
                ctx.waitFor(c -> c.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen, 20 * 40);
                ctx.waitTicks(5);
                ctx.setScreen(TitleScreen::new);
            } catch (java.io.IOException x) { throw new java.io.UncheckedIOException(x); }
            catch (AssertionError x) { bad.add("a server that " + e.getKey() + ": still at " + ctx.computeOnClient(c -> String.valueOf(c.screen))); ctx.setScreen(TitleScreen::new); }
            ctx.waitTicks(5);
        }
        now = failed(ctx);
        now.removeAll(before);
        bad.addAll(now);
        check(bad.isEmpty(), "Stability: a server that hangs up, answers nonsense or isn't there ends at the disconnect screen (" + bad + ")");
    }

    // ------------------------------------------------------------------ measuring

    private static void note(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> { if (c.level != null) WORLDS.add(new WeakReference<>(c.level)); });
    }

    /** Every world noted, except the one being played, has left memory. */
    private static void left(ClientGameTestContext ctx, String what) {
        //#if MC26
        //$$ left(ctx, what, 1); // Minecraft 26 keeps the last one itself, in its chunk renderer, until the next world
        //#else
        left(ctx, what, 0);
        //#endif
    }

    private static void left(ClientGameTestContext ctx, String what, int vanilla) {
        gc();
        ClientLevel now = ctx.computeOnClient(c -> c.level);
        int alive = 0;
        List<Integer> which = new ArrayList<>();
        for (int i = 0; i < WORLDS.size(); i++) {
            Object w = WORLDS.get(i).get();
            if (w != null && w != now) { alive++; which.add(i + 1); }
        }
        now = null;
        String dir = System.getProperty("evade.stability.dump");
        if (alive > vanilla && dir != null) dump(Path.of(dir, "world-" + what.replace(' ', '-') + ".hprof"));
        check(alive <= vanilla, "Stability: " + what + " lets go of the old world (" + alive + " of " + WORLDS.size() + " still in memory" + (alive > 0 ? ": rounds " + which : "") + ")");
    }

    /** The server waits while a snapshot is taken; on a busy machine its watchdog would take that for a hang. */
    private static java.util.Properties patient() {
        var p = new java.util.Properties();
        p.setProperty("max-tick-time", "-1");
        return p;
    }

    private record Snap(long heapKb, int textures, int buffers, int framebuffers, int programs, int threads, Map<String, long[]> classes, List<String> threadNames) {}

    /** Which pictures are on the graphics card: by "width x height" how many and their bytes (at 4 a pixel). -Devade.stability.textures=true logs them. */
    private static Map<String, long[]> sizes() {
        Map<String, long[]> by = new LinkedHashMap<>();
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        while (GL11.glGetError() != 0) { }
        for (int id = 1; id < 60_000; id++) {
            if (!GL11.glIsTexture(id)) continue;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
            boolean flat = GL11.glGetError() == 0;
            int w = flat ? GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) : 0, h = flat ? GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) : 0;
            long[] v = by.computeIfAbsent(w + "x" + h, k -> new long[2]);
            v[0]++;
            v[1] += 4L * w * h;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
        return by;
    }

    private static Snap snap(ClientGameTestContext ctx, String when) {
        gc();
        int[] gl = ctx.computeOnClient(c -> {
            int[] n = new int[4];
            for (int id = 1; id < 60_000; id++) {
                if (GL11.glIsTexture(id)) n[0]++;
                if (GL15.glIsBuffer(id)) n[1]++;
                if (GL30.glIsFramebuffer(id)) n[2]++;
                if (GL20.glIsProgram(id)) n[3]++;
            }
            return n;
        });
        Map<String, long[]> classes = histogram();
        long heap = classes.values().stream().mapToLong(v -> v[1]).sum() / 1024;
        List<String> names = Thread.getAllStackTraces().keySet().stream().map(Thread::getName).sorted().toList();
        Snap s = new Snap(heap, gl[0], gl[1], gl[2], gl[3], names.size(), classes, names);
        EvadeClient.LOG.info("[stability] {}: heap {} MB, {} textures, {} buffers, {} framebuffers, {} programs, {} threads",
                when, heap / 1024, s.textures, s.buffers, s.framebuffers, s.programs, s.threads);
        if (Boolean.getBoolean("evade.stability.textures")) EvadeClient.LOG.info("[stability] {}: textures by size {}", when, ctx.computeOnClient(c -> sizes()).entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1])).limit(25).map(e -> e.getKey() + "x" + e.getValue()[0] + "=" + e.getValue()[1] / 1048576 + "MB").toList());
        return s;
    }

    /**
     * The later measurement. The built-in server may still be making the last world's chunks (tens of MB that go away
     * by themselves), so memory that looks like growth is measured again a few seconds later. A leak stays.
     */
    private static Snap settled(ClientGameTestContext ctx, Snap first, String when, int rounds) {
        Snap s = snap(ctx, when);
        for (int i = 0; i < 4 && perRound(first, s, rounds) >= MAX_KB_A_ROUND; i++) {
            ctx.waitTicks(100);
            s = snap(ctx, when + ", " + (i + 1) * 5 + " s later");
        }
        return s;
    }

    private static final long MAX_KB_A_ROUND = 1024;
    /** Over a few rounds, a cache that fills once would count as growth. */
    private static long perRound(Snap a, Snap b, int rounds) { return (b.heapKb - a.heapKb) / Math.max(4, rounds); }

    private static void grown(Snap a, Snap b, int rounds, String what) {
        long perRound = perRound(a, b, rounds);
        List<String> top = new ArrayList<>();
        b.classes.entrySet().stream()
                .map(e -> Map.entry(e.getKey(), e.getValue()[0] - a.classes.getOrDefault(e.getKey(), new long[2])[0]))
                .filter(e -> e.getValue() >= rounds)
                .sorted((x, y) -> Long.compare(b.classes.get(y.getKey())[1] - a.classes.getOrDefault(y.getKey(), new long[2])[1],
                        b.classes.get(x.getKey())[1] - a.classes.getOrDefault(x.getKey(), new long[2])[1]))
                .limit(40).forEach(e -> top.add(e.getKey() + " +" + e.getValue()));
        EvadeClient.LOG.info("[stability] grew while {}: {}", what, top);
        List<String> evade = b.classes.entrySet().stream().filter(e -> e.getKey().startsWith("net.evadeclient"))
                .filter(e -> e.getValue()[0] - a.classes.getOrDefault(e.getKey(), new long[2])[0] >= rounds)
                .map(e -> e.getKey() + " +" + (e.getValue()[0] - a.classes.getOrDefault(e.getKey(), new long[2])[0])).sorted().toList();
        EvadeClient.LOG.info("[stability] Evade objects that grew while {}: {}", what, evade);
        if (b.threads > a.threads) {
            List<String> fresh = new ArrayList<>(b.threadNames);
            for (String n : a.threadNames) fresh.remove(n);
            EvadeClient.LOG.info("[stability] new threads while {}: {}", what, fresh);
        }
        check(perRound < MAX_KB_A_ROUND, "Stability: " + what + " doesn't fill the memory (" + a.heapKb / 1024 + " MB, then " + b.heapKb / 1024 + " MB, " + perRound + " KB a round)");
        int some = Math.max(4, rounds); // a few are made the first time something is seen
        check(b.textures - a.textures < some && b.framebuffers - a.framebuffers < some && b.programs - a.programs < some,
                "Stability: " + what + " leaves no graphics objects behind (textures " + a.textures + " to " + b.textures + ", framebuffers "
                        + a.framebuffers + " to " + b.framebuffers + ", programs " + a.programs + " to " + b.programs + ", buffers " + a.buffers + " to " + b.buffers + ")");
        check(b.threads - a.threads < Math.max(8, rounds), "Stability: " + what + " leaves no threads behind (" + a.threads + " to " + b.threads + ")");
    }

    private static void gc() {
        for (int i = 0; i < 4; i++) {
            System.gc();
            try { Thread.sleep(150); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    private static final Map<String, String> NAMES = new java.util.HashMap<>();

    /** Live objects by class: count and bytes. Classes under 50 KB are left out unless they're Evade's. */
    private static Map<String, long[]> histogram() {
        Map<String, long[]> out = new TreeMap<>();
        try {
            String text = (String) ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),
                    "gcClassHistogram", new Object[]{null}, new String[]{String[].class.getName()});
            for (String line : text.split("\n")) {
                String[] p = line.trim().split("\\s+");
                if (p.length < 4 || !p[0].endsWith(":")) continue;
                if (Long.parseLong(p[2]) < 50_000 && !p[3].startsWith("net.evadeclient")) continue;
                long[] v = out.computeIfAbsent(NAMES.computeIfAbsent(p[3], k -> k), k -> new long[2]);
                v[0] += Long.parseLong(p[1]);
                v[1] += Long.parseLong(p[2]);
            }
        } catch (Exception e) {
            throw new AssertionError("No class histogram", e);
        }
        return out;
    }

    private static void dump(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.deleteIfExists(file);
            ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class).dumpHeap(file.toString(), true);
            EvadeClient.LOG.info("[stability] heap dump: {}", file);
        } catch (Exception e) {
            EvadeClient.LOG.warn("[stability] no heap dump", e);
        }
    }

    static void finish(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).setEnabled(false);
            c.setScreen(new TitleScreen());
        });
        ctx.waitTicks(3);
    }
}
