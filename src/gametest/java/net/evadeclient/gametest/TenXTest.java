package net.evadeclient.gametest;

import com.google.gson.JsonElement;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.setting.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The "10x" FPS rounds (Dec 9 2026): the same heavy scenes measured with Evade off and on, so a run with no FPS mods
 * ({@code fetch-test-mods.py --no-perf}: the vanilla renderer) and a run with the launcher's FPS mods (what Feather,
 * Lunar and Badlion-style clients ship: Sodium, Lithium, culling...) give vanilla, "the usual FPS stack" and Evade
 * side by side. Every scene is measured at the same video settings first ("same settings": only engine work changes),
 * then with Evade's one-click FPS Modes (which also trade looks for speed). "[gametest] TENX" lines in the log.
 *
 * <p>{@code JAVA_TOOL_OPTIONS=-Devade.tenxonly=true}; {@code -Devade.tenxsecs=N} sets the window (default 8 s),
 * {@code -Devade.tenxscenes=busy,lobby,crowd,far} picks scenes, {@code -Devade.tenxconfigs=off,same,balanced,max}
 * picks configurations.
 */
public final class TenXTest {
    private TenXTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static void log(String fmt, Object... args) {
        EvadeClient.LOG.info("[gametest] TENX " + String.format(Locale.ROOT, fmt, args));
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (System.getProperty("evade.fightab") != null) { TeamFight.compare(ctx, sp, System.getProperty("evade.fightab").split(",")); return; }
        String attribScene = System.getProperty("evade.tenxattrib");
        if (attribScene != null) { attribution(ctx, sp, attribScene); return; }
        int secs = Integer.getInteger("evade.tenxsecs", 8);
        List<String> scenes = List.of(System.getProperty("evade.tenxscenes", "busy,lobby,crowd,far,storage").split(","));
        List<String> configs = List.of(System.getProperty("evade.tenxconfigs", "off,balanced-before,balanced,max-before,max").split(","));
        boolean sodium = FabricLoader.getInstance().isModLoaded("sodium");
        String stack = sodium ? "fps-mods" : "vanilla-renderer";
        log("stack: %s (%s)", stack, ctx.computeOnClient(c -> Performance.installedAddons()));
        Map<String, Boolean> enabledBefore = ctx.computeOnClient(c -> {
            Map<String, Boolean> m = new LinkedHashMap<>();
            for (Module mod : EvadeClient.modules.all()) m.put(mod.getName(), mod.isEnabled());
            return m;
        });
        Map<String, JsonElement> perfSnap = ctx.computeOnClient(c -> snapshot(EvadeClient.modules.get(Performance.class)));
        int rdBefore = ctx.computeOnClient(c -> c.options.renderDistance().get());
        List<String> rows = new ArrayList<>();
        // The software renderer here fills pixels on the CPU: at 1920x1080 every configuration measures the same
        // rasteriser. A small window leaves the game's own work (what a real graphics card waits on) in charge.
        String[] size = System.getProperty("evade.tenxsize", "854x480").split("x");
        ctx.getInput().resizeWindow(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
        String win = ctx.computeOnClient(c -> c.getWindow().getWidth() + "x" + c.getWindow().getHeight());
        log("window: %s", win);
        try {
            for (String scene : scenes) {
                build(ctx, sp, scene);
                for (String cfg : configs) {
                    configure(ctx, sp, cfg, enabledBefore, perfSnap);
                    boolean jfr = (scene + "/" + cfg).equals(System.getProperty("evade.tenxjfr"));
                    Object rec = jfr ? FpsPassTest.startJfr() : null;
                    int fd0 = ctx.computeOnClient(c -> net.evadeclient.util.FarDetail.dropped);
                    int st0 = ctx.computeOnClient(c -> Performance.signTextSkipped);
                    long[] c0 = cpu(ctx);
                    FpsPassTest.Window w = FpsPassTest.measure(ctx, scene + "/" + cfg, secs);
                    long[] c1 = cpu(ctx);
                    int farDropped = ctx.computeOnClient(c -> net.evadeclient.util.FarDetail.dropped) - fd0;
                    if (scene.equals("lobby") && (cfg.equals("off") || cfg.equals("balanced")))
                        check(cfg.equals("off") ? farDropped == 0 : farDropped > 0, "Far Mob Details: far armor stands drop their armor and items with Performance on, never with it off ("
                                + cfg + ": " + farDropped + " layers skipped)");
                    int signSkipped = ctx.computeOnClient(c -> Performance.signTextSkipped) - st0;
                    if (scene.equals("lobby") && (cfg.equals("off") || cfg.equals("max")))
                        check(cfg.equals("off") ? signSkipped == 0 : signSkipped > 0, "Sign Text Distance: far signs skip their text with Max FPS, never with Performance off ("
                                + cfg + ": " + signSkipped + " skipped, " + signsNear(ctx) + " signs loaded)");
                    if (rec != null) FpsPassTest.stopJfr(rec, "evade-tenx-" + scene + "-" + cfg + ".jfr");
                    // Render-thread CPU per frame: what a PC with a real graphics card waits on in a CPU-bound scene
                    // (the software renderer here also draws on the CPU, but on other threads).
                    double cpuMs = (c1[0] - c0[0]) / 1e6 / Math.max(1, c1[1] - c0[1]);
                    String row = String.format(Locale.ROOT, "%-16s %-7s %-16s avg %7.1f FPS  1%%low %7.1f  %6.2f ms  cpu %6.2f ms  %7.1f KB/frame  RD %d  scale %s",
                            stack, scene, cfg, w.avgFps(), w.low1(), w.msPerFrame(), cpuMs, w.bytesPerFrame() / 1024.0,
                            ctx.computeOnClient(c -> c.options.renderDistance().get()),
                            ctx.computeOnClient(c -> EvadeClient.modules.get(Performance.class).isEnabled()
                                    ? EvadeClient.modules.get(Performance.class).renderScaleNow.get() : "100%"));
                    log("ROW %s", row);
                    rows.add(row);
                }
                clear(ctx, sp, scene);
            }
        } finally {
            ctx.runOnClient(c -> {
                for (Module m : EvadeClient.modules.all()) {
                    Boolean was = enabledBefore.get(m.getName());
                    if (was != null) m.setEnabled(was);
                }
                restore(EvadeClient.modules.get(Performance.class), perfSnap);
                c.options.renderDistance().set(rdBefore);
            });
            ctx.getInput().resizeWindow(1920, 1080);
        }
        for (String r : rows) log("SUMMARY %s", r);
    }

    /**
     * {@code -Devade.tenxattrib=SCENE}: render-thread CPU per frame of each module that is on by default, in that
     * scene: Performance alone, then Performance plus one module, each against a fresh Performance-alone window.
     */
    private static void attribution(ClientGameTestContext ctx, TestSingleplayerContext sp, String scene) {
        int secs = Integer.getInteger("evade.tenxsecs", 4);
        Map<String, Boolean> before = ctx.computeOnClient(c -> {
            Map<String, Boolean> m = new LinkedHashMap<>();
            for (Module mod : EvadeClient.modules.all()) m.put(mod.getName(), mod.isEnabled());
            return m;
        });
        List<String> defaults = new ArrayList<>();
        for (var e : before.entrySet()) if (e.getValue()) defaults.add(e.getKey());
        defaults.remove("Performance");
        defaults.remove("Client Settings");
        defaults.add("<all defaults>");
        build(ctx, sp, scene);
        List<String> rows = new ArrayList<>();
        for (String g : defaults) {
            ctx.runOnClient(c -> {
                for (Module m : EvadeClient.modules.all())
                    if (!(m instanceof net.evadeclient.module.client.ClientSettings)) m.setEnabled(false);
                EvadeClient.modules.get(Performance.class).setEnabled(true);
            });
            ctx.waitTicks(20);
            long[] a0 = cpu(ctx);
            ctx.waitTicks(20 * secs);
            long[] a1 = cpu(ctx);
            ctx.runOnClient(c -> {
                for (Module m : EvadeClient.modules.all())
                    if (g.equals("<all defaults>") ? before.getOrDefault(m.getName(), false) : m.getName().equals(g)) m.setEnabled(true);
            });
            ctx.waitTicks(20);
            long[] b0 = cpu(ctx);
            ctx.waitTicks(20 * secs);
            long[] b1 = cpu(ctx);
            double base = (a1[0] - a0[0]) / 1e6 / Math.max(1, a1[1] - a0[1]), with = (b1[0] - b0[0]) / 1e6 / Math.max(1, b1[1] - b0[1]);
            String row = String.format(Locale.ROOT, "%-30s %+7.2f ms cpu/frame (%.2f -> %.2f)", g, with - base, base, with);
            log("ATTRIB %s %s", scene, row);
            rows.add(row);
        }
        clear(ctx, sp, scene);
        ctx.runOnClient(c -> { for (Module m : EvadeClient.modules.all()) { Boolean w = before.get(m.getName()); if (w != null) m.setEnabled(w); } });
        rows.sort((x, y) -> Double.compare(Double.parseDouble(y.substring(30, 38).trim()), Double.parseDouble(x.substring(30, 38).trim())));
        for (String r : rows) log("ATTRIB-SORTED %s %s", scene, r);
    }

    /** Sign block entities the client has loaded within 64 blocks of the camera. */
    private static String signsNear(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> {
            int n = 0;
            var cam = c.player.blockPosition();
            for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
                var chunk = c.level.getChunk((cam.getX() >> 4) + dx, (cam.getZ() >> 4) + dz);
                for (var be : chunk.getBlockEntities().values())
                    if (be instanceof net.minecraft.world.level.block.entity.SignBlockEntity) n++;
            }
            return n + " (client block at 202,-61,0: " + c.level.getBlockState(new net.minecraft.core.BlockPos(202, -61, 0)) + ")";
        });
    }

    /** {render thread CPU ns, frames}. Includes the 60-tick settle, so it is per frame over settle + window. */
    private static long[] cpu(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> new long[]{java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime(),
                net.evadeclient.util.FrameStats.totalFrames()});
    }

    /** off: Evade's modules off. same: Evade's engine work on at the same video settings. balanced / max: the presets. */
    private static void configure(ClientGameTestContext ctx, TestSingleplayerContext sp, String cfg, Map<String, Boolean> before, Map<String, JsonElement> perfSnap) {
        ctx.runOnClient(c -> {
            Performance p = EvadeClient.modules.get(Performance.class);
            for (Module m : EvadeClient.modules.all())
                if (!(m instanceof net.evadeclient.module.client.ClientSettings)) m.setEnabled(false);
            restore(p, perfSnap);
            c.options.renderDistance().set(RD);
            c.options.simulationDistance().set(RD);
            // Every configuration runs uncapped (the game's own AFK cap and VSync would measure the cap, not the game).
            c.options.enableVsync().set(false);
            c.options.framerateLimit().set(260);
            c.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
            if (cfg.equals("off")) return;
            // Settings first, Performance last: otherwise its defaults (render distance cap, lighter video settings)
            // apply for a tick and the window measures the chunks being rebuilt twice.
            for (Module m : EvadeClient.modules.all()) if (m != p) m.setEnabled(before.getOrDefault(m.getName(), false));
            switch (cfg) {
                case "same" -> { // Evade's work, none of its video trade-offs
                    p.fpsMode.set("Custom");
                    p.renderCap.set(0.0);
                    p.renderScale.set(100.0);
                    p.lighterOptions.set(false);
                    p.lowEnd.set(false);
                    p.particlePercent.set(100.0);
                    p.tuneSodium.set(false);
                }
                case "balanced" -> p.fpsMode.set("Balanced");
                case "max" -> p.fpsMode.set("Max FPS");
                // The same presets as before these rounds: Far Mob Details and Sign Text Distance off.
                case "balanced-before", "max-before" -> p.fpsMode.set(cfg.startsWith("max") ? "Max FPS" : "Balanced");
                default -> { }
            }
            p.adaptive.set(false);
            p.setEnabled(true);
            if (cfg.endsWith("-before")) RoundsOff.pending = true;
        });
        ctx.waitTicks(40);
        if (RoundsOff.pending) { // after the preset has been applied (on a tick), switch this round's additions off
            ctx.runOnClient(c -> {
                Performance p = EvadeClient.modules.get(Performance.class);
                p.farMobDetail.set(0.0);
                p.signTextDistance.set(0.0);
            });
            RoundsOff.pending = false;
        }
        try { sp.getClientWorld().waitForChunksRender(); } catch (AssertionError e) { ctx.waitTicks(100); }
    }

    private static final class RoundsOff { static boolean pending; }

    /** Render distance every configuration starts from (what most players run). */
    static final int RD = 16;

    // ------------------------------------------------------------------ scenes (superflat test world, ground at y -61)

    private static void build(ClientGameTestContext ctx, TestSingleplayerContext sp, String scene) {
        var s = sp.getServer();
        // The server can't place blocks in chunks nobody has loaded: go there first and let them load.
        String[] at = switch (scene) {
            case "lobby" -> new String[]{"220", "-52", "10"};
            case "crowd" -> new String[]{"-184", "-50", "10"};
            case "fight" -> new String[]{"600", "-60", "600"};
            case "far" -> new String[]{"1000", "-30", "100"};
            case "storage" -> new String[]{"404", "-56", "10"};
            default -> null;
        };
        if (at != null) {
            s.runCommand("gamemode spectator @a");
            s.runCommand("tp @a " + at[0] + " " + at[1] + " " + at[2]);
            ctx.waitTicks(100);
            try { sp.getClientWorld().waitForChunksRender(); } catch (AssertionError e) { ctx.waitTicks(100); }
        }
        switch (scene) {
            case "busy" -> { FpsPassTest.buildScene(ctx, sp); return; }
            case "lobby" -> lobby(s);
            case "crowd" -> crowd(s);
            case "far" -> far(s);
            case "storage" -> storage(s);
            case "fight" -> TeamFight.start(ctx, sp);
            default -> throw new AssertionError("no scene " + scene);
        }
        ctx.waitTicks(100);
        try { sp.getClientWorld().waitForChunksRender(); } catch (AssertionError e) { ctx.waitTicks(200); } // far teleports load slowly here
    }

    private static void common(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext s) {
        s.runCommand("gamemode spectator @a");
        for (String c : new String[]{"time set noon", "weather clear", "gamerule advance_time false", "gamerule command_block_output false", "kill @e[type=!player]"})
            s.runCommand(c);
    }

    private static void cmd(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext s, String fmt, Object... a) {
        s.runCommand(String.format(Locale.ROOT, fmt, a));
    }

    /** A server lobby / base: rows of chests, signs with text, banners, heads, beds, armor stands and item frames. */
    private static void lobby(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext s) {
        common(s);
        int x0 = 200, z0 = 0;
        cmd(s, "fill %d -61 %d %d -50 %d air", x0 - 2, z0 - 2, x0 + 42, z0 + 42); // under fill's 32,768-block limit
        cmd(s, "fill %d -62 %d %d -62 %d polished_andesite", x0 - 2, z0 - 2, x0 + 42, z0 + 42);
        String[] be = {"chest", "oak_sign[rotation=8]{front_text:{messages:[\"Evade\",\"Lobby\",\"Shop\",\"#1\"]}}",
                "white_banner[rotation=8]", "player_head", "red_bed[facing=north,part=foot]", "trapped_chest", "ender_chest", "bell[attachment=floor]",
                "lectern", "enchanting_table", "conduit", "decorated_pot", "barrel", "shulker_box"};
        for (int i = 0; i < 20; i++) for (int j = 0; j < 20; j++)
            cmd(s, "setblock %d -61 %d %s", x0 + i * 2, z0 + j * 2, be[(i + j * 3) % be.length]);
        for (int i = 0; i < 60; i++)
            cmd(s, "summon armor_stand %d -60 %d {ShowArms:1b,equipment:{head:{id:\"minecraft:diamond_helmet\",count:1},chest:{id:\"minecraft:iron_chestplate\",count:1},mainhand:{id:\"minecraft:diamond_sword\",count:1}}}",
                    x0 + 1 + (i % 20) * 2, z0 + 1 + (i / 20) * 13);
        cmd(s, "fill %d -60 %d %d -55 %d stone", x0, z0 + 42, x0 + 40, z0 + 42);
        for (int i = 0; i < 40; i++)
            cmd(s, "summon item_frame %d %d %d {Facing:2b,Item:{id:\"minecraft:diamond_sword\",count:1}}", x0 + i, -58 + (i % 3), z0 + 41);
        cmd(s, "tp @a %d -52 %d 0 30", x0 + 20, z0 - 10);
    }

    /** A mob farm / hub crowd: 300 mobs in a pen. */
    private static void crowd(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext s) {
        common(s);
        int x0 = -200, z0 = 0;
        String[] mobs = {"villager", "zombie", "cow", "sheep", "pig", "chicken", "skeleton", "iron_golem", "horse", "wolf"};
        for (int i = 0; i < 300; i++)
            cmd(s, "summon %s %.1f -60 %.1f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Invulnerable:1b}", mobs[i % mobs.length],
                    x0 + (i % 20) * 1.7, z0 + (i / 20) * 1.7);
        cmd(s, "tp @a %d -50 %d 0 35", x0 + 16, z0 - 12);
    }

    /** A storage room: walls of chests (what FastChest is for), 32 wide, 8 high, on both sides of a corridor. */
    private static void storage(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext s) {
        common(s);
        int x0 = 400, z0 = 0;
        cmd(s, "fill %d -61 %d %d -50 %d air", x0 - 2, z0 - 2, x0 + 12, z0 + 34);
        for (int y = -61; y < -53; y++) {
            cmd(s, "fill %d %d %d %d %d %d chest[facing=east]", x0, y, z0, x0, y, z0 + 31);
            cmd(s, "fill %d %d %d %d %d %d chest[facing=west]", x0 + 8, y, z0, x0 + 8, y, z0 + 31);
            cmd(s, "fill %d %d %d %d %d %d chest[facing=north]", x0 + 1, y, z0 + 32, x0 + 7, y, z0 + 32);
        }
        cmd(s, "tp @a %d -56 %d 0 15", x0 + 4, z0 - 4);
    }

    /** Far view: open ground with scattered towers to the horizon, camera high and looking flat (render distance bound). */
    private static void far(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext s) {
        common(s);
        for (int i = 0; i < 40; i++) {
            int x = 1000 + (i * 37) % 200 - 100, z = 40 + (i * 53) % 240;
            cmd(s, "fill %d -60 %d %d %d %d %s", x, z, x + 3, -60 + 6 + (i * 7) % 20, z + 3, i % 2 == 0 ? "oak_log" : "oak_leaves");
        }
        cmd(s, "tp @a 1000 -30 0 0 10");
    }

    private static void clear(ClientGameTestContext ctx, TestSingleplayerContext sp, String scene) {
        if (scene.equals("fight")) TeamFight.stop(ctx);
        if (scene.equals("busy")) { FpsPassTest.clearScene(ctx, sp); return; }
        var s = sp.getServer();
        s.runCommand("kill @e[type=!player]");
        s.runCommand("gamerule advance_time true");
        s.runCommand("gamerule command_block_output true");
        s.runCommand("gamemode survival @a");
        s.runCommand("tp @a 0 -60 0 0 0");
        ctx.waitTicks(10);
    }

    private static Map<String, JsonElement> snapshot(Module m) {
        Map<String, JsonElement> out = new HashMap<>();
        for (Setting<?> s : m.getSettings()) out.put(s.getName(), s.toJson());
        return out;
    }

    private static void restore(Module m, Map<String, JsonElement> snap) {
        for (Setting<?> s : m.getSettings()) if (snap.containsKey(s.getName())) s.loadJson(snap.get(s.getName()));
    }
}
