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
        try (var server = ctx.worldBuilder().createServer()) {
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
            ctx.waitTicks(20);
            left(ctx, "leaving a server");
            grown(first, snap(ctx, "after " + ROUNDS + " joins"), ROUNDS - 4, "joining and leaving a server " + ROUNDS + " times");
        }
    }

    /** A proxy's server switch: play, configuration, play again on the same connection. */
    private static void reconfigure(ClientGameTestContext ctx) {
        WORLDS.clear();
        try (var server = ctx.worldBuilder().createServer(); var conn = server.connect()) {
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
                if (i == 4) first = snap(ctx, "after 4 switches");
            }
            ctx.waitTicks(20);
            left(ctx, "a proxy server switch");
            if (first != null) grown(first, snap(ctx, "after " + ROUNDS + " switches"), ROUNDS - 4, "switching server behind a proxy " + ROUNDS + " times");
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
        grown(first, snap(ctx, "after " + n + " worlds"), n - 2, "opening and leaving " + n + " worlds");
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
            if (first != null) grown(first, snap(ctx, "after " + ROUNDS + " dimension changes"), ROUNDS - 4, "changing dimension " + ROUNDS + " times");
        }
        ctx.waitTicks(10);
    }

    private static void reload(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            Snap first = null;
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
            }
            if (System.getProperty("evade.stability.dump") != null) dump(Path.of(System.getProperty("evade.stability.dump"), "reloads.hprof"));
            grown(first, snap(ctx, "after " + n + " reloads"), n - 3, "reloading resource packs " + n + " times");
            ctx.takeScreenshot("evade-stability-after-reloads");
        }
        ctx.waitTicks(10);
    }

    // ------------------------------------------------------------------ measuring

    private static void note(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> { if (c.level != null) WORLDS.add(new WeakReference<>(c.level)); });
    }

    /** Every world noted, except the one being played, has left memory. */
    private static void left(ClientGameTestContext ctx, String what) { left(ctx, what, 0); }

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

    private record Snap(long heapKb, int textures, int buffers, int framebuffers, int programs, int threads, Map<String, long[]> classes, List<String> threadNames) {}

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
        return s;
    }

    private static void grown(Snap a, Snap b, int rounds, String what) {
        long perRound = (b.heapKb - a.heapKb) / Math.max(1, rounds);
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
        check(perRound < 1024, "Stability: " + what + " doesn't fill the memory (" + a.heapKb / 1024 + " MB, then " + b.heapKb / 1024 + " MB, " + perRound + " KB a round)");
        check(b.textures - a.textures < rounds && b.framebuffers - a.framebuffers < rounds && b.programs - a.programs < rounds,
                "Stability: " + what + " leaves no graphics objects behind (textures " + a.textures + " to " + b.textures + ", framebuffers "
                        + a.framebuffers + " to " + b.framebuffers + ", programs " + a.programs + " to " + b.programs + ", buffers " + a.buffers + " to " + b.buffers + ")");
        check(b.threads - a.threads < Math.max(4, rounds), "Stability: " + what + " leaves no threads behind (" + a.threads + " to " + b.threads + ")");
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
