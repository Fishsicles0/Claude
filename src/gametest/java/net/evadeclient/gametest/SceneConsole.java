package net.evadeclient.gametest;

import net.evadeclient.util.GameUi;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Properties;

/**
 * Keeps one game open and takes pictures on request: {@code -Devade.sceneconsole=DIR}. Drop a file of steps into DIR as
 * {@code run.txt}; it's done line by line, renamed to {@code done.txt}, and pictures land in DIR. This is how the
 * launcher's Versions page pictures were shot. Steps:
 * <pre>
 *   /any command            runs as the server ("@p" is the camera); "here /cmd" runs it at the camera, so ~ and ^ work
 *   find DIM BIOME [UP]     goes to the nearest BIOME, UP blocks above the ground, facing the widest view
 *   cave DIM BIOME          the same, in an open spot underground
 *   shader OFF|LOW|HIGH...  Evade Shaders' profile (options can be added: HIGH+!TAA)
 *   wait N                  N client ticks
 *   shot NAME               waits for the world to be drawn, then saves NAME.png
 *   quit
 * </pre>
 */
final class SceneConsole {
    private SceneConsole() {}

    static void run(ClientGameTestContext ctx) {
        Path dir = Path.of(System.getProperty("evade.sceneconsole")).toAbsolutePath();
        Path src = EvadeShadersTest.packSource();
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
            c.setSeed(System.getProperty("evade.sceneconsole.seed", "evadeshaders"));
            c.setAllowCommands(true);
        }).create()) {
            Files.createDirectories(dir);
            Map<String, Properties> profiles = EvadeShadersTest.profiles(src);
            EvadeShadersTest.installPack(ctx, src);
            String size = System.getProperty("evade.sceneconsole.size", "1280x720");
            ctx.getInput().resizeWindow(Integer.parseInt(size.split("x")[0]), Integer.parseInt(size.split("x")[1]));
            ctx.runOnClient(c -> {
                GameUi.setHudHidden(true);
                c.options.renderDistance().set(Integer.getInteger("evade.sceneconsole.distance", 8));
                c.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
            });
            for (String c : new String[]{"gamemode spectator @p", "gamerule doDaylightCycle false", "gamerule doWeatherCycle false",
                    "gamerule doMobSpawning false", "gamerule advance_time false", "gamerule advance_weather false", "gamerule spawn_mobs false"}) command(sp, c);
            Path todo = dir.resolve("run.txt");
            System.out.println("[scene] ready");
            while (true) {
                if (!Files.exists(todo)) { ctx.waitTicks(2); continue; }
                var lines = Files.readAllLines(todo);
                Files.move(todo, dir.resolve("done.txt"), StandardCopyOption.REPLACE_EXISTING);
                for (String l : lines) {
                    l = l.strip();
                    if (l.isEmpty() || l.startsWith("#")) continue;
                    System.out.println("[scene] " + l);
                    String[] a = l.split("\\s+");
                    if (l.startsWith("/")) command(sp, l.substring(1));
                    else if (a[0].equals("here")) command(sp, "execute as @p at @s run " + l.substring(l.indexOf('/') + 1));
                    else if (a[0].equals("find") || a[0].equals("cave")) go(sp, a[1], a[2], a[0].equals("cave"), a.length > 3 ? Integer.parseInt(a[3]) : 2);
                    else if (a[0].equals("wait")) ctx.waitTicks(Integer.parseInt(a[1]));
                    else if (a[0].equals("shader")) System.out.println("[scene] " + EvadeShadersTest.apply(ctx, a[1].equals("OFF") ? null : EvadeShadersTest.PACK_FILE,
                            a[1].equals("OFF") ? null : EvadeShadersTest.Filming.options(profiles, a[1])));
                    else if (a[0].equals("shot")) {
                        try { sp.getClientWorld().waitForChunksRender(false, 400); } catch (AssertionError e) { System.out.println("[scene] chunks still pending"); }
                        ctx.waitTicks(20);
                        Files.copy(ctx.takeScreenshot("scene-" + a[1]), dir.resolve(a[1] + ".png"), StandardCopyOption.REPLACE_EXISTING);
                    } else if (a[0].equals("quit")) {
                        EvadeShadersTest.apply(ctx, null, null);
                        ctx.runOnClient(c -> GameUi.setHudHidden(false));
                        return;
                    }
                }
                System.out.println("[scene] finished");
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            ctx.runOnClient(c -> net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).setEnabled(false));
            ctx.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
        }
    }

    private static void command(TestSingleplayerContext sp, String c) {
        try { sp.getServer().runCommand(c); } catch (Throwable t) { System.out.println("[scene] command failed: " + c + " (" + t.getMessage() + ")"); }
    }

    /** Puts the camera in the nearest {@code biome}: on the ground, or (cave) on a floor underground, facing the widest view. */
    private static void go(TestSingleplayerContext sp, String dim, String biome, boolean cave, int up) {
        String at = sp.getServer().computeOnServer(server -> {
            var w = server.getLevel(dim.equals("nether") ? Level.NETHER : dim.equals("end") ? Level.END : Level.OVERWORLD);
            var found = w.findClosestBiome3d(b -> b.unwrapKey().map(k -> k.identifier().getPath().equals(biome)).orElse(false),
                    new BlockPos(0, cave ? 0 : 64, 0), 6000, 32, cave ? 16 : 64);
            if (found == null) return null;
            BlockPos c = found.getFirst();
            float[] best = null;
            for (int gx = -4; gx <= 4; gx++) for (int gz = -4; gz <= 4; gz++) {
                int x = c.getX() + gx * 9, z = c.getZ() + gz * 9;
                w.getChunk(x >> 4, z >> 4);
                int top = cave ? c.getY() + 32 : w.getHeight(up < 0 ? Heightmap.Types.WORLD_SURFACE : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + up;
                int bottom = cave ? c.getY() - 32 : top;
                for (int y = bottom; y <= top; y++) {
                    if (!w.getBiome(new BlockPos(x, y, z)).unwrapKey().map(k -> k.identifier().getPath().equals(biome)).orElse(false)) continue;
                    if (cave) {
                        if (w.getBlockState(new BlockPos(x, y - 1, z)).isAir()) continue;
                        boolean open = true;
                        for (int k = 0; k < 4 && open; k++) open = w.getBlockState(new BlockPos(x, y + k, z)).isAir();
                        if (!open) continue;
                    }
                    for (int d = 0; d < 16; d++) {
                        double r = Math.toRadians(d * 22.5);
                        int far = 0;
                        for (; far < 64; far += 2) {
                            var st = w.getBlockState(BlockPos.containing(x + .5 - Math.sin(r) * far, y + 1.6, z + .5 + Math.cos(r) * far));
                            if (!(st.isAir() || up < 0 && st.getFluidState().isSource())) break;
                        }
                        float score = far > 45 ? 38 - (far - 45) * .3f : far;
                        if (best == null || score > best[4]) best = new float[]{x, y, z, d * 22.5f, score};
                    }
                }
            }
            return best == null ? null : (int) best[0] + ".5 " + (int) best[1] + " " + (int) best[2] + ".5 " + best[3] + " 6";
        });
        System.out.println("[scene] " + biome + " at " + at);
        if (at != null) command(sp, "execute in minecraft:" + (dim.equals("nether") ? "the_nether" : dim.equals("end") ? "the_end" : "overworld") + " run tp @p " + at);
    }
}
