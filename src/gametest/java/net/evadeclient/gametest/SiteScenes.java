package net.evadeclient.gametest;

import net.evadeclient.util.GameUi;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.module.Module;
import net.evadeclient.setting.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Real Minecraft scenes for the website's feature rows: a few good-looking spots in a normal world, each shot four
 * ways at 1920x1080 (GUI scale 2): clean (no HUD), with the HUD, with the menu open in Cards view, and with the
 * emote wheel open, plus the HUD editor. scripts/build-site-scenes.py turns the picked ones into site/assets/scene-*.webp.
 * <p>
 * Run: {@code JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Devade.sitescenes=true" xvfb-run -a -s "-screen 0 1920x1080x24"
 * ./gradlew runClientGameTest -q}. Shots are copied to {@code -Devade.sitescenes.dir} (default ../site-scenes).
 */
final class SiteScenes {
    private record Spot(String name, ResourceKey<Biome> biome, float yaw, float pitch, String time) {}

    private static final Spot[] SPOTS = {
            new Spot("cherry", Biomes.CHERRY_GROVE, 135f, 18f, "1500"),
            new Spot("taiga", Biomes.TAIGA, 30f, 6f, "1000"),
            new Spot("forest", Biomes.BIRCH_FOREST, 60f, 16f, "2500"),
            new Spot("meadow", Biomes.MEADOW, 200f, 14f, "1200"),
            new Spot("peaks", Biomes.STONY_PEAKS, 300f, 14f, "11600"),
            new Spot("savanna", Biomes.SAVANNA, 250f, 12f, "11400"),
    };

    static void run(ClientGameTestContext ctx) {
        Path out = Path.of(System.getProperty("evade.sitescenes.dir", "../site-scenes")).toAbsolutePath();
        String only = System.getProperty("evade.sitescenes.only", "");
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
            c.setSeed("evadesite");
            c.setAllowCommands(true);
        }).create()) {
            Files.createDirectories(out);
            ctx.getInput().resizeWindow(1920, 1080);
            // -Devade.sitescenes.gui=3: a bigger GUI scale, so the menu cards and emote wheel read at phone size on the site.
            int gui = Integer.getInteger("evade.sitescenes.gui", 2);
            ctx.runOnClient(c -> {
                c.options.guiScale().set(gui);
                c.options.renderDistance().set(10);
                c.options.fov().set(80);
                c.resizeDisplay();
            });
            cmd(sp, "gamerule advance_time false");
            cmd(sp, "gamerule advance_weather false");
            cmd(sp, "gamerule spawn_mobs false");
            cmd(sp, "weather clear");
            cmd(sp, "gamemode creative @p");
            for (String[] a : new String[][]{{"head", "diamond_helmet"}, {"chest", "diamond_chestplate"}, {"legs", "diamond_leggings"}, {"feet", "diamond_boots"}})
                cmd(sp, "item replace entity @p armor." + a[0] + " with " + a[1]);
            cmd(sp, "item replace entity @p hotbar.0 with diamond_sword");
            cmd(sp, "item replace entity @p hotbar.1 with ender_pearl 16");
            cmd(sp, "item replace entity @p hotbar.2 with golden_apple 12");
            cmd(sp, "item replace entity @p hotbar.3 with oak_planks 64");
            cmd(sp, "item replace entity @p hotbar.8 with cooked_beef 32");
            cmd(sp, "effect give @p speed infinite 1 true");
            cmd(sp, "effect give @p strength infinite 0 true");
            hud(ctx);
            // -Devade.sitescenes.shaders=HIGH: Evade Shaders on that profile (the website's lit, graded look).
            String shaders = System.getProperty("evade.sitescenes.shaders", "");
            if (!shaders.isEmpty()) {
                Path src = EvadeShadersTest.packSource();
                if (src == null) throw new AssertionError("shaders/evade-shaders not found");
                EvadeShadersTest.installPack(ctx, src);
                java.util.Properties opts = new java.util.Properties();
                opts.putAll(EvadeShadersTest.profiles(src).get(shaders));
                String err = EvadeShadersTest.apply(ctx, EvadeShadersTest.PACK_FILE, opts);
                System.out.println("[sitescenes] shaders " + shaders + (err.isEmpty() ? "" : " ERROR " + err));
            }
            // -Devade.sitescenes.time=12300 / .yaw=95: one time of day (and view direction) for every spot.
            String timeAll = System.getProperty("evade.sitescenes.time", "");
            String yawAll = System.getProperty("evade.sitescenes.yaw", "");
            for (Spot s : SPOTS) {
                if (!only.isEmpty() && !only.contains(s.name())) continue;
                BlockPos p = find(sp, s.biome());
                if (p == null) { System.out.println("[sitescenes] no " + s.name() + " biome found"); continue; }
                System.out.println("[sitescenes] " + s.name() + " at " + p);
                cmd(sp, "time set " + (timeAll.isEmpty() ? s.time() : timeAll));
                float yaw = yawAll.isEmpty() ? s.yaw() : Float.parseFloat(yawAll);
                cmd(sp, String.format(java.util.Locale.ROOT, "tp @p %d.5 %d %d.5 %.1f %.1f", p.getX(), p.getY(), p.getZ(), yaw, s.pitch()));
                sp.getServer().runOnServer(server -> {
                    for (var pl : server.getPlayerList().getPlayers()) { pl.getAbilities().flying = true; pl.onUpdateAbilities(); }
                });
                ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(5));
                ctx.waitTicks(60);
                settle(sp); // software rendering is slow: give the far chunks time, without failing the run
                ctx.waitTicks(300);
                settle(sp);
                ctx.runOnClient(c -> c.getToastManager().clear());
                ctx.runOnClient(c -> GameUi.setHudHidden(true));
                ctx.waitTicks(4);
                shot(ctx, out, s.name() + "-clean");
                // Third person from behind, armour and all (the website's replay picture).
                ctx.runOnClient(c -> c.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
                ctx.waitTicks(20);
                shot(ctx, out, s.name() + "-third");
                ctx.runOnClient(c -> c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
                ctx.waitTicks(4);
                ctx.runOnClient(c -> GameUi.setHudHidden(false));
                // Pearl and wind charge on cooldown, as after a fight, so the Cooldowns HUD has something to show.
                ctx.runOnClient(c -> {
                    c.player.getCooldowns().addCooldown(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENDER_PEARL), 400);
                    c.player.getCooldowns().addCooldown(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WIND_CHARGE), 200);
                });
                ctx.waitTicks(4);
                shot(ctx, out, s.name() + "-hud");
                ctx.setScreen(EvadeMenu::new);
                ctx.getInput().setCursorPos(1300, 1000);
                ctx.waitTicks(14);
                shot(ctx, out, s.name() + "-menu");
                ctx.setScreen(() -> null);
                ctx.waitTicks(4);
                // The HUD editor over the same view (the website's HUD editor picture).
                ctx.setScreen(() -> new net.evadeclient.gui.HudEditorScreen(null));
                ctx.getInput().setCursorPos(1300, 1000);
                ctx.waitTicks(14);
                shot(ctx, out, s.name() + "-editor");
                ctx.setScreen(() -> null);
                ctx.waitTicks(4);
                ctx.runOnClient(c -> net.evadeclient.cosmetics.EmoteWheelScreen.open());
                ctx.getInput().setCursorPos(960 + 150, 540 - 160);
                ctx.waitTicks(14);
                shot(ctx, out, s.name() + "-emotes");
                ctx.setScreen(() -> null);
                ctx.waitTicks(4);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        EvadeClient.LOG.info("[sitescenes] done, stopping");
        Runtime.getRuntime().halt(0);
    }

    /** The HUD a typical player runs: FPS, CPS, coordinates, compass, armour, keystrokes and potions. */
    private static void hud(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            for (String n : new String[]{"FPS", "CPS", "Coordinates", "Keystrokes", "ArmorHUD", "Potion Effects"}) {
                Module m = EvadeClient.modules.get(n);
                if (m != null) m.setEnabled(true);
                else System.out.println("[sitescenes] no module " + n);
            }
            // -Devade.sitescenes.nofps=true: the FPS counter off. A test machine renders in software (single-digit FPS),
            // which says nothing about a player's PC, so website pictures leave the counter out.
            if (Boolean.getBoolean("evade.sitescenes.nofps")) {
                Module fps = EvadeClient.modules.get("FPS");
                if (fps != null) fps.setEnabled(false);
            }
            net.evadeclient.cosmetics.Wardrobe.setTestMode(true); // the bundled emotes fill the wheel
            var cs = EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
            for (Setting<?> st : cs.getSettings())
                if (st.getName().equals("GUI Style")) ((net.evadeclient.setting.ModeSetting) st).fromJson(new com.google.gson.JsonPrimitive("Cards"));
        });
    }

    /** A view a few blocks above the ground in the biome nearest the world spawn. */
    private static BlockPos find(TestSingleplayerContext sp, ResourceKey<Biome> biome) {
        return sp.getServer().computeOnServer(server -> {
            var w = server.overworld();
            var found = w.findClosestBiome3d(b -> b.is(biome), new BlockPos(0, 80, 0), 6000, 32, 64);
            if (found == null) return null;
            BlockPos c = found.getFirst();
            w.getChunk(c.getX() >> 4, c.getZ() >> 4);
            int y = 0;
            for (int dx = -12; dx <= 12; dx += 4) for (int dz = -12; dz <= 12; dz += 4)
                y = Math.max(y, w.getHeight(Heightmap.Types.MOTION_BLOCKING, c.getX() + dx, c.getZ() + dz));
            boolean low = biome == Biomes.TAIGA;
            return new BlockPos(c.getX(), Math.max(y, w.getSeaLevel()) + (low ? 4 : 10), c.getZ());
        });
    }

    private static void settle(TestSingleplayerContext sp) {
        try { sp.getClientWorld().waitForChunksRender(); }
        catch (Throwable t) { System.out.println("[sitescenes] chunks still building: " + t.getMessage()); }
    }

    private static void cmd(TestSingleplayerContext sp, String c) {
        try { sp.getServer().runCommand(c); } catch (Throwable t) { System.out.println("[sitescenes] command failed: " + c + " (" + t.getMessage() + ")"); }
    }

    private static void shot(ClientGameTestContext ctx, Path out, String name) {
        Path p = ctx.takeScreenshot("site-" + name);
        try { Files.copy(p, out.resolve(name + ".png"), StandardCopyOption.REPLACE_EXISTING); }
        catch (Exception e) { System.out.println("[sitescenes] copy failed: " + e); }
    }
}
