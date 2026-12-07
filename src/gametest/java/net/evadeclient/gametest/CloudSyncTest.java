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
