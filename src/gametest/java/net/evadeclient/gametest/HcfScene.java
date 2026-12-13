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
 * The website's Evade Network (HCF) picture: the red and black HCF spawn (from its .schem, converted to fill rows by
 * scripts/schem-to-fills.py) with a team fight on the road outside the south gate, at sunset with Evade Shaders.
 * <p>
 * Run: {@code JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Devade.hcfshots=true -Devade.hcfshots.dir=$PWD/build/hcf
 * -Devade.hcfshots.blocks=$PWD/build/hcf-spawn.fills -Devade.hcfshots.size=2688x1512" xvfb-run -a -s "-screen 0 2688x1512x24"
 * ./gradlew runClientGameTest -q}. Options: .profile (HIGH), .time (12350).
 */
final class HcfScene {
    private HcfScene() {}

    static void run(ClientGameTestContext ctx) {
        Path out = Path.of(System.getProperty("evade.hcfshots.dir", "../hcf-shots")).toAbsolutePath();
        String size = System.getProperty("evade.hcfshots.size", "1920x1080");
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
            opts.putAll(EvadeShadersTest.profiles(src).get(System.getProperty("evade.hcfshots.profile", "HIGH")));
            String err = EvadeShadersTest.apply(ctx, EvadeShadersTest.PACK_FILE, opts);
            System.out.println("[hcfshots] shaders " + (err.isEmpty() ? "on" : "ERROR " + err));

            BlockPos p = sp.getServer().computeOnServer(server -> {
                var w = server.overworld();
                var f = w.findClosestBiome3d(b -> b.is(Biomes.PLAINS), new BlockPos(0, 80, 0), 3000, 32, 64);
                BlockPos c = f != null ? f.getFirst() : new BlockPos(0, 80, 0);
                for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) w.getChunk((c.getX() >> 4) + dx, (c.getZ() >> 4) + dz);
                return new BlockPos(c.getX(), w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()), c.getZ());
            });
            int x = p.getX(), y = p.getY(), z = p.getZ();
            System.out.println("[hcfshots] scene at " + p);
            cmd(sp, "gamerule advance_time false");
            cmd(sp, "gamerule advance_weather false");
            cmd(sp, "gamerule spawn_mobs false");
            cmd(sp, "weather clear");
            cmd(sp, "gamemode creative @p");
            cmd(sp, "time set " + System.getProperty("evade.hcfshots.time", "12350"));
            // Keep every chunk of the scene loaded: /fill silently skips unloaded chunks (the camera ended up inside a hill)
            cmd(sp, String.format(Locale.ROOT, "forceload add %d %d %d %d", x - 100, z - 100, x + 100, z + 150));
            ctx.waitTicks(100);
            // Level warzone around the spawn: grass, a gravel road south from the gate
            fill(sp, x - 90, y, z - 90, x + 90, y + 45, z + 140, "air");
            fill(sp, x - 90, y - 1, z - 90, x + 90, y - 1, z + 140, "grass_block");
            fill(sp, x - 90, y - 4, z - 90, x + 90, y - 2, z + 140, "dirt");
            fill(sp, x - 4, y - 1, z + 50, x + 4, y - 1, z + 140, "polished_blackstone_bricks");
            fill(sp, x - 4, y - 1, z + 50, x - 4, y - 1, z + 140, "red_nether_bricks");
            fill(sp, x + 4, y - 1, z + 50, x + 4, y - 1, z + 140, "red_nether_bricks");
            // The HCF spawn (scripts/schem-to-fills.py output: "x y z x2 block" rows, origin = schematic corner)
            String blocks = System.getProperty("evade.hcfshots.blocks", "");
            if (!blocks.isEmpty()) {
                int ox = x - 50, oy = y - 1 - 3, oz = z - 50; // schematic floor row 4 sits on the ground (y-1 is the grass)
                for (String line : Files.readAllLines(Path.of(blocks))) {
                    String[] t = line.split(" ", 5);
                    int a = Integer.parseInt(t[0]), b = Integer.parseInt(t[1]), c = Integer.parseInt(t[2]), a2 = Integer.parseInt(t[3]);
                    cmd(sp, String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", ox + a, oy + b, oz + c, ox + a2, oy + b, oz + c, t[4]));
                }
                System.out.println("[hcfshots] spawn pasted");
            }
            // A 5v5-style fight on the road outside the south gate: diamond, a Bard in gold, an Archer in red leather
            int fz = z + 64;
            mannequin(sp, x - 3, y, fz, 200f, "diamond", "diamond_sword", 0);
            mannequin(sp, x + 1, y, fz - 2, 160f, "golden", "blaze_powder", 0);
            mannequin(sp, x + 4, y, fz + 1, 150f, "diamond", "diamond_sword", 0);
            mannequin(sp, x - 1, y, fz - 9, 10f, "diamond", "diamond_sword", 0);
            mannequin(sp, x + 3, y, fz - 11, -20f, "leather", "bow", 0xB01020);
            mannequin(sp, x - 5, y, fz - 12, 30f, "diamond", "splash_potion", 0);
            set(sp, x - 7, y, fz - 3, "lantern");
            set(sp, x + 7, y, fz - 3, "lantern");
            // Camera: south of the fight, looking north at the gate, the walls and the obelisk
            cmd(sp, String.format(Locale.ROOT, "tp @p %d.5 %d %d.5 %.1f %.1f", x + 2, y + 3, z + 75, 172f, 0f));
            sp.getServer().runOnServer(server -> {
                for (var pl : server.getPlayerList().getPlayers()) { pl.getAbilities().flying = true; pl.onUpdateAbilities(); }
            });
            ctx.waitTicks(60);
            settle(sp);
            ctx.waitTicks(200);
            settle(sp);
            cmd(sp, "kill @e[type=!player,type=!mannequin]"); // no stray sheep or chickens in the shot
            cmd(sp, "kill @e[type=item]"); // or what they dropped
            ctx.runOnClient(c -> c.getToastManager().clear());
            cmd(sp, String.format(Locale.ROOT, "particle instant_effect %d %d %d 1.2 0.6 1.2 0.4 80 force", x - 1, y + 1, fz - 5));
            cmd(sp, String.format(Locale.ROOT, "particle crit %d %d %d 0.8 0.8 0.8 0.3 40 force", x, y + 1, fz - 4));
            ctx.waitTicks(2);
            shot(ctx, out, "hcf-gate");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        EvadeClient.LOG.info("[hcfshots] done, stopping");
        Runtime.getRuntime().halt(0);
    }

    /** /fill in slabs along x small enough for the 32768-block limit (the command refuses more than 32768 blocks at once). */
    /** A player-shaped mannequin in a full armour set ("diamond", "golden", "leather" dyed {@code dye}) holding an item. */
    private static void mannequin(TestSingleplayerContext sp, int x, int y, int z, float yaw, String set, String hand, int dye) {
        String comp = set.equals("leather") ? ",components:{\"minecraft:dyed_color\":" + dye + "}" : ",components:{\"minecraft:enchantment_glint_override\":true}";
        StringBuilder eq = new StringBuilder();
        String[][] slots = {{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}};
        for (String[] s : slots) eq.append(s[0]).append(":{id:\"minecraft:").append(set).append('_').append(s[1]).append("\",count:1").append(comp).append("},");
        eq.append("mainhand:{id:\"minecraft:").append(hand).append("\",count:1}");
        cmd(sp, String.format(Locale.ROOT, "summon mannequin %d.5 %d %d.5 {Rotation:[%.1ff,0f],hide_description:1b,equipment:{%s}}", x, y, z, yaw, eq));
    }

    private static void fill(TestSingleplayerContext sp, int x1, int y1, int z1, int x2, int y2, int z2, String b) {
        int step = Math.max(1, 32768 / ((Math.abs(y2 - y1) + 1) * (Math.abs(z2 - z1) + 1)));
        for (int a = Math.min(x1, x2); a <= Math.max(x1, x2); a += step)
            cmd(sp, String.format(Locale.ROOT, "fill %d %d %d %d %d %d %s", a, y1, z1, Math.min(a + step - 1, Math.max(x1, x2)), y2, z2, b));
    }

    private static void set(TestSingleplayerContext sp, int x, int y, int z, String b) {
        cmd(sp, String.format(Locale.ROOT, "setblock %d %d %d %s", x, y, z, b));
    }

    private static void settle(TestSingleplayerContext sp) {
        try { sp.getClientWorld().waitForChunksRender(); }
        catch (Throwable t) { System.out.println("[hcfshots] chunks still building: " + t.getMessage()); }
    }

    private static void cmd(TestSingleplayerContext sp, String c) {
        try { sp.getServer().runCommand(c); } catch (Throwable t) { System.out.println("[hcfshots] command failed: " + c + " (" + t.getMessage() + ")"); }
    }

    private static void shot(ClientGameTestContext ctx, Path out, String name) {
        Path p = ctx.takeScreenshot("hcf-" + name);
        try { Files.copy(p, out.resolve(name + ".png"), StandardCopyOption.REPLACE_EXISTING); }
        catch (Exception e) { System.out.println("[hcfshots] copy failed: " + e); }
        System.out.println("[hcfshots] shot " + name);
    }
}
