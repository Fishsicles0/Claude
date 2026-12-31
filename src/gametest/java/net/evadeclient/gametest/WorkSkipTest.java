package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.AmbientScan;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Work Performance leaves out must not change anything you can see: the empty glow pass (EntityOutlineSkipMixin) gives
 * the same picture pixel for pixel, with and without a glowing mob, at full and reduced resolution, and the ambient
 * block scan (AmbientScan) gives the game's own answers at every spot in the overworld and the Nether.
 * Its own world with real terrain. {@code -Devade.workskiponly=true} runs only this.
 */
public final class WorkSkipTest {
    private WorkSkipTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed("2511240025");
            w.setAllowCommands(true);
            w.setWorldType(new net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.WorldTypeEntry(
                    w.getSettings().worldgenLoadContext().lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.NORMAL)));
        }).create()) {
            var s = sp.getServer();
            s.runCommand("gamemode spectator @a");
            s.runCommand("time set noon");
            s.runCommand("weather clear");
            s.runCommand("gamerule advance_time false");
            s.runCommand("gamerule spawn_mobs false");
            s.runCommand("tp @a 0 90 0 0 0");
            ctx.runOnClient(c -> {
                c.options.renderDistance().set(6);
                c.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                EvadeClient.modules.get(Performance.class).setEnabled(true);
            });
            ctx.waitTicks(120);
            scan(ctx, "overworld");
            if (!TestCompat.MC26) glow(ctx, sp); // Minecraft 26 leaves the pass out itself
            s.runCommand("execute in minecraft:the_nether run tp @a 0 60 0 0 0");
            ctx.waitTicks(200);
            scan(ctx, "Nether");
        } finally {
            ctx.runOnClient(c -> { Performance.skipEmptyOutlines = true; AmbientScan.enabled = true; net.evadeclient.util.GameUi.setHudHidden(false); });
        }
    }

    // ------------------------------------------------------------------ ambient block effects

    private static void scan(ClientGameTestContext ctx, String where) {
        long before = ctx.computeOnClient(c -> Performance.ambientLookupsReused);
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> Performance.ambientLookupsReused) > before, "Ambient scan: runs every tick in the " + where);
        String same = ctx.computeOnClient(c -> {
            var level = c.level;
            var system = level.environmentAttributes();
            var attr = EnvironmentAttributes.AMBIENT_PARTICLES;
            var r = new java.util.Random(11);
            Set<Object> biomes = new HashSet<>(), blocks = new HashSet<>();
            int spots = 0;
            // Several centres, also across the bottom and top of the world and over negative coordinates.
            for (int round = 0; round < 60; round++) {
                BlockPos at = c.player.blockPosition().offset(r.nextInt(97) - 48, 0, r.nextInt(97) - 48)
                        .atY(round % 10 == 0 ? level.getMinY() : round % 10 == 1 ? level.getMaxY() : r.nextInt(level.getHeight()) + level.getMinY());
                AmbientScan.begin();
                for (int i = 0; i < 1334; i++) {
                    BlockPos p = at.offset(r.nextInt(32) - r.nextInt(32), r.nextInt(32) - r.nextInt(32), r.nextInt(32) - r.nextInt(32));
                    var block = AmbientScan.block(level, p);
                    var real = level.getBlockState(p); // a chunk that isn't here yet: "void air" there, plain air here, both empty
                    if (block != real && !(block.isAir() && real.isAir())) return "block differs at " + p.toShortString();
                    if (block.getFluidState() != level.getFluidState(p)) return "fluid differs at " + p.toShortString();
                    Object v = AmbientScan.ambient(level, system, attr, p);
                    if (!v.equals(system.getValue(attr, p))) return "particles differ at " + p.toShortString();
                    biomes.add(level.getBiomeManager().getNoiseBiomeAtQuart(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2));
                    blocks.add(block);
                    spots++;
                }
                AmbientScan.end();
            }
            return "ok: " + spots + " spots, " + biomes.size() + " biomes, " + blocks.size() + " block states";
        });
        check(same.startsWith("ok"), "Ambient scan: the same block, fluid and particles as the game in the " + where + " (" + same + ")");
        String us = ctx.computeOnClient(c -> {
            BlockPos p = c.player.blockPosition();
            double[] best = {1e9, 1e9};
            for (int i = 0; i < 400; i++) {
                AmbientScan.enabled = (i & 1) == 1;
                long t = System.nanoTime();
                c.level.animateTick(p.getX(), p.getY(), p.getZ());
                double v = (System.nanoTime() - t) / 1000.0;
                if (i > 100) best[i & 1] = Math.min(best[i & 1], v);
            }
            AmbientScan.enabled = true;
            c.particleEngine.clearParticles();
            return String.format(Locale.ROOT, "%.0f -> %.0f us a tick", best[0], best[1]);
        });
        EvadeClient.LOG.info("[gametest] WORKSKIP ambient scan, {}: {}", where, us);
    }

    // ------------------------------------------------------------------ the empty glow pass

    private static void glow(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("execute positioned 0 200 0 run fill -8 199 2 8 199 18 minecraft:stone");
        s.runCommand("tp @a 0 201 0 0 12");
        s.runCommand("summon minecraft:pig 0 200 7 {NoAI:1b,Silent:1b,Tags:[\"glowtest\"],Rotation:[40f,0f]}");
        ctx.waitTicks(40);
        s.runCommand("tick freeze");
        ctx.runOnClient(c -> { net.evadeclient.util.GameUi.setHudHidden(true); c.particleEngine.clearParticles(); });
        ctx.waitTicks(20);
        var p = ctx.computeOnClient(c -> EvadeClient.modules.get(Performance.class));
        boolean dynamic = ctx.computeOnClient(c -> p.dynamicResolution.get());
        double scale = ctx.computeOnClient(c -> p.renderScale.get());
        for (int percent : new int[]{100, 70}) {
            ctx.runOnClient(c -> { p.dynamicResolution.set(false); p.renderScale.set((double) percent); });
            ctx.waitTicks(20);
            pictures(ctx, "nothing glowing, " + percent + "% scale", "plain" + percent, false);
            s.runCommand("data modify entity @e[tag=glowtest,limit=1] Glowing set value 1b");
            ctx.waitTicks(10);
            pictures(ctx, "a glowing mob, " + percent + "% scale", "glow" + percent, true);
            s.runCommand("data modify entity @e[tag=glowtest,limit=1] Glowing set value 0b");
            ctx.waitTicks(10);
            pictures(ctx, "after the glow ends, " + percent + "% scale", "after" + percent, false);
        }
        if (Boolean.getBoolean("evade.workskiponly")) abFrames(ctx);
        ctx.runOnClient(c -> { p.dynamicResolution.set(dynamic); p.renderScale.set(scale); net.evadeclient.util.GameUi.setHudHidden(false); });
        s.runCommand("tick unfreeze");
        s.runCommand("kill @e[tag=glowtest]");
        ctx.waitTicks(5);
    }

    /** Frame time with and without the empty pass, taken in turns in one scene so machine noise hits both alike. */
    private static void abFrames(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> { c.options.enableVsync().set(false); c.options.framerateLimit().set(260);
            c.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED); });
        for (int[] size : new int[][]{{854, 480}, {1920, 1080}}) {
            ctx.getInput().resizeWindow(size[0], size[1]);
            ctx.waitTicks(20);
            List<Float> off = new java.util.ArrayList<>(), on = new java.util.ArrayList<>();
            for (int turn = 0; turn < 16; turn++) {
                boolean skip = (turn & 1) == 1;
                ctx.runOnClient(c -> Performance.skipEmptyOutlines = skip);
                ctx.waitTicks(3);
                long from = ctx.computeOnClient(c -> net.evadeclient.util.FrameStats.totalFrames());
                ctx.waitTicks(20);
                ctx.runOnClient(c -> {
                    int n = (int) (net.evadeclient.util.FrameStats.totalFrames() - from);
                    for (int i = 0; i < n; i++) (skip ? on : off).add(net.evadeclient.util.FrameStats.recent(i));
                });
            }
            java.util.Collections.sort(off);
            java.util.Collections.sort(on);
            EvadeClient.LOG.info("[gametest] WORKSKIP glow pass at {}x{}: median frame {} -> {} ms ({} and {} frames)", size[0], size[1],
                    off.get(off.size() / 2), on.get(on.size() / 2), off.size(), on.size());
        }
    }

    private static void pictures(ClientGameTestContext ctx, String what, String file, boolean glowing) {
        ctx.runOnClient(c -> Performance.skipEmptyOutlines = false);
        ctx.waitTicks(4);
        Path game = ctx.takeScreenshot("workskip-" + file + "-game");
        Path again = ctx.takeScreenshot("workskip-" + file + "-game2");
        List<String> vanilla = FlightTest.passes(ctx);
        ctx.runOnClient(c -> Performance.skipEmptyOutlines = true);
        ctx.waitTicks(4);
        Path evade = ctx.takeScreenshot("workskip-" + file + "-evade");
        List<String> ours = FlightTest.passes(ctx);
        int noise = different(game, again), diff = different(game, evade);
        check(diff == 0, "Glow pass: the picture is identical with it left out, " + what + " (" + diff + " pixels differ, " + noise + " between two of the game's own)");
        long a = outlinePasses(vanilla), b = outlinePasses(ours);
        check(a > 0 && (glowing ? b == a : b == 0), "Glow pass: " + (glowing ? "still drawn with " : "left out with ") + what + " (" + a + " -> " + b + " passes)");
        if (glowing) {
            int outline = different(lastPlain, evade);
            check(outline > 50, "Glow pass: the outline shows with " + what + " (" + outline + " pixels)");
        } else lastPlain = evade;
    }

    private static Path lastPlain;

    private static long outlinePasses(List<String> passes) {
        return passes.stream().filter(l -> l.toLowerCase(Locale.ROOT).contains("outline") || l.contains("Blit render target")).count();
    }

    /** Pixels that aren't exactly equal (-1: unreadable or another size). */
    private static int different(Path a, Path b) {
        try (var x = NativeImage.read(Files.newInputStream(a)); var y = NativeImage.read(Files.newInputStream(b))) {
            if (x.getWidth() != y.getWidth() || x.getHeight() != y.getHeight()) return -1;
            int n = 0;
            for (int j = 0; j < x.getHeight(); j++) for (int i = 0; i < x.getWidth(); i++) if (x.getPixel(i, j) != y.getPixel(i, j)) n++;
            return n;
        } catch (Exception e) {
            return -1;
        }
    }
}
