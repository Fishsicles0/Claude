package net.evadeclient.clips.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Everything the user can change, saved to {@code ~/.evade-clips/settings.json}. */
public final class Settings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Path appDirOverride;

    // storage
    public String clipsFolder = defaultClipsFolder().toString();
    /**
     * When the library goes over this, the oldest replays (then recordings) that aren't favourites, exports,
     * imports or shared are deleted. 0 = no limit.
     */
    public double storageLimitGb = 50;
    /** Unfavourited instant replays older than this many days are deleted. 0 = keep them forever. */
    public int replayMaxAgeDays = 0;
    /** Favourites can't be deleted (bulk or single) until they're unfavourited. */
    public boolean protectFavorites = true;
    /** Hovering a clip in the library scrubs through it. */
    public boolean hoverPreview = true;

    // capture
    /**
     * What is captured: always "minecraft" (the Minecraft window; Evade Clips records nothing else). "test",
     * "test-noise", "test-calm" and "test-bursts" are built-in patterns used by the self-tests.
     */
    public String source = "minecraft";
    public int fps = 60;
    /** Output height: 0 = native, otherwise 1080 / 720 / 1440 ... (width follows the aspect ratio). */
    public int resolution = 1080;
    /** 1 = small files, 2 = balanced, 3 = best. */
    public int quality = 2;
    /** "auto" (HEVC when a GPU can do it, else H.264), "h264" (plays everywhere) or "hevc" (smallest files). */
    public String codec = "auto";
    /** Instant replay bitrate ceiling in Mbit/s; 0 = automatic from the quality level. */
    public double replayBitrateMbps = 0;
    /** Full recordings: 0 = same as instant replay (no extra cost), else their own bitrate (a second encode while recording). */
    public double recordBitrateMbps = 0;
    /** Blank = best working encoder. */
    public String encoder = "";
    public boolean captureCursor = true;
    /**
     * Keeps clips smooth and on time: on built-in graphics, or when the PC falls behind while recording, capture
     * drops to 720p 30 FPS for the session instead of writing stuttering clips that end late.
     */
    public boolean keepUp = true;

    // audio
    public boolean recordSystemAudio = true;
    public String systemAudioDevice = "";
    /** Windows, Default device: the game's own sound on the Game track and everything else (Discord, music) on its own. */
    public boolean gameAudioSeparate = true;
    public boolean recordMic = false;
    public String micDevice = "";
    public double micVolume = 1.0;
    /** Takes steady background noise (fans, hum, hiss) out of the mic track while recording. */
    public boolean micNoiseRemoval = true;
    /** A third track for voice chat: pick the device your chat app outputs to (e.g. a VB-Cable). */
    public boolean recordVoice = false;
    public String voiceDevice = "";

    // instant replay
    public boolean replayEnabled = true;
    public int replaySeconds = 30;
    /** A second save key with its own, longer length ("Shift+F8 saves the last 2 minutes"). Blank = off. */
    public String hotkeySaveLong = "Shift+F8";
    public int replayLongSeconds = 120;
    /**
     * How far Look back reaches: the replay buffer keeps this much in the background (on disk, in the clips
     * folder's buffer) even when the save keys save less. 0 = as far as the longest save key.
     */
    public int lookBackSeconds = 0;
    /** Saves a still of the game right now (full size, PNG) and copies it, ready to paste into Discord. Blank = off. */
    public String hotkeyScreenshot = "F6";
    /** Saves the replay and copies a share link to it in one press (uploads, so it's off until a key is set). */
    public String hotkeySaveShare = "";
    /**
     * Space saver: replays and recordings older than this many days are re-encoded smaller (HEVC, same look) while
     * Minecraft isn't running. Favourites and shared clips are left exactly as recorded. 0 = off.
     */
    public int autoShrinkDays = 0;
    /** Keep capturing this many seconds after the hotkey before saving (post-roll). */
    public int replayAfterSeconds = 0;
    /** Scan new recordings for loud moments and mark them. */
    public boolean autoHighlights = true;
    /** Start instant replay when Minecraft starts and stop it when Minecraft closes: zero cost when not playing. */
    public boolean autoReplayForGames = true;
    /** Records every Minecraft session in full, from the moment it opens until it closes (off by default). */
    public boolean autoRecordSessions = false;
    /** When Minecraft closes, makes a recap video of the session's automatic clips (3 or more). */
    public boolean autoRecap = false;
    /** The automatic recap is vertical (Shorts / TikTok) instead of 16:9. */
    public boolean autoRecapVertical = false;

    /** Say "clip that" / "start recording" / "mark that". Recognised offline on this PC. */
    public boolean voiceCommands = false;

    // hotkeys (JNativeHook key text, e.g. "F8", "Alt+F10")
    public String hotkeySaveClip = "F8";
    public String hotkeyRecord = "F9";
    public String hotkeyMarker = "F7";
    /** Pauses / resumes a running recording (the paused stretch is left out; replay keeps running). */
    public String hotkeyPauseRecord = "Shift+F9";

    // behaviour
    public boolean playSound = true;
    public boolean showToast = true;
    public boolean minimizeToTray = true;
    /** The "still running in the tray" balloon has been shown once (it isn't shown again). */
    public boolean shownTrayHint = false;
    /** Main window position and size on the virtual desktop (x, y, w, h), or null for the default. */
    public int[] windowBounds;
    public boolean windowMaximized = false;
    /** Lets Evade Client save clips: http://127.0.0.1:{port} (only requests from Evade Client are accepted). */
    public boolean controlServer = true;
    public int controlPort = 47821;
    public String ffmpegPath = "";

    // your own watermark on exports (Evade Clips never adds one of its own)
    public boolean watermarkEnabled = false;
    public String watermarkText = "";
    /** A PNG logo; used instead of the text when set. */
    public String watermarkImage = "";
    /** "top-left", "top", "top-right", "left", "center", "right", "bottom-left", "bottom", "bottom-right". */
    public String watermarkPosition = "bottom-right";
    /** Text: height in % of the frame; image: width in % of the frame. */
    public double watermarkSize = 6;
    public double watermarkOpacity = 0.8;
    /** Distance from the edge, % of the frame. */
    public double watermarkMargin = 3;

    // sharing (Evade Clips Share server, see clips-share/)
    public String cloudUrl = "https://clips.evadeclient.com";
    /** Only needed if the server is private (REGISTER_SECRET set). */
    public String cloudRegisterSecret = "";
    /**
     * The account on the share server in use ({@link #cloudBase}). Accounts on other servers this PC has used are
     * kept in {@link #cloudAccounts}, so switching servers (and back) doesn't lose the links shared there.
     */
    public String cloudAccount = "", cloudKey = "", cloudViewToken = "", cloudBase = "";
    /** Accounts on every share server this PC has used, keyed by {@link #normBase(String)} of the server. */
    public java.util.Map<String, Creds> cloudAccounts = new java.util.LinkedHashMap<>();
    /**
     * Clips uploaded from the phone gallery that were deleted here but stay on the server: they aren't
     * downloaded again.
     */
    public java.util.Set<String> deletedPhoneIds = new java.util.LinkedHashSet<>();
    /** Discord channels shared clips can be posted to (webhook links stay on this PC). */
    public java.util.List<Webhook> discordWebhooks = new java.util.ArrayList<>();
    /** Transition between montage clips: "none", "dip", "fade", "slideleft", "zoomin" or "fadewhite". */
    public String montageTransition = "dip";
    /** "off", "favorites" (favourites + exports) or "all" new clips go to the phone gallery automatically. */
    public String cloudSync = "off";
    /** New shares are private (only you) instead of anyone-with-the-link. */
    public boolean sharePrivateByDefault = false;
    /** Bring clips uploaded from the phone gallery into the library automatically. */
    public boolean pullPhoneUploads = true;

    // automatic clips from game events
    public int autoClipBefore = 20;
    public int autoClipAfter = 4;
    /** Edit preset put on every automatic clip as it's saved ("" = none). Non-destructive: Reset in the editor undoes it. */
    public String autoEditPreset = "";
    /** Auto-clip loud moments live in Minecraft while Evade Client's Clips mod isn't sending its own events. */
    public boolean liveHighlights = true;
    /** "low", "medium", "high". */
    public String liveSensitivity = "medium";
    /** The game clips are filed under: always Minecraft (Evade Clips only records Minecraft with Evade Client). */
    public String defaultGame = "Minecraft";

    /** This PC's account on one share server. */
    public static final class Creds {
        public String account = "", key = "", viewToken = "";

        public Creds() {}
        public Creds(String account, String key, String viewToken) {
            this.account = account == null ? "" : account;
            this.key = key == null ? "" : key;
            this.viewToken = viewToken == null ? "" : viewToken;
        }

        public boolean present() { return account != null && !account.isBlank() && key != null && !key.isBlank(); }
    }

    /** A Discord channel webhook shared clips can be posted to. */
    public static final class Webhook {
        public String name = "", url = "";

        public Webhook() {}
        public Webhook(String name, String url) { this.name = name; this.url = url; }

        /** The link with its secret part hidden, for showing in Settings. */
        public String masked() {
            String u = url == null ? "" : url;
            int cut = u.lastIndexOf('/');
            return cut > 0 && cut < u.length() - 1 ? u.substring(0, cut + 1) + "•••••" : u;
        }

        @Override public String toString() { return name; }
    }

    /** True for a Discord channel webhook link (only those are accepted in Settings). */
    public static boolean validWebhook(String url) {
        if (url == null) return false;
        String u = url.trim();
        return (u.startsWith("https://discord.com/api/webhooks/") || u.startsWith("https://discordapp.com/api/webhooks/")
                || u.startsWith("https://ptb.discord.com/api/webhooks/") || u.startsWith("https://canary.discord.com/api/webhooks/"))
                && u.matches("https://[a-z.]+/api/webhooks/\\d+/[A-Za-z0-9_\\-]+/?");
    }

    /** A share server address in the form credentials are kept under: lower case, no trailing slash. */
    public static String normBase(String url) {
        String u = url == null ? "" : url.trim().toLowerCase(java.util.Locale.ROOT);
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    /** This PC's account on {@code base}, or null if it has none there yet. */
    public synchronized Creds credsFor(String base) {
        String b = normBase(base);
        if (b.isEmpty()) return null;
        if (normBase(cloudBase).equals(b) && !cloudAccount.isBlank()) return new Creds(cloudAccount, cloudKey, cloudViewToken);
        Creds c = cloudAccounts.get(b);
        return c != null && c.present() ? c : null;
    }

    /** Remembers the account on {@code base}; it also becomes the account in use when {@code base} is the server in use. */
    public synchronized void putCreds(String base, Creds c) {
        String b = normBase(base);
        if (b.isEmpty() || c == null) return;
        cloudAccounts.put(b, c);
        if (normBase(cloudBase).equals(b) || cloudAccount.isBlank()) {
            cloudAccount = c.account;
            cloudKey = c.key;
            cloudViewToken = c.viewToken;
            cloudBase = base;
        }
    }

    /** Forgets this PC's account on {@code base} (after "Reset sharing" or "Delete my shared data"). */
    public synchronized void forgetCreds(String base) {
        String b = normBase(base);
        cloudAccounts.remove(b);
        if (normBase(cloudBase).equals(b)) {
            cloudAccount = "";
            cloudKey = "";
            cloudViewToken = "";
            cloudBase = "";
        }
    }

    /**
     * Makes the account on {@code base} the one in use (the active slot keeps working for code that reads
     * cloudAccount directly). Returns false when this PC has no account there yet.
     */
    public synchronized boolean useCredsFor(String base) {
        if (!cloudAccount.isBlank() && !cloudBase.isBlank()) cloudAccounts.put(normBase(cloudBase), new Creds(cloudAccount, cloudKey, cloudViewToken));
        Creds c = cloudAccounts.get(normBase(base));
        if (c == null || !c.present()) {
            cloudAccount = "";
            cloudKey = "";
            cloudViewToken = "";
            cloudBase = "";
            return false;
        }
        cloudAccount = c.account;
        cloudKey = c.key;
        cloudViewToken = c.viewToken;
        cloudBase = base;
        return true;
    }

    public static Path appDir() {
        if (appDirOverride != null) return appDirOverride;
        String home = System.getProperty("user.home");
        if (Ffmpeg.WINDOWS && System.getenv("APPDATA") != null) return Path.of(System.getenv("APPDATA"), "EvadeClips");
        return Path.of(home, ".evade-clips");
    }

    /** Used by the self-test so it never touches the real settings or library. */
    public static void overrideAppDir(Path dir) { appDirOverride = dir; }

    public static Path defaultClipsFolder() {
        Path videos = Path.of(System.getProperty("user.home"), Ffmpeg.MAC ? "Movies" : "Videos");
        return videos.resolve("Evade Clips");
    }

    public Path clipsDir() { return Path.of(clipsFolder); }

    /**
     * Seconds the replay buffer keeps: the longest of the save key, the second save key (when it has a key) and
     * Look back. 0 while instant replay is off.
     */
    public int bufferSeconds() {
        if (!replayEnabled) return 0;
        int b = replaySeconds;
        if (hotkeySaveLong != null && !hotkeySaveLong.isBlank()) b = Math.max(b, replayLongSeconds);
        return Math.max(b, lookBackSeconds);
    }

    public static Settings load() {
        Path f = appDir().resolve("settings.json");
        try {
            if (Files.exists(f)) {
                Settings s = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Settings.class);
                if (s != null) return s.sanitize();
            }
        } catch (Exception e) {
            System.err.println("[clips] settings unreadable, using defaults: " + e.getMessage());
        }
        return new Settings();
    }

    /** A copy, for changing what one capture uses without touching the saved settings. */
    public synchronized Settings copy() { return GSON.fromJson(GSON.toJson(this), Settings.class); }

    public synchronized void save() {
        try {
            Path f = appDir().resolve("settings.json");
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling("settings.json.tmp");
            Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            System.err.println("[clips] could not save settings: " + e.getMessage());
        }
    }

    private Settings sanitize() {
        if (clipsFolder == null || clipsFolder.isBlank()) clipsFolder = defaultClipsFolder().toString();
        fps = Math.max(10, Math.min(240, fps));
        quality = Math.max(1, Math.min(3, quality));
        replaySeconds = Math.max(5, Math.min(600, replaySeconds)); // up to 10 minutes
        replayLongSeconds = Math.max(5, Math.min(1800, replayLongSeconds));
        lookBackSeconds = lookBackSeconds <= 0 ? 0 : Math.max(60, Math.min(3600, lookBackSeconds)); // up to an hour
        if (hotkeySaveLong == null) hotkeySaveLong = "";
        if (hotkeyScreenshot == null) hotkeyScreenshot = "";
        if (hotkeySaveShare == null) hotkeySaveShare = "";
        // The Settings page's sliders and number boxes refuse values outside their range (the page then can't open).
        autoClipBefore = Math.max(5, Math.min(120, autoClipBefore));
        autoClipAfter = Math.max(0, Math.min(15, autoClipAfter));
        controlPort = controlPort < 1024 || controlPort > 65535 ? 47821 : controlPort;
        storageLimitGb = clamp(storageLimitGb, 0, 10000, 50);
        micVolume = clamp(micVolume, 0, 2, 1);
        watermarkSize = clamp(watermarkSize, 2, 30, 6);
        watermarkOpacity = clamp(watermarkOpacity, 0.1, 1, 0.8);
        watermarkMargin = clamp(watermarkMargin, 0, 15, 3);
        if (hotkeySaveClip == null) hotkeySaveClip = "F8";
        if (hotkeyRecord == null) hotkeyRecord = "F9";
        if (hotkeyMarker == null) hotkeyMarker = "F7";
        if (hotkeyPauseRecord == null) hotkeyPauseRecord = "";
        if (autoEditPreset == null) autoEditPreset = "";
        if (systemAudioDevice == null) systemAudioDevice = "";
        if (micDevice == null) micDevice = "";
        autoShrinkDays = Math.max(0, Math.min(3650, autoShrinkDays));
        replayAfterSeconds = Math.max(0, Math.min(30, replayAfterSeconds));
        // Older versions could capture the screen, any window or a region: Evade Clips now records Minecraft only.
        if (source == null || !source.startsWith("test")) source = "minecraft";
        if (encoder == null) encoder = "";
        if (codec == null) codec = "auto";
        if (voiceDevice == null) voiceDevice = "";
        if (cloudUrl == null) cloudUrl = "";
        if (cloudRegisterSecret == null) cloudRegisterSecret = "";
        if (cloudAccount == null) cloudAccount = "";
        if (cloudKey == null) cloudKey = "";
        if (cloudViewToken == null) cloudViewToken = "";
        if (cloudBase == null) cloudBase = "";
        if (cloudSync == null) cloudSync = "off";
        if (deletedPhoneIds == null) deletedPhoneIds = new java.util.LinkedHashSet<>();
        if (discordWebhooks == null) discordWebhooks = new java.util.ArrayList<>();
        discordWebhooks.removeIf(w -> w == null || !validWebhook(w.url));
        for (Webhook w : discordWebhooks) if (w.name == null || w.name.isBlank()) w.name = "Discord";
        if (montageTransition == null || montageTransition.isBlank()) montageTransition = "dip";
        replayMaxAgeDays = Math.max(0, Math.min(3650, replayMaxAgeDays));
        if (windowBounds != null && windowBounds.length != 4) windowBounds = null;
        if (cloudAccounts == null) cloudAccounts = new java.util.LinkedHashMap<>();
        cloudAccounts.values().removeIf(c -> c == null || !c.present());
        // Older versions kept one account; it moves into the per-server list (and stays the one in use).
        if (!cloudAccount.isBlank() && !cloudBase.isBlank())
            cloudAccounts.put(normBase(cloudBase), new Creds(cloudAccount, cloudKey, cloudViewToken));
        if (liveSensitivity == null) liveSensitivity = "medium";
        if (watermarkText == null) watermarkText = "";
        if (watermarkImage == null) watermarkImage = "";
        if (watermarkPosition == null) watermarkPosition = "bottom-right";
        if (ffmpegPath == null) ffmpegPath = "";
        defaultGame = "Minecraft";
        return this;
    }

    private static double clamp(double v, double min, double max, double unset) {
        return Double.isNaN(v) ? unset : Math.max(min, Math.min(max, v));
    }
}
