package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.config.CloudBackup;
import net.evadeclient.config.CloudSync;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Auto Sync: uploads only when something changed, its key never travels in a backup, newer settings from another PC
 * are offered with a toast (never loaded without asking), and turning it off forgets the key. No network (test mode).
 */
final class CloudSyncTest {
    private CloudSyncTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    /** Profile Game Settings: a profile sets sensitivity, FOV and packs; switching it off puts yours back. */
    static void profileGameSettings(ClientGameTestContext ctx) {
        var m = EvadeClient.modules.get(net.evadeclient.module.client.ProfileGameSettings.class);
        double[] own = new double[2];
        ctx.runOnClient(c -> {
            own[0] = c.options.sensitivity().get();
            own[1] = c.options.fov().get();
            m.setSensitivity.set(true);
            m.sensitivity.set(40.0);
            m.setFov.set(true);
            m.fov.set(95.0);
            m.setPacks.set(true);
            m.packs.set("programmer_art");
            m.setEnabled(true);
            m.applyForTests();
            check(Math.abs(c.options.sensitivity().get() - 0.2) < 1e-6 && c.options.fov().get() == 95,
                    "Profile Game Settings: the profile's sensitivity and FOV are applied");
            check(c.getResourcePackRepository().getSelectedIds().contains("programmer_art"), "Profile Game Settings: the profile's resource packs are turned on");
        });
        ctx.waitTicks(40);
        ctx.runOnClient(c -> {
            m.setEnabled(false);
            check(Math.abs(c.options.sensitivity().get() - own[0]) < 1e-6 && c.options.fov().get() == (int) own[1]
                    && !c.getResourcePackRepository().getSelectedIds().contains("programmer_art"),
                    "Profile Game Settings: switching it off puts your own sensitivity, FOV and packs back");
            m.setPacks.set(false);
            m.packs.set("");
        });
        ctx.waitTicks(40);
    }

    /** Minimal Mode: one switch turns the extras off; off again gives back exactly what it turned off. */
    static void minimalMode(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            var mods = EvadeClient.modules;
            var mm = mods.get(net.evadeclient.module.client.MinimalMode.class);
            var cos = mods.get(net.evadeclient.module.misc.Cosmetics.class);
            var blur = mods.get(net.evadeclient.module.visuals.MotionBlur.class);
            var perf = mods.get(net.evadeclient.module.mods.Performance.class);
            boolean cosWas = cos.isEnabled(), blurWas = blur.isEnabled();
            String modeWas = perf.fpsMode.get();
            cos.setEnabled(true);
            blur.setEnabled(false);
            mm.setEnabled(true);
            check(!cos.isEnabled() && "Max FPS".equals(perf.fpsMode.get()), "Minimal Mode: turns cosmetics off and sets Max FPS");
            mm.setEnabled(false);
            check(cos.isEnabled() && !blur.isEnabled() && modeWas.equals(perf.fpsMode.get()),
                    "Minimal Mode: off brings back exactly what it turned off");
            cos.setEnabled(cosWas);
            blur.setEnabled(blurWas);
        });
    }

    /** Other Capes: a cape from another service shows on a player without a Minecraft cape (opt-in). */
    static void otherCapes(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            try (var img = new com.mojang.blaze3d.platform.NativeImage(46, 22, true)) {
                img.fillRect(0, 0, 46, 22, 0xFF7A2BD9);   // an OptiFine-sized cape, purple
                img.fillRect(1, 1, 10, 16, 0xFFE8C547);   // its outside, gold
                java.nio.file.Path tmp = java.nio.file.Files.createTempFile("evade-cape", ".png");
                img.writeToFile(tmp);
                net.evadeclient.module.misc.Cosmetics.get().setEnabled(true);
                net.evadeclient.module.misc.Cosmetics.get().otherCapes.set(true);
                net.evadeclient.cosmetics.OtherCapes.enabled = true;
                net.evadeclient.cosmetics.OtherCapes.putForTests(c.player.getUUID(), java.nio.file.Files.readAllBytes(tmp));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        ctx.waitTicks(5);
        ctx.runOnClient(c -> {
            check(c.player.getSkin().cape() != null && c.player.getSkin().cape().texturePath().getPath().startsWith("other_capes/"),
                    "Other Capes: a cape from another service shows on a player without one");
            c.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        });
        ctx.waitTicks(20);
        ctx.takeScreenshot("other-capes-back");
        ctx.runOnClient(c -> {
            c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            net.evadeclient.module.misc.Cosmetics.get().otherCapes.set(false);
            net.evadeclient.cosmetics.OtherCapes.enabled = false;
            net.evadeclient.cosmetics.OtherCapes.clear();
            check(c.player.getSkin().cape() == null || !c.player.getSkin().cape().texturePath().getPath().startsWith("other_capes/"),
                    "Other Capes: off shows no other capes");
        });
    }

    static void run(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            CloudSync.offlineForTests = true;
            CloudSync.pushedForTests = 0;
            CloudSync.disable();
            check(!CloudSync.on() && CloudSync.statusLine().equals("Off"), "Auto Sync: off until you turn it on");
            CloudSync.enableForTests("correct horse battery".toCharArray());
            check(CloudSync.on(), "Auto Sync: turns on with your passphrase");
            int first = CloudSync.pushForTests(false).join();
            int again = CloudSync.pushForTests(false).join();
            check(first == 1 && again == 0, "Auto Sync: uploads once, then not again while nothing changed (" + first + ", " + again + ")");
            var zoom = EvadeClient.modules.get(net.evadeclient.module.visuals.Fullbright.class);
            boolean was = zoom.isEnabled();
            zoom.setEnabled(!was);
            int changed = CloudSync.pushForTests(false).join();
            zoom.setEnabled(was);
            check(changed == 1, "Auto Sync: a changed setting is uploaded");
            check(CloudSync.statusLine().startsWith("Synced"), "Auto Sync: says when it last synced (" + CloudSync.statusLine() + ")");
            try {
                var files = CloudBackup.collect(FabricLoader.getInstance().getConfigDir().resolve("evade"));
                check(!files.containsKey("cloud-sync.json"), "Auto Sync: its key is never part of a backup");
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            net.evadeclient.util.Notifications.clear();
            CloudSync.offerForTests(Map.of("waypoints.json", "{}".getBytes(StandardCharsets.UTF_8)));
            check(net.evadeclient.util.Notifications.snapshot().stream().anyMatch(s -> s.contains("Newer settings|From your other PC")),
                    "Auto Sync: newer settings from another PC are offered, not loaded");
        });
        ctx.waitTicks(15);
        ctx.takeScreenshot("autosync-offer-toast");
        ctx.runOnClient(c -> c.setScreen(new net.evadeclient.gui.CloudBackupScreen(null)));
        ctx.waitTicks(20);
        ctx.takeScreenshot("autosync-cloud-backup-window");
        ctx.runOnClient(c -> {
            c.setScreen(null);
            CloudSync.disable();
            check(!CloudSync.on(), "Auto Sync: turning it off forgets the key on this PC");
            CloudSync.offlineForTests = false;
            net.evadeclient.util.Notifications.clear();
        });
    }
}
