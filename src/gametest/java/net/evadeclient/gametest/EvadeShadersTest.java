package net.evadeclient.gametest;

import net.evadeclient.util.GameUi;
import net.evadeclient.EvadeClient;
import net.evadeclient.util.ShaderSwitch;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Evade Shaders (shaders/evade-shaders/): checks the pack loads in Iris and draws the world, and (in its own mode)
 * films every quality profile in a set of scenes for visual review and frame-time comparison.
 * <ul>
 *   <li>{@link #run}: part of the normal suite. Loads the pack on its MEDIUM defaults, checks Iris reports no shader
 *       error and the world isn't drawn black, then puts the previous shader state back. Skipped without Iris.</li>
 *   <li>{@link #film}: {@code -Devade.shadershots=true} (via JAVA_TOOL_OPTIONS). Builds a scene (pond, trees, glass,
 *       lights, a closed cave, the Nether, the End), then for shaders off, POTATO..ULTRA and any other packs named in
 *       {@code -Devade.shadershots.compare=a.zip,b.zip} takes screenshots and times frames. Output:
 *       {@code -Devade.shadershots.dir} (default ../evade-shaders-shots) with timings.txt.
 *       {@code -Devade.shadershots.against=DIR} is an older copy of the pack: every profile is shot and timed with
 *       both, one after the other in the same world, {@code -Devade.shadershots.rounds} times (before and after).</li>
 * </ul>
 */
final class EvadeShadersTest {
    static final String PACK_FILE = "Evade Shaders (test).zip";

    private EvadeShadersTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    // ------------------------------------------------------------------ pack plumbing

    /** shaders/evade-shaders/ in the repository (the run directory is build/run/clientGameTest). */
    static Path packSource() {
        String other = System.getProperty("evade.shadershots.pack", ""); // an older copy of the pack, for before/after shots
        if (!other.isEmpty()) return Path.of(other);
        Path p = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        for (; p != null; p = p.getParent()) {
            Path c = p.resolve("shaders/evade-shaders");
            if (Files.isDirectory(c.resolve("shaders"))) return c;
        }
        return null;
    }

    /** Zips the pack source into shaderpacks/ (the same layout scripts/build-evade-shaders.py produces). */
    static void installPack(ClientGameTestContext ctx, Path src) throws IOException { installPack(ctx, src, PACK_FILE); }

    static void installPack(ClientGameTestContext ctx, Path src, String file) throws IOException {
        Path dir = ctx.computeOnClient(c -> ShaderSwitch.packsDir());
        Files.createDirectories(dir);
        Path zip = dir.resolve(file);
        try (OutputStream o = Files.newOutputStream(zip); ZipOutputStream z = new ZipOutputStream(o);
             Stream<Path> files = Files.walk(src.resolve("shaders"))) {
            for (Path f : files.filter(Files::isRegularFile).sorted().toList()) {
                z.putNextEntry(new ZipEntry("shaders/" + src.resolve("shaders").relativize(f).toString().replace('\\', '/')));
                z.write(Files.readAllBytes(f));
                z.closeEntry();
            }
            z.putNextEntry(new ZipEntry("LICENSE"));
            z.write(Files.readAllBytes(src.resolve("LICENSE")));
            z.closeEntry();
        }
    }

    /** Option values of each quality profile, read from shaders.properties (same rules as Iris' profiles). */
    static Map<String, Properties> profiles(Path src) throws IOException {
        String text = Files.readString(src.resolve("shaders/shaders.properties")).replace("\\\n", " ");
        Map<String, Properties> out = new LinkedHashMap<>();
        Matcher m = Pattern.compile("(?m)^profile\\.(\\w+)\\s*=\\s*(.*)$").matcher(text);
        while (m.find()) {
            Properties p = new Properties();
            for (String tok : m.group(2).trim().split("\\s+")) {
                if (tok.startsWith("profile.")) p.putAll(out.get(tok.substring(8)));
                else if (tok.contains("=")) p.setProperty(tok.substring(0, tok.indexOf('=')), tok.substring(tok.indexOf('=') + 1));
                else if (tok.startsWith("!")) p.setProperty(tok.substring(1), "false");
                else p.setProperty(tok, "true");
            }
            out.put(m.group(1), p);
        }
        return out;
    }

    private static Object iris(String method, Class<?>[] types, Object... args) throws ReflectiveOperationException {
        return Class.forName("net.irisshaders.iris.Iris").getMethod(method, types).invoke(null, args);
    }

    /** Switches to {@code file} (null = shaders off) with the given option values; returns Iris' stored error, if any. */
    static String apply(ClientGameTestContext ctx, String file, Properties options) {
        return ctx.computeOnClient(c -> {
            try {
                if (options != null) {
                    iris("queueShaderPackOptionsFromProperties", new Class<?>[]{Properties.class}, options);
                }
                String msg = ShaderSwitch.applyPack(file);
                Object err = iris("getStoredError", new Class<?>[0]);
                if (err instanceof java.util.Optional<?> o && o.isPresent()) return String.valueOf(o.get());
                return msg.startsWith("Couldn't") ? msg : "";
            } catch (ReflectiveOperationException e) {
                return "reflection: " + e;
            }
        });
    }

    private static double meanBrightness(Path png) {
        try {
            BufferedImage img = ImageIO.read(png.toFile());
            long sum = 0;
            int n = 0;
            for (int y = 0; y < img.getHeight(); y += 4) for (int x = 0; x < img.getWidth(); x += 4) {
                int rgb = img.getRGB(x, y);
                sum += ((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255);
                n += 3;
            }
            return (double) sum / n;
        } catch (IOException e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ suite check

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        Path src = packSource();
        if (!ctx.computeOnClient(c -> ShaderSwitch.irisLoaded())) {
            EvadeClient.LOG.info("[gametest] SKIP: Evade Shaders check (Iris is not loaded)");
            return;
        }
        // Not a skip: a run that never found the pack must not end green.
        check(src != null, "The Evade Shaders source is found from the run folder (or set -Devade.shadershots.pack)");
        if (src == null) return;
        String before = ctx.computeOnClient(c -> ShaderSwitch.enabled() ? ShaderSwitch.selectedPack().orElse(null) : null);
        try {
            installPack(ctx, src);
            check(profiles(src).keySet().equals(java.util.Set.of("POTATO", "LOW", "MEDIUM", "HIGH", "ULTRA")),
                    "Evade Shaders defines the POTATO, LOW, MEDIUM, HIGH and ULTRA profiles");
            sp.getServer().runCommand("time set 6000");
            String err = apply(ctx, PACK_FILE, null);
            check(err.isEmpty(), "Evade Shaders loads in Iris without shader errors (" + err + ")");
            ctx.waitTicks(10);
            boolean inUse = ctx.computeOnClient(c -> ShaderSwitch.inUse());
            check(inUse, "Iris draws the world with Evade Shaders");
            double lum = meanBrightness(ctx.takeScreenshot("evade-shaders-medium"));
            check(lum > 8, String.format(Locale.ROOT, "Evade Shaders draws a visible daytime world (mean brightness %.1f)", lum));
        } catch (IOException e) {
            throw new AssertionError("FAILED: Evade Shaders pack files: " + e);
        } finally {
            apply(ctx, before, null);
            Path dir = ctx.computeOnClient(c -> ShaderSwitch.packsDir());
            try { Files.deleteIfExists(dir.resolve(PACK_FILE)); Files.deleteIfExists(dir.resolve(PACK_FILE + ".txt")); } catch (IOException ignored) {}
        }
    }

    // ------------------------------------------------------------------ screenshot + timing mode

    private record Scene(String name, String dimension, BlockPos pos, float yaw, float pitch, String time, String weather) {}

    static void film(ClientGameTestContext ctx) {
        Path out = Path.of(System.getProperty("evade.shadershots.dir", "../evade-shaders-shots")).toAbsolutePath();
        Path src = packSource();
        if (src == null) throw new AssertionError("FAILED: shaders/evade-shaders not found from " + System.getProperty("user.dir"));
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
            c.setSeed("evadeshaders");
            c.setAllowCommands(true);
            c.setGenerateStructures(Boolean.getBoolean("evade.shadershots.places"));
        }).create()) {
            Files.createDirectories(out);
            installPack(ctx, src);
            new Filming(ctx, sp, out, src).run();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        // The test framework expects the game's own title screen at the end (as the main suite does).
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).setEnabled(false));
        ctx.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
    }

    private static final class Filming {
        final ClientGameTestContext ctx;
        final TestSingleplayerContext sp;
        final Path out;
        final Path src;
        final List<String> timings = new ArrayList<>();

        Filming(ClientGameTestContext ctx, TestSingleplayerContext sp, Path out, Path src) {
            this.ctx = ctx; this.sp = sp; this.out = out; this.src = src;
        }

        void cmd(String c) {
            try { sp.getServer().runCommand(c); } catch (Throwable t) { System.out.println("[shadershots] command failed: " + c + " (" + t.getMessage() + ")"); }
        }

        /** A flat grassy plains spot (same idea as Footage.spot, simpler). */
        BlockPos spot() {
            return sp.getServer().computeOnServer(server -> {
                var w = server.overworld();
                var found = w.findClosestBiome3d(b -> b.is(net.minecraft.world.level.biome.Biomes.PLAINS),
                        new BlockPos(0, 80, 0), 3000, 32, 64);
                BlockPos c = found != null ? found.getFirst() : new BlockPos(0, 80, 0);
                for (int dx = -3; dx <= 1; dx++) for (int dz = -2; dz <= 2; dz++) w.getChunk((c.getX() >> 4) + dx, (c.getZ() >> 4) + dz); // generate
                int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ());
                return new BlockPos(c.getX(), y, c.getZ());
            });
        }

        /** -Devade.shadershots.places=true: untouched land instead of the built scene. Finds each biome, a clear spot in it
         *  and the direction with the widest view. .only names the places to film. */
        List<Scene> places(List<String> only) {
            String ow = "minecraft:overworld", ne = "minecraft:the_nether";
            // name, dimension, biome, time, weather, blocks above the ground (below the surface when negative), pitch
            Object[][] all = {
                    {"desert", ow, "desert", "3000", "clear", 2, 6}, {"desertdusk", ow, "desert", "12700", "clear", 2, 2},
                    {"snow", ow, "snowy_plains", "2500", "clear", 3, 6}, {"snowfall", ow, "snowy_taiga", "6000", "rain", 3, 4},
                    {"beach", ow, "beach", "11600", "clear", 2, 6}, {"ocean", ow, "ocean", "4000", "clear", 5, 8},
                    {"underwater", ow, "warm_ocean", "5000", "clear", -5, 12}, {"underwaternight", ow, "warm_ocean", "18000", "clear", -5, 12},
                    {"jungle", ow, "jungle", "5000", "clear", 2, 0}, {"forest", ow, "forest", "1000", "clear", 2, 0},
                    {"cherry", ow, "cherry_grove", "4000", "clear", 4, 4}, {"badlands", ow, "badlands", "11800", "clear", 6, 6},
                    {"peaks", ow, "jagged_peaks", "2000", "clear", 4, 14}, {"swamp", ow, "swamp", "23200", "clear", 2, 4},
                    {"savannanight", ow, "savanna", "16000", "clear", 3, 0},
                    {"wastes", ne, "nether_wastes", "6000", "clear", 3, 6}, {"crimson", ne, "crimson_forest", "6000", "clear", 3, 4},
                    {"warped", ne, "warped_forest", "6000", "clear", 3, 4}, {"soulsand", ne, "soul_sand_valley", "6000", "clear", 3, 4},
                    {"basalt", ne, "basalt_deltas", "6000", "clear", 4, 4}};
            cmd("gamerule doDaylightCycle false");
            cmd("gamerule doWeatherCycle false");
            cmd("gamerule doMobSpawning false");
            cmd("gamemode spectator @p");
            List<Scene> scenes = new ArrayList<>();
            for (Object[] a : all) {
                if (!only.isEmpty() && !only.contains((String) a[0])) continue;
                boolean nether = a[1].equals(ne);
                int up = (Integer) a[5];
                float[] view = sp.getServer().computeOnServer(server -> {
                    var w = server.getLevel(nether ? net.minecraft.world.level.Level.NETHER : net.minecraft.world.level.Level.OVERWORLD);
                    var found = w.findClosestBiome3d(b -> b.unwrapKey().map(k -> k.identifier().getPath().equals(a[2])).orElse(false),
                            new BlockPos(0, 64, 0), 6000, 32, 64);
                    if (found == null) return null;
                    int cx = found.getFirst().getX(), cz = found.getFirst().getZ();
                    float[] best = null;
                    for (int gx = -2; gx <= 2; gx++) for (int gz = -2; gz <= 2; gz++) {
                        int x = cx + gx * 14, z = cz + gz * 14, y;
                        w.getChunk(x >> 4, z >> 4);
                        if (nether) {
                            y = -1;
                            for (int t = 33; t < 100 && y < 0; t++) {
                                boolean open = !w.getBlockState(new BlockPos(x, t, z)).isAir();
                                for (int k = 1; k <= up + 5 && open; k++) open = w.getBlockState(new BlockPos(x, t + k, z)).isAir();
                                if (open) y = t + up;
                            }
                            if (y < 0) continue;
                        } else {
                            y = w.getHeight(up < 0 ? Heightmap.Types.WORLD_SURFACE : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + up;
                        }
                        for (int dir = 0; dir < 16; dir++) {
                            double yaw = dir * 22.5, dx = -Math.sin(Math.toRadians(yaw)), dz = Math.cos(Math.toRadians(yaw));
                            int far = 0;
                            while (far < 64) {
                                var st = w.getBlockState(BlockPos.containing(x + 0.5 + dx * far, y + 1.6, z + 0.5 + dz * far));
                                if (!(st.isAir() || up < 0 && st.getFluidState().isSource())) break;
                                far += 2;
                            }
                            // 30 to 45 blocks makes the best picture: something to look at, not just the far fog.
                            float score = far > 45 ? 38 - (far - 45) * 0.3f : far;
                            if (best == null || score > best[4]) best = new float[]{x, y, z, (float) yaw, score};
                        }
                    }
                    if (best != null && up < 0) { // a patch of sea pickles ahead, so their light is in the picture on every version
                        double r = Math.toRadians(best[3]);
                        for (int i = 0; i < 6; i++) {
                            int x = (int) (best[0] - Math.sin(r) * (12 + i * 2)) + i % 3 * 2 - 2, z = (int) (best[2] + Math.cos(r) * (12 + i * 2)) + i % 2 * 3;
                            BlockPos at = new BlockPos(x, w.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z), z);
                            w.setBlock(at, net.minecraft.world.level.block.Blocks.SEA_PICKLE.defaultBlockState()
                                    .setValue(net.minecraft.world.level.block.SeaPickleBlock.PICKLES, 4), 2);
                        }
                    }
                    return best;
                });
                if (view == null) { System.out.println("[shadershots] no " + a[2] + " found"); continue; }
                System.out.println("[shadershots] " + a[0] + " at " + (int) view[0] + " " + (int) view[1] + " " + (int) view[2] + " facing " + view[3]);
                scenes.add(new Scene((String) a[0], (String) a[1], new BlockPos((int) view[0], (int) view[1], (int) view[2]), view[3], (Integer) a[6], (String) a[3], (String) a[4]));
            }
            return scenes;
        }

        List<Scene> build() {
            BlockPos p = spot();
            int x = p.getX(), y = p.getY(), z = p.getZ();
            System.out.println("[shadershots] scene at " + p);
            cmd("gamerule doDaylightCycle false");
            cmd("gamerule doWeatherCycle false");
            cmd("gamerule doMobSpawning false");
            cmd("gamemode spectator @p");
            // Level ground west of the player (the sun sets in the west), then a pond, trees, glass and lights.
            cmd(String.format("fill %d %d %d %d %d %d air", x - 40, y, z - 20, x + 4, y + 12, z + 20));
            cmd(String.format("fill %d %d %d %d %d %d grass_block", x - 40, y - 1, z - 20, x + 4, y - 1, z + 20));
            cmd(String.format("fill %d %d %d %d %d %d dirt", x - 40, y - 4, z - 20, x + 4, y - 2, z + 20));
            cmd(String.format("fill %d %d %d %d %d %d sand", x - 22, y - 5, z - 9, x - 5, y - 4, z + 9));
            cmd(String.format("fill %d %d %d %d %d %d water", x - 21, y - 3, z - 8, x - 6, y - 1, z + 8));
            for (int[] t : new int[][]{{-28, -8}, {-30, 4}, {-26, 12}, {-33, -14}, {-12, 14}, {-14, -14}})
                cmd(String.format("place feature minecraft:%s %d %d %d", (t[0] + t[1]) % 3 == 0 ? "birch" : "oak", x + t[0], y, z + t[1]));
            cmd(String.format("fill %d %d %d %d %d %d short_grass replace air", x - 4, y, z - 6, x + 2, y, z + 6));
            cmd(String.format("fill %d %d %d %d %d %d light_blue_stained_glass", x - 4, y, z + 7, x - 1, y + 3, z + 7));
            cmd(String.format("fill %d %d %d %d %d %d glass", x - 4, y, z - 7, x - 1, y + 3, z - 7));
            cmd(String.format("setblock %d %d %d lantern", x - 3, y, z - 3));
            cmd(String.format("setblock %d %d %d torch", x - 3, y, z + 3));
            cmd(String.format("setblock %d %d %d glowstone", x - 5, y, z + 5));
            cmd(String.format("setblock %d %d %d poppy", x - 2, y, z - 1));
            cmd(String.format("setblock %d %d %d dandelion", x - 2, y, z + 1));
            // A sealed cave 40 blocks down: sky light 0, lit only by a torch, a lantern and a little lava.
            int cy = y - 40;
            cmd(String.format("fill %d %d %d %d %d %d stone", x - 9, cy - 1, z - 9, x + 9, cy + 7, z + 9));
            cmd(String.format("fill %d %d %d %d %d %d air", x - 8, cy, z - 8, x + 8, cy + 6, z + 8));
            cmd(String.format("fill %d %d %d %d %d %d lava", x - 7, cy - 1, z - 7, x - 5, cy - 1, z - 5));
            cmd(String.format("setblock %d %d %d torch", x - 6, cy, z + 4));
            cmd(String.format("setblock %d %d %d lantern", x + 3, cy, z - 4));
            cmd(String.format("setblock %d %d %d iron_ore", x - 8, cy + 1, z));
            // A dark gallery 14 blocks under the cave: five lights of different colours in bays along the back wall
            // (soul lantern, redstone torch, amethyst, copper torch, sea lantern), for Coloured Light.
            int ly = cy - 14;
            cmd(String.format("fill %d %d %d %d %d %d stone", x - 9, ly - 1, z - 9, x + 9, ly + 6, z + 9));
            cmd(String.format("fill %d %d %d %d %d %d air", x - 8, ly, z - 8, x + 8, ly + 5, z + 8));
            for (int b = -8; b <= 8; b += 4) cmd(String.format("fill %d %d %d %d %d %d stone", x + b, ly, z + 4, x + b, ly + 3, z + 8));
            String[] lights = {"soul_lantern", "redstone_torch", "amethyst_cluster", "copper_torch"};
            for (int k = 0; k < lights.length; k++) cmd(String.format("setblock %d %d %d %s", x - 6 + k * 4, ly, z + 7, lights[k]));
            cmd(String.format("setblock %d %d %d sea_lantern", x + 9, ly + 2, z));
            // A plaza in the open sky: stone floor for puddles, and metal, polished stone, obsidian and quartz.
            int py = y + 38, px = x + 20; // near enough to be loaded
            cmd(String.format("fill %d %d %d %d %d %d stone_bricks", px - 14, py, z - 14, px + 8, py, z + 14));
            cmd(String.format("fill %d %d %d %d %d %d polished_andesite", px - 2, py, z - 14, px + 2, py, z + 14));
            cmd(String.format("fill %d %d %d %d %d %d dirt_path", px - 7, py, z - 14, px - 5, py, z + 14));
            String[] shiny = {"gold_block", "iron_block", "copper_block", "diamond_block", "obsidian", "quartz_block", "polished_blackstone", "emerald_block"};
            for (int k = 0; k < shiny.length; k++)
                cmd(String.format("fill %d %d %d %d %d %d %s", px - 13, py + 1, z - 12 + k * 3, px - 12, py + 2 + k % 3, z - 11 + k * 3, shiny[k]));
            cmd(String.format("setblock %d %d %d lantern", px - 9, py + 1, z - 5));
            cmd(String.format("setblock %d %d %d soul_lantern", px - 9, py + 1, z + 5));
            // A patch of snowy air high above it, for the northern lights.
            cmd(String.format("fillbiome %d %d %d %d %d %d snowy_plains", px - 4, py + 52, z - 8, px + 8, py + 68, z + 8));
            // The Nether: a carved hall over a lava lake; the End: a platform by the main island.
            cmd("execute in minecraft:the_nether run forceload add -16 -16 16 16");
            cmd("execute in minecraft:the_nether run fill -14 34 -14 14 56 14 air");
            cmd("execute in minecraft:the_nether run fill -14 33 -14 14 33 14 lava");
            cmd("execute in minecraft:the_nether run fill -2 33 -2 2 40 2 netherrack");
            cmd("execute in minecraft:the_nether run fill -6 56 -6 6 56 6 glowstone");
            cmd("execute in minecraft:the_end run forceload add 90 -10 110 10");
            cmd("execute in minecraft:the_end run fill 98 48 -2 102 48 2 obsidian");

            String ow = "minecraft:overworld";
            BlockPos eye = new BlockPos(x, y, z);
            return List.of(
                    new Scene("day", ow, eye, 90, 8, "6000", "clear"),
                    new Scene("sunset", ow, eye, 90, -2, "12300", "clear"),
                    new Scene("dusk", ow, eye, 90, -12, "12900", "clear"),
                    new Scene("plaza", ow, new BlockPos(px + 3, py + 1, z), 90, 9, "2500", "clear"),
                    new Scene("plazadusk", ow, new BlockPos(px + 3, py + 1, z), 90, 5, "12500", "clear"),
                    new Scene("plazarain", ow, new BlockPos(px + 3, py + 1, z), 90, 12, "5000", "thunder"),
                    new Scene("plazanight", ow, new BlockPos(px + 3, py + 1, z), 60, -15, "15500", "clear"),
                    new Scene("aurora", ow, new BlockPos(px + 3, py + 60, z), 60, -14, "17000", "clear"),
                    new Scene("moon", ow, new BlockPos(px + 3, py + 60, z + 40), -90, -32, "15200", "clear"),
                    new Scene("vista", ow, new BlockPos(x, y + 45, z), 60, 8, "2500", "clear"),
                    new Scene("goldenvista", ow, new BlockPos(x, y + 45, z), 110, 2, "12200", "clear"),
                    new Scene("night", ow, eye, 90, 8, "18000", "clear"),
                    new Scene("water", ow, new BlockPos(x - 4, y + 2, z - 4), 60, 28, "4000", "clear"),
                    new Scene("rain", ow, eye, 90, 8, "6000", "thunder"),
                    new Scene("cave", ow, new BlockPos(x + 6, cy, z + 6), 135, 10, "6000", "clear"),
                    new Scene("lights", ow, new BlockPos(x, ly + 1, z - 6), 0, 12, "6000", "clear"),
                    new Scene("nether", "minecraft:the_nether", new BlockPos(0, 41, 0), 45, 15, "6000", "clear"),
                    new Scene("end", "minecraft:the_end", new BlockPos(100, 49, 0), 90, -5, "6000", "clear"),
                    new Scene("endvista", "minecraft:the_end", new BlockPos(100, 82, 20), 75, 12, "6000", "clear"));
        }

        String lastDimension = "";
        boolean freshPipeline = true;

        void go(Scene s) {
            cmd("weather " + s.weather());
            // Straight to full rain or a clear sky, instead of the slow change the game makes.
            float wet = s.weather().equals("clear") ? 0f : 1f;
            sp.getServer().runOnServer(server -> { for (var l : server.getAllLevels()) { l.setRainLevel(wet); l.setThunderLevel(s.weather().equals("thunder") ? 1f : 0f); } });
            ctx.runOnClient(c -> { if (c.level != null) { c.level.setRainLevel(wet); c.level.setThunderLevel(s.weather().equals("thunder") ? 1f : 0f); } });
            cmd("time set " + s.time());
            cmd(String.format(Locale.ROOT, "execute in %s run tp @p %d.5 %d %d.5 %.1f %.1f", s.dimension(),
                    s.pos().getX(), s.pos().getY(), s.pos().getZ(), s.yaw(), s.pitch()));
            // waitForChunksRender doesn't settle with a shader pack on the software renderer here, and Sodium only
            // uploads a few chunk meshes per (slow) frame, so wait until the picture stops changing instead.
            boolean rebuild = freshPipeline || !s.dimension().equals(lastDimension);
            lastDimension = s.dimension();
            freshPipeline = false;
            ctx.waitTicks(rebuild ? 60 : 20);
            try { sp.getClientWorld().waitForChunksRender(false, rebuild ? 600 : 100); }
            catch (AssertionError e) { System.out.println("[shadershots] " + s.name() + ": chunk builds still pending"); }
            waitStable(s);
            // The ground gets wet and puddles fill over about 20 real seconds.
            if (!s.weather().equals("clear")) for (long end = System.nanoTime() + 22_000_000_000L; System.nanoTime() < end; ) ctx.waitTicks(5);
        }

        /** Waits (a few seconds) until two screenshots 20 frames apart barely differ in their lower half (clouds drift): chunks are built. */
        void waitStable(Scene s) {
            String scene = s.name();
            int[] prev = null;
            int tries = s.weather().equals("clear") ? 6 : 2; // rain never holds still, and clouds drift
            for (int i = 0; i < tries; i++) {
                ctx.waitTicks(20);
                Path p = ctx.takeScreenshot("shadershot-probe");
                int[] cur = thumb(p);
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                if (prev != null && cur != null) {
                    // A chunk appearing changes a few cells a lot; waves, rain and clouds change many cells a little.
                    int changed = 0;
                    for (int k = 32 * 9; k < cur.length; k++) if (Math.abs(cur[k] - prev[k]) > 14) changed++;
                    if (changed <= 3) { System.out.println("[shadershots] " + scene + " stable after " + (i + 1) * 20 + " frames"); return; }
                }
                prev = cur;
            }
            System.out.println("[shadershots] " + scene + " still changing; shooting anyway");
        }

        /** 32x18 grey thumbnail of a screenshot (block averages), for change detection. */
        static int[] thumb(Path png) {
            try {
                BufferedImage img = ImageIO.read(png.toFile());
                int[] out = new int[32 * 18];
                for (int ty = 0; ty < 18; ty++) for (int tx = 0; tx < 32; tx++) {
                    long sum = 0; int n = 0;
                    for (int y = ty * img.getHeight() / 18; y < (ty + 1) * img.getHeight() / 18; y += 2)
                        for (int x = tx * img.getWidth() / 32; x < (tx + 1) * img.getWidth() / 32; x += 2) {
                            int rgb = img.getRGB(x, y);
                            sum += ((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255); n += 3;
                        }
                    out[ty * 32 + tx] = (int) (sum / Math.max(n, 1));
                }
                return out;
            } catch (IOException e) {
                return null;
            }
        }

        /** Milliseconds per client frame (one tick renders one frame in the gametest loop), averaged. */
        double frameMs() {
            ctx.waitTicks(20);
            long t0 = System.nanoTime();
            ctx.waitTicks(60);
            return (System.nanoTime() - t0) / 60 / 1e6;
        }

        void shoot(String config, List<Scene> scenes, boolean time) throws IOException {
            for (Scene s : scenes) {
                go(s);
                if (time && s.name().equals("day")) {
                    double ms = frameMs();
                    timings.add(String.format(Locale.ROOT, "%-28s %8.1f ms/frame", config, ms));
                    System.out.println("[shadershots] " + config + " day: " + ms + " ms/frame");
                }
                Path shot = ctx.takeScreenshot("shadershot-" + config + "-" + s.name());
                Files.copy(shot, out.resolve(config + "-" + s.name() + ".png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            Files.write(out.resolve("timings.txt"), timings);
        }

        /** "LOW+CLOUD_MODE=2+!TAA": a profile with a few options changed (for tracking down a problem). */
        static Properties options(Map<String, Properties> profiles, String wanted) {
            String[] parts = wanted.split("\\+");
            Properties opts = new Properties();
            opts.putAll(profiles.get(parts[0]));
            for (int i = 1; i < parts.length; i++) {
                if (parts[i].startsWith("!")) opts.setProperty(parts[i].substring(1), "false");
                else if (parts[i].contains("=")) opts.setProperty(parts[i].split("=")[0], parts[i].split("=")[1]);
                else opts.setProperty(parts[i], "true");
            }
            return opts;
        }

        void run() throws IOException {
            // -Devade.shadershots.size=1920x1080: shoot at that window size (the website's hero picture), not the test default
            String size = System.getProperty("evade.shadershots.size", "");
            if (size.matches("\\d+x\\d+")) {
                String[] wh = size.split("x");
                ctx.getInput().resizeWindow(Integer.parseInt(wh[0]), Integer.parseInt(wh[1]));
                ctx.waitTicks(5);
            }
            ctx.runOnClient(c -> {
                GameUi.setHudHidden(true);
                c.options.renderDistance().set(Integer.getInteger("evade.shadershots.distance", 6));
                c.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED); // or it drops to 10 FPS after a while
            });
            String only = System.getProperty("evade.shadershots.only", "");
            List<Scene> scenes = Boolean.getBoolean("evade.shadershots.places") ? places(only.isEmpty() ? List.of() : List.of(only.split(","))) : build();
            List<Scene> chosen = only.isEmpty() ? scenes : scenes.stream().filter(s -> List.of(only.split(",")).contains(s.name())).toList();
            String profilesWanted = System.getProperty("evade.shadershots.profiles", "OFF,POTATO,LOW,MEDIUM,HIGH,ULTRA");
            Map<String, Properties> profiles = profiles(src);
            String against = System.getProperty("evade.shadershots.against", "");
            if (!against.isEmpty() && Integer.getInteger("evade.shadershots.bench", 0) == 0) {
                Path old = Path.of(against);
                installPack(ctx, old, "Evade Shaders (before).zip");
                Map<String, Properties> oldProfiles = profiles(old);
                for (String prof : profilesWanted.split(",")) for (int round = 0; round < Integer.getInteger("evade.shadershots.rounds", 1); round++) {
                    for (boolean before : new boolean[]{true, false}) {
                        String err = prof.equals("OFF") ? apply(ctx, null, null) : apply(ctx, before ? "Evade Shaders (before).zip" : PACK_FILE,
                                options(before ? oldProfiles : profiles, prof));
                        freshPipeline = true;
                        System.out.println("[shadershots] " + (before ? "before " : "after ") + prof + " " + err);
                        shoot((before ? "BEFORE-" : "AFTER-") + prof, chosen, true);
                    }
                }
                apply(ctx, null, null);
                return;
            }
            // -Devade.shadershots.bench=N: no pictures; times the listed setups in turn, N times round, in the day scene.
            // A setup is a profile with changes ("HIGH+!TAA"); "OLD:HIGH" is the pack from .against, "@/a/pack:HIGH" any other copy. The middle value counts.
            int bench = Integer.getInteger("evade.shadershots.bench", 0);
            if (bench > 0) {
                Map<String, List<Double>> all = new LinkedHashMap<>();
                Map<String, Map<String, Properties>> others = new LinkedHashMap<>(); // the zip of each other pack, and its profiles
                go(chosen.getFirst());
                for (int round = 0; round < bench; round++) for (String setup : profilesWanted.split(",")) {
                    // "OLD:HIGH", or "@/path/of/a/pack:HIGH" for any other copy
                    int colon = setup.lastIndexOf(':');
                    String from = colon < 0 ? "" : setup.startsWith("@") ? setup.substring(1, colon) : against;
                    String zip = from.isEmpty() ? PACK_FILE : "Evade Shaders (" + Path.of(from).getFileName() + ").zip";
                    if (!from.isEmpty() && !others.containsKey(zip)) {
                        installPack(ctx, Path.of(from), zip);
                        others.put(zip, profiles(Path.of(from)));
                    }
                    apply(ctx, zip, options(from.isEmpty() ? profiles : others.get(zip), setup.substring(colon + 1)));
                    ctx.waitTicks(50);
                    all.computeIfAbsent(setup, k -> new ArrayList<>()).add(frameMs());
                    System.out.println("[shadershots] bench " + round + " " + setup + " " + all.get(setup).getLast());
                }
                all.forEach((k, v) -> {
                    v.sort(null);
                    timings.add(String.format(Locale.ROOT, "%-40s %7.1f ms/frame (lowest %.1f, highest %.1f)", k, v.get(v.size() / 2), v.getFirst(), v.getLast()));
                    System.out.println("[shadershots] " + timings.getLast());
                });
                apply(ctx, null, null);
                Files.write(out.resolve("timings.txt"), timings);
                return;
            }
            for (String prof : profilesWanted.split(",")) {
                String err;
                if (prof.equals("OFF")) err = apply(ctx, null, null);
                else {
                    Properties opts = options(profiles, prof);
                    err = apply(ctx, PACK_FILE, opts);
                }
                freshPipeline = true;
                System.out.println("[shadershots] profile " + prof + (err.isEmpty() || err.equals("Shaders off") ? "" : " ERROR " + err));
                if (!err.isEmpty() && !prof.equals("OFF")) timings.add(prof + " failed to load: " + err);
                shoot(prof, chosen, true);
            }
            for (String other : System.getProperty("evade.shadershots.compare", "").split(",")) {
                if (other.isBlank()) continue;
                Path dir = ctx.computeOnClient(c -> ShaderSwitch.packsDir());
                Path from = Path.of(other);
                Files.copy(from, dir.resolve(from.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                String err = apply(ctx, from.getFileName().toString(), null);
                freshPipeline = true;
                String label = from.getFileName().toString().replaceAll("[^A-Za-z0-9]+", "_");
                System.out.println("[shadershots] compare " + label + " " + err);
                shoot(label, chosen.stream().filter(s -> s.name().equals("day") || s.name().equals("sunset")
                        || s.name().equals("water")).toList(), true);
            }
            apply(ctx, null, null);
            ctx.runOnClient(c -> GameUi.setHudHidden(false));
            Files.write(out.resolve("timings.txt"), timings);
        }
    }
}
