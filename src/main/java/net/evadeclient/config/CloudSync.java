package net.evadeclient.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Auto Sync: your settings, keybinds, HUD layout, profiles and waypoints follow you to every PC, through your cloud
 * backup, with nothing to press.
 *
 * <ul>
 *   <li>Turned on once per PC with your backup passphrase. The passphrase itself is never kept: only the key made from
 *       it (with the backup's own salt, so every PC makes the same key) in {@code config/evade/cloud-sync.json}, which is
 *       never part of a backup. Backups stay encrypted on this PC before they leave it, as with Back up.</li>
 *   <li>Uploads when something changed: at most once every {@link #PUSH_EVERY_MS} while you play, and when you quit.</li>
 *   <li>When another PC uploaded newer settings, a toast asks whether to load them (never silently). Your current
 *       files are kept in {@code before-restore.zip} first.</li>
 *   <li>At most {@link #MAX_PUSHES_A_DAY} automatic uploads a day, leaving room for manual ones.</li>
 * </ul>
 */
public final class CloudSync {
    public static final long PUSH_EVERY_MS = 10 * 60_000L, CHECK_EVERY_MS = 60_000L;
    public static final int MAX_PUSHES_A_DAY = 20;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static JsonObject state;
    private static boolean registered, checkedRemote, pushing;
    private static long lastCheck;
    private static volatile String status = "Off";
    /** Tests: no network; {@link #pushedForTests} counts what would have been uploaded. */
    public static volatile boolean offlineForTests;
    public static volatile int pushedForTests;

    private CloudSync() {}

    private static Path file() { return CloudBackup.root().resolve("cloud-sync.json"); }

    private static synchronized JsonObject state() {
        if (state == null) {
            try {
                state = Files.exists(file()) ? JsonParser.parseString(Files.readString(file())).getAsJsonObject() : new JsonObject();
            } catch (Exception e) {
                state = new JsonObject();
            }
            if (!state.has("device")) state.addProperty("device", HexFormat.of().formatHex(bytes(6)));
        }
        return state;
    }

    private static synchronized void save() {
        try {
            Files.createDirectories(file().getParent());
            ConfigManager.writeAtomic(file(), state().toString());
        } catch (IOException e) {
            EvadeClient.LOG.warn("Auto Sync: couldn't save its state: {}", e.toString());
        }
    }

    private static byte[] bytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    public static boolean on() { return state().has("key"); }

    /** One line for the settings and the Cloud backup window. */
    public static String statusLine() { return on() ? status : "Off"; }

    private static String device() { return state().get("device").getAsString(); }

    /** The label a backup carries: your name and this PC's random id (so a PC knows its own uploads). */
    private static String label() {
        var u = EvadeClient.mc().getUser();
        return (u == null ? "" : u.getName()) + " #" + device();
    }

    private static SecretKeySpec key() {
        return new SecretKeySpec(Base64.getDecoder().decode(state().get("key").getAsString()), "AES");
    }

    /** Hooks the tick and quit. Safe to call more than once. */
    public static synchronized void init() {
        if (registered) return;
        registered = true;
        ClientTickEvents.END_CLIENT_TICK.register(c -> tick());
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> {
            if (!on()) return;
            try {
                pushIfChanged(true).get(5, TimeUnit.SECONDS); // don't lose the last session's changes
            } catch (Exception ignored) {}
        });
    }

    /** The files a backup holds, packed, and a hash of their contents (zip bytes change with timestamps). */
    private static String hashOf(Map<String, byte[]> files) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (var e : new TreeMap<>(files).entrySet()) {
                md.update(e.getKey().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                md.update((byte) 0);
                md.update(e.getValue());
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void tick() {
        if (!on()) return;
        long now = System.currentTimeMillis();
        if (now - lastCheck < CHECK_EVERY_MS) return;
        lastCheck = now;
        if (!checkedRemote) {
            checkedRemote = true;
            checkRemote();
            return;
        }
        long last = state().has("pushedAt") ? state().get("pushedAt").getAsLong() : 0;
        if (now - last >= PUSH_EVERY_MS) pushIfChanged(false);
    }

    /**
     * Turns Auto Sync on with your passphrase: makes the key with the cloud backup's salt (checking the passphrase opens
     * it), or with a new salt when there's no backup yet, then uploads (or, when the backup is newer, offers it).
     * Completes with a line to show.
     */
    public static CompletableFuture<String> enable(char[] passphrase) {
        if (passphrase == null || passphrase.length < CloudBackup.MIN_PASSPHRASE)
            return CompletableFuture.failedFuture(new CloudBackup.BackupException("Use a passphrase of at least " + CloudBackup.MIN_PASSPHRASE + " characters", 400));
        String uuid = CloudBackup.uuid();
        if (uuid == null) return CompletableFuture.failedFuture(new CloudBackup.BackupException("No Minecraft account", 0));
        char[] pass = passphrase.clone();
        return CloudBackup.info().thenCompose(info -> {
            boolean exists = info.has("exists") && info.get("exists").getAsBoolean();
            if (!exists) {
                byte[] salt = bytes(16);
                setKey(pass, salt, CloudBackup.ITERATIONS);
                Arrays.fill(pass, '\0');
                return pushIfChanged(true).thenApply(n -> "Auto Sync is on. This PC's setup is in the cloud now.");
            }
            byte[] salt = Base64.getDecoder().decode(info.get("salt").getAsString());
            int iters = info.get("iters").getAsInt();
            // Check the passphrase opens the backup before keeping its key.
            return CloudBackup.call("get", new JsonObject()).thenApply(r -> {
                try {
                    SecretKeySpec k = CloudBackup.key(pass, salt, iters);
                    byte[] plain = CloudBackup.decrypt(Base64.getDecoder().decode(r.get("blob").getAsString()), k, uuid);
                    Map<String, byte[]> files = CloudBackup.unpack(plain);
                    setKey(pass, salt, iters);
                    boolean same = hashOf(files).equals(hashOf(CloudBackup.collect(CloudBackup.root())));
                    if (same) {
                        markSynced(hashOf(files), info.get("updated").getAsLong());
                        return "Auto Sync is on. This PC already matches the cloud.";
                    }
                    EvadeClient.mc().execute(() -> offer(files, info));
                    return "Auto Sync is on. Your cloud setup differs from this PC's: choose which to keep.";
                } catch (GeneralSecurityException e) {
                    throw new CloudBackup.BackupException("Wrong passphrase", 403);
                } catch (IOException e) {
                    throw new CloudBackup.BackupException("The backup couldn’t be read: " + e.getMessage(), 0);
                } finally {
                    Arrays.fill(pass, '\0');
                }
            });
        });
    }

    private static synchronized void setKey(char[] pass, byte[] salt, int iters) {
        try {
            state().addProperty("key", Base64.getEncoder().encodeToString(CloudBackup.key(pass, salt, iters).getEncoded()));
        } catch (GeneralSecurityException e) {
            throw new CloudBackup.BackupException("Couldn’t make the key: " + e.getMessage(), 0);
        }
        state().addProperty("salt", Base64.getEncoder().encodeToString(salt));
        state().addProperty("iters", iters);
        state().remove("hash");
        save();
        status = "On";
        checkedRemote = true;
    }

    /** Turns Auto Sync off on this PC and forgets the key. The cloud backup stays. */
    public static synchronized void disable() {
        for (String k : List.of("key", "salt", "iters", "hash", "pushedAt", "seen")) state().remove(k);
        save();
        status = "Off";
    }

    private static synchronized void markSynced(String hash, long updated) {
        state().addProperty("hash", hash);
        state().addProperty("seen", updated);
        state().addProperty("pushedAt", System.currentTimeMillis());
        save();
        status = "Synced " + CloudBackup.date(System.currentTimeMillis());
    }

    /** Uploads when the files differ from the last sync (or always, with {@code force}, unless they're identical). */
    static CompletableFuture<Integer> pushIfChanged(boolean force) {
        if (!on() || pushing) return CompletableFuture.completedFuture(0);
        String uuid = CloudBackup.uuid();
        if (uuid == null) return CompletableFuture.completedFuture(0);
        Map<String, byte[]> files;
        try {
            if (EvadeClient.config != null) EvadeClient.config.save();
            files = CloudBackup.collect(CloudBackup.root());
        } catch (IOException e) {
            return CompletableFuture.completedFuture(0);
        }
        String hash = hashOf(files);
        JsonObject st = state();
        if (st.has("hash") && st.get("hash").getAsString().equals(hash)) return CompletableFuture.completedFuture(0);
        // Daily cap, counted on this PC.
        long day = System.currentTimeMillis() / 86_400_000L;
        int today = st.has("day") && st.get("day").getAsLong() == day && st.has("pushes") ? st.get("pushes").getAsInt() : 0;
        if (today >= MAX_PUSHES_A_DAY && !force) return CompletableFuture.completedFuture(0);
        JsonObject b = new JsonObject();
        try {
            byte[] blob = CloudBackup.encrypt(CloudBackup.pack(files), key(), uuid);
            if (blob.length > CloudBackup.MAX_BYTES) { status = "Paused: your setup is over 256 KB"; return CompletableFuture.completedFuture(0); }
            b.addProperty("blob", Base64.getEncoder().encodeToString(blob));
            b.addProperty("salt", st.get("salt").getAsString());
            b.addProperty("iters", st.get("iters").getAsInt());
            b.addProperty("format", CloudBackup.FORMAT);
            b.addProperty("label", label());
        } catch (IOException | GeneralSecurityException e) {
            return CompletableFuture.completedFuture(0);
        }
        synchronized (CloudSync.class) {
            st.addProperty("day", day);
            st.addProperty("pushes", today + 1);
        }
        if (offlineForTests) {
            pushedForTests++;
            markSynced(hash, System.currentTimeMillis());
            return CompletableFuture.completedFuture(1);
        }
        pushing = true;
        status = "Syncing…";
        return CloudBackup.call("put", b).handle((r, e) -> {
            pushing = false;
            if (e != null) { status = "Waiting: " + CloudBackup.message(e); return 0; }
            JsonObject info = r.has("backup") ? r.getAsJsonObject("backup") : new JsonObject();
            markSynced(hash, info.has("updated") ? info.get("updated").getAsLong() : System.currentTimeMillis());
            return 1;
        });
    }

    /** At the first tick after start: did another PC upload something newer? */
    private static void checkRemote() {
        if (offlineForTests) return;
        CloudBackup.info().thenCompose(info -> {
            if (!(info.has("exists") && info.get("exists").getAsBoolean())) return CompletableFuture.completedFuture(null);
            long updated = info.get("updated").getAsLong();
            long seen = state().has("seen") ? state().get("seen").getAsLong() : 0;
            String lbl = info.has("label") ? info.get("label").getAsString() : "";
            if (updated <= seen || lbl.endsWith("#" + device())) return CompletableFuture.completedFuture(null);
            return CloudBackup.call("get", new JsonObject()).thenApply(r -> {
                try {
                    byte[] plain = CloudBackup.decrypt(Base64.getDecoder().decode(r.get("blob").getAsString()), key(), CloudBackup.uuid());
                    Map<String, byte[]> files = CloudBackup.unpack(plain);
                    EvadeClient.mc().execute(() -> offer(files, info));
                } catch (GeneralSecurityException e) {
                    status = "Paused: the cloud backup was made with another passphrase";
                } catch (IOException e) {
                    status = "Paused: the cloud backup couldn’t be read";
                }
                return null;
            });
        }).exceptionally(e -> { status = "Waiting: " + CloudBackup.message(e); checkedRemote = false; return null; });
    }

    /** Asks (a toast with two choices) whether to load the newer setup from another PC. Render thread. */
    static void offer(Map<String, byte[]> files, JsonObject info) {
        String hash = hashOf(files);
        long updated = info.has("updated") ? info.get("updated").getAsLong() : System.currentTimeMillis();
        Notifications.push("Newer settings",
                "From your other PC, " + CloudBackup.date(updated) + ". Load them? Yours are kept as a copy.",
                Notifications.Level.INFO, Notifications.MAX_LIFE, List.of(
                        new Notifications.Action("Load", () -> {
                            CloudBackup.apply(files);
                            markSynced(hash, updated);
                            Notifications.push("Auto Sync", "Loaded your settings from your other PC", true);
                        }),
                        new Notifications.Action("Keep mine", () -> {
                            // This PC's setup wins: mark the cloud as seen and upload ours over it.
                            synchronized (CloudSync.class) { state().addProperty("seen", updated); state().remove("hash"); save(); }
                            pushIfChanged(true);
                        })));
    }

    /** Test hooks. */
    public static synchronized void enableForTests(char[] pass) {
        setKey(pass, bytes(16), 100_000);
    }

    public static CompletableFuture<Integer> pushForTests(boolean force) { return pushIfChanged(force); }

    public static void offerForTests(Map<String, byte[]> files) {
        JsonObject info = new JsonObject();
        info.addProperty("updated", System.currentTimeMillis());
        offer(files, info);
    }
}
