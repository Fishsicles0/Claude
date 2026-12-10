package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.util.GameUi;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Properties;

/**
 * The website's Evade Network picture: a wither and cannon raiding scene (obsidian test wall with a blast hole, a TNT
 * cannon of dispensers, lit TNT in the air, a wither over the wall) at dusk with Evade Shaders.
 * <p>
 * Run: {@code JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Devade.raidshots=true -Devade.raidshots.dir=$PWD/build/raid"
 * xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest -q}. Options: .profile (HIGH), .time (12900),
 * .size (1920x1080).
 */
final class RaidScene {
    private RaidScene() {}

    static void run(ClientGameTestContext ctx) {
        Path out = Path.of(System.getProperty("evade.raidshots.dir", "../raid-shots")).toAbsolutePath();
        String size = System.getProperty("evade.raidshots.size", "1920x1080");
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
            c.setSeed("evadenetwork");
            c.setAllowCommands(true);
            c.setGenerateStructures(false);
        }).create()) {
            Files.createDirectories(out);
            String[] wh = size.split("x");
            ctx.getInput().resizeWindow(Integer.parseInt(wh[0]), Integer.parseInt(wh[1]));
            ctx.runOnClient(c -> {
                c.options.renderDistance().set(8);
                c.options.fov().set(75);
                c.resizeDisplay();
                GameUi.setHudHidden(true);
            });
            Path src = EvadeShadersTest.packSource();
            if (src == null) throw new AssertionError("shaders/evade-shaders not found");
            EvadeShadersTest.installPack(ctx, src);
            Properties opts = new Properties();
            opts.putAll(EvadeShadersTest.profiles(src).get(System.getProperty("evade.raidshots.profile", "HIGH")));
            String err = EvadeShadersTest.apply(ctx, EvadeShadersTest.PACK_FILE, opts);
            System.out.println("[raidshots] shaders " + (err.isEmpty() ? "on" : "ERROR " + err));

            BlockPos p = sp.getServer().computeOnServer(server -> {
                var w = server.overworld();
                var f = w.findClosestBiome3d(b -> b.is(Biomes.PLAINS), new BlockPos(0, 80, 0), 3000, 32, 64);
                BlockPos c = f != null ? f.getFirst() : new BlockPos(0, 80, 0);
                for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) w.getChunk((c.getX() >> 4) + dx, (c.getZ() >> 4) + dz);
                return new BlockPos(c.getX(), w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()), c.getZ());
            });
            int x = p.getX(), y = p.getY(), z = p.getZ();
            System.out.println("[raidshots] scene at " + p);
            cmd(sp, "gamerule advance_time false");
            cmd(sp, "gamerule advance_weather false");
            cmd(sp, "gamerule spawn_mobs false");
            cmd(sp, "gamerule tnt_explodes false");
            cmd(sp, "difficulty normal");
            cmd(sp, "weather clear");
            cmd(sp, "gamemode creative @p");
            cmd(sp, "time set " + System.getProperty("evade.raidshots.time", "12450"));
            // A flat plot (the server's 800x800 plots are flat) running west, the wall 34 blocks out.
            fill(sp, x - 70, y, z - 40, x + 12, y + 40, z + 40, "air");
            fill(sp, x - 70, y - 1, z - 40, x + 12, y - 1, z + 40, "grass_block");
            fill(sp, x - 70, y - 4, z - 40, x + 12, y - 2, z + 40, "dirt");
            // Plot border path (the server's border block) along the right side
            fill(sp, x - 70, y - 1, z + 13, x + 12, y - 1, z + 13, "smooth_stone");
            // Raid wall: 3 thick obsidian with a water layer front, 28 wide, 18 high, a blast hole half way through
            int wx = x - 22;
            fill(sp, wx - 2, y, z - 14, wx, y + 17, z + 14, "obsidian");
            fill(sp, wx - 3, y, z - 14, wx - 3, y + 17, z + 14, "crying_obsidian");
            fill(sp, wx + 1, y, z - 14, wx + 1, y + 1, z + 14, "glass");
            // blast hole (rough sphere)
            int hy = y + 6, hz = z - 2;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -3; dy <= 3; dy++) for (int dz = -3; dz <= 3; dz++)
                if (dy * dy + dz * dz + (dx + 1) * (dx + 1) * 3 <= 10 + (dx == 1 ? 3 : 0)) set(sp, wx + dx, hy + dy, hz + dz, "air");
            // rubble at the foot of the wall
            for (int[] r : new int[][]{{3, -4}, {4, -1}, {2, 1}, {5, -3}, {3, 2}, {6, 0}, {2, -6}})
                set(sp, wx + r[0], y, z + r[1], r[0] % 2 == 0 ? "obsidian" : "crying_obsidian");
            for (int[] r : new int[][]{{3, -4}, {5, -3}, {6, 0}})
                set(sp, wx + r[0], y + 1, z + r[1], "fire");
            set(sp, wx + 4, y, z - 1, "campfire");
            set(sp, wx + 3, y + 5, hz, "air");
            // lantern posts lighting the wall face
            for (int lz = -12; lz <= 12; lz += 6) {
                set(sp, wx + 3, y, z + lz, "dark_oak_fence");
                set(sp, wx + 3, y + 1, z + lz, "dark_oak_fence");
                set(sp, wx + 3, y + 2, z + lz, "lantern");
            }
            // The cannon: a row of dispensers firing west, redstone behind, TNT stacked beside
            int cx = x - 6;
            for (int i = 0; i < 5; i++) {
                set(sp, cx, y, z - 6 + i, "dispenser[facing=west]");
                set(sp, cx + 1, y, z - 6 + i, "redstone_wire");
            }
            set(sp, cx + 2, y, z - 4, "lever[face=floor,facing=west]");
            fill(sp, cx - 1, y - 1, z - 7, cx + 2, y - 1, z - 1, "polished_blackstone");
            for (int[] t : new int[][]{{-2, 2}, {-2, 3}, {-1, 3}, {-2, 2, 1}})
                set(sp, cx + t[0], y + (t.length > 2 ? 1 : 0), z + t[1], "tnt");
            set(sp, cx + 1, y, z + 2, "redstone_torch");
            set(sp, cx - 1, y, z + 5, "lantern");
            set(sp, cx + 3, y, z - 9, "lantern");
            set(sp, wx + 3, y, z + 9, "lantern");
            // Lit TNT in flight from the cannon to the wall (fuse long, no gravity, frozen mid-arc)
            for (int i = 0; i < 6; i++) {
                double t = (i + 0.6) / 6.5;
                double tx = cx - 1 - t * (cx - 1 - (wx + 2)), ty = y + 1.2 + Math.sin(t * Math.PI) * 9 + t * 3, tz = z - 4 + t * (hz + 4 - z) + (i % 2) * 0.8;
                cmd(sp, String.format(Locale.ROOT, "summon tnt %.2f %.2f %.2f {fuse:30000s,NoGravity:1b,Motion:[0.0,0.0,0.0]}", tx, ty, tz));
            }
            // The wither over the wall, facing the camera
            cmd(sp, String.format(Locale.ROOT, "summon wither %d.5 %d %d.5 {NoAI:1b,NoGravity:1b,Rotation:[-90f,0f],PersistenceRequired:1b}", wx + 6, y + 13, z + 7));
            // Camera: behind and above the cannon, looking west at the wall
            cmd(sp, String.format(Locale.ROOT, "tp @p %d.5 %d %d.5 %.1f %.1f", x + 2, y + 4, z + 4, 80f, -4f));
            sp.getServer().runOnServer(server -> {
                for (var pl : server.getPlayerList().getPlayers()) { pl.getAbilities().flying = true; pl.onUpdateAbilities(); }
            });
            ctx.waitTicks(60);
            settle(sp);
            ctx.waitTicks(200);
            settle(sp);
            ctx.runOnClient(c -> c.getToastManager().clear());
            // explosion bursts at the hole, then the shot while they're still up
            cmd(sp, String.format(Locale.ROOT, "particle explosion_emitter %d %d %d 0 0 0 0 1 force", wx + 2, hy, hz));
            cmd(sp, String.format(Locale.ROOT, "particle large_smoke %d %d %d 1.5 2 2 0.02 120 force", wx + 2, hy, hz));
            cmd(sp, String.format(Locale.ROOT, "particle flame %d %d %d 1 1.5 1.5 0.02 60 force", wx + 2, hy, hz));
            ctx.waitTicks(2);
            shot(ctx, out, "raid-wide-burst");
            ctx.waitTicks(40);
            shot(ctx, out, "raid-wide");
            // A lower, closer view up at the wither
            cmd(sp, String.format(Locale.ROOT, "tp @p %d.5 %d %d.5 %.1f %.1f", wx + 14, y + 2, z + 12, 55f, -16f));
            ctx.waitTicks(120);
            settle(sp);
            shot(ctx, out, "raid-low");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        EvadeClient.LOG.info("[raidshots] done, stopping");
        Runtime.getRuntime().halt(0);
    }

    /** /fill in slabs of at most 8 blocks along x (the command refuses more than 32768 blocks at once). */
    private static void fill(TestSingleplayerContext sp, int x1, int y1, int z1, int x2, int y2, int z2, String b) {
        for (int a = Math.min(x1, x2); a <= Math.max(x1, x2); a += 8)
            cmd(sp, String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", a, y1, z1, Math.min(a + 7, Math.max(x1, x2)), y2, z2, b));
    }

    private static void set(TestSingleplayerContext sp, int x, int y, int z, String b) {
        cmd(sp, String.format(Locale.ROOT, "setblock %d %d %d %s", x, y, z, b));
    }

    private static void settle(TestSingleplayerContext sp) {
        try { sp.getClientWorld().waitForChunksRender(); }
        catch (Throwable t) { System.out.println("[raidshots] chunks still building: " + t.getMessage()); }
    }

    private static void cmd(TestSingleplayerContext sp, String c) {
        try { sp.getServer().runCommand(c); } catch (Throwable t) { System.out.println("[raidshots] command failed: " + c + " (" + t.getMessage() + ")"); }
    }

    private static void shot(ClientGameTestContext ctx, Path out, String name) {
        Path p = ctx.takeScreenshot("raid-" + name);
        try { Files.copy(p, out.resolve(name + ".png"), StandardCopyOption.REPLACE_EXISTING); }
        catch (Exception e) { System.out.println("[raidshots] copy failed: " + e); }
        System.out.println("[raidshots] shot " + name);
    }
}
