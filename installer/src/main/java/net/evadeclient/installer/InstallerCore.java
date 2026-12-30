package net.evadeclient.installer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Does the actual installation. The official Minecraft Launcher handles login, downloading vanilla 1.21.11 and
 * the Fabric libraries; we only add a version file, the mods, and a launcher profile.
 */
public final class InstallerCore {
    public static final String MC_VERSION = "1.21.11";
    /** evadeclient.com; {@code -Devade.siteBase=...} (or the older {@code -Devade.site}) points it at a local test server. */
    public static final String SITE = System.getProperty("evade.siteBase", System.getProperty("evade.site", "https://evadeclient.com"));
    public static final String PROFILE_KEY = "evade-client", PROFILE_NAME = "Evade Client";
    public static final String VERSION_ID = "evade-client-" + MC_VERSION;
    private static final String FABRIC_META_ROOT = "https://meta.fabricmc.net/v2/versions/loader/",
            LEGACY_META_ROOT = "https://meta.legacyfabric.net/v2/versions/loader/";

    /** Where Fabric's loader for {@code mc} is listed: Legacy Fabric keeps the old versions. */
    static String loaderMeta(String mc) { return (GameVersions.orDefault(mc).full() ? FABRIC_META_ROOT : LEGACY_META_ROOT) + mc; }
    /**
     * The Minecraft version the launcher's pages are showing (the selected instance's; see {@link GameVersions}): what
     * Modrinth searches, add-ons and mod checks are for. Installs never read it: they take the version from their release.
     */
    private static volatile String shown = MC_VERSION;

    static String mc() { return shown; }

    static void showVersion(String mc) { shown = GameVersions.orDefault(mc).id(); }

    /** The Minecraft Launcher version id of Evade's Fabric profile for {@code mc} ("evade-client-1.21.11"). */
    static String versionId(String mc) { return "evade-client-" + mc; }
    private static final String MODRINTH = "https://api.modrinth.com/v2/project/fabric-api/version";
    /** Simple Voice Chat by henkelmax. All Rights Reserved, so we never host it: players get it straight from Modrinth. */
    private static final String SVC = "https://api.modrinth.com/v2/project/simple-voice-chat/version";

    /**
     * Performance mods added from Modrinth (never hosted by us): Modrinth slug, display name, and the filename
     * prefixes to clear out on reinstall. All are tested alongside Evade in its in-game test suite.
     */
    private static final String[][] PERF = {
            {"sodium", "Sodium", "sodium"},
            {"lithium", "Lithium", "lithium"},
            {"ferrite-core", "FerriteCore", "ferritecore"},
            {"immediatelyfast", "ImmediatelyFast", "ImmediatelyFast", "immediatelyfast"},
            {"entityculling", "EntityCulling", "entityculling"},
            {"moreculling", "MoreCulling", "moreculling"},
            {"krypton", "Krypton", "krypton"},
            {"badoptimizations", "BadOptimizations", "BadOptimizations", "badoptimizations"},
            {"sodium-extra", "Sodium Extra", "sodium-extra"},
            {"fast-ip-ping", "Fast IP Ping", "fast-ip-ping"},
            {"fastquit", "FastQuit", "fastquit"},
    };
    /**
     * Resource pack features (on by default): mods that read the extra pack formats many resource packs use, so those
     * packs look as their artists made them. Connected and emissive textures, custom item textures, random and emissive
     * entity textures, custom entity models, and custom skies. All are client-side rendering only, and all come from
     * Modrinth at install time (LGPL, MIT and GPL; never hosted by us). Skyboxify brings YACL as a library.
     */
    private static final String[][] PACK_FEATURES = {
            {"continuity", "Continuity", "continuity"},
            {"cit-resewn-continuation", "CIT Resewn", "citresewn"},
            {"entitytexturefeatures", "Entity Texture Features", "entity_texture_features", "entitytexturefeatures"},
            {"entity-model-features", "Entity Model Features", "entity_model_features", "entitymodelfeatures"},
            {"skyboxify", "Skyboxify", "skyboxify"},
    };
    /**
     * Dynamic lights (off by default): held torches and glowing items light up what you can already see. Custom
     * Lambda License, so it's only ever downloaded from Modrinth when the player turns it on.
     */
    private static final String[] DYNAMIC_LIGHTS = {"lambdynamiclights", "LambDynamicLights", "lambdynamiclights"};
    /**
     * Every mod the installer adds besides Fabric API and Evade, with the filename prefixes of its jars. A jar belongs
     * to the entry with the longest matching prefix, so "sodium" never claims Sodium Extra's jar.
     */
    private static final List<String[]> KNOWN = new ArrayList<>(List.of(PERF));
    static {
        KNOWN.addAll(List.of(PACK_FEATURES));
        KNOWN.add(DYNAMIC_LIGHTS);
        KNOWN.add(new String[]{"iris", "Iris", "iris"});
        KNOWN.add(new String[]{"simple-voice-chat", "Simple Voice Chat", "voicechat"});
        KNOWN.addAll(OptionalMods.allEntries());
    }
    /** Fabric API: every mod's shared dependency, which we already install ourselves. */
    static final String FABRIC_API_ID = "P7dR8mSH";
    /** Sodium's Modrinth project id (Iris pins an exact Sodium build). The shader packs are in {@link ShaderPacks}. */
    private static final String SODIUM_ID = "AANobbMI";
    private static final String USER_AGENT = LauncherInfo.USER_AGENT;
    /** Groups of extra mods, recorded per file in the install marker. */
    private static final String PERF_GROUP = "perf", VOICE_GROUP = "voice", SHADERS_GROUP = "shaders",
            PACKS_GROUP = "packs", LIGHTS_GROUP = "lights";


    public interface Progress {
        void update(double fraction, String message);

        /** {@code n} more bytes arrived (for the download speed under the progress bar). Called from the download thread. */
        default void bytes(long n) {}
    }

    // ------------------------------------------------------------------ memory

    private static long totalMemoryBytes() {
        try {
            var os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            return os.getTotalMemorySize();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** This PC's RAM in whole GB (rounded, so a 16 GB PC that reports 15.8 GB counts as 16), or 0 if Java can't tell. */
    public static int totalMemoryGb() {
        long b = totalMemoryBytes();
        return b <= 0 ? 0 : (int) Math.max(1, Math.round(b / (double) (1L << 30)));
    }

    /** Memory to give Minecraft on this PC: enough for Evade plus the FPS mods, without the long GC pauses
     *  that an oversized heap causes. 2 GB under 6 GB of RAM, 3 GB under 10, 4 GB under 20, else 6 GB. */
    public static int recommendedMemory() {
        long b = totalMemoryBytes();
        long gb = b > 0 ? b >> 30 : 8;
        return gb < 6 ? 2 : gb < 10 ? 3 : gb < 20 ? 4 : 6;
    }

    /** The most memory worth offering: everything but 2 GB for Windows and the rest (never under 2 GB). */
    public static int maxMemoryGb() {
        int total = totalMemoryGb();
        return total <= 0 ? Integer.MAX_VALUE : Math.max(2, total - 2);
    }

    /** The memory choices for this PC: the tier around the recommendation, without amounts the PC can't spare. */
    public static int[] memoryOptions() {
        int rec = recommendedMemory(), max = maxMemoryGb();
        int[] tier = rec == 3 ? new int[]{2, 3, 4, 6} : new int[]{2, 4, 6, 8};
        return java.util.Arrays.stream(tier).filter(v -> v <= max || v == rec).toArray();
    }

    /** A memory amount kept within what this PC can give. */
    public static int clampMemory(int gb) {
        return Math.max(1, Math.min(gb, maxMemoryGb()));
    }

    /**
     * Starting heap: the full amount (a fixed-size heap has no resize hitches) on PCs with more than 16 GB. With 16 GB
     * or less the game starts at half and grows only if it needs to: laptops with integrated graphics share that
     * memory with the graphics chip, and a 15 GB laptop with -Xms4G left too little for everything else.
     */
    static int initialHeapGb(int xmxGb) {
        return initialHeapGb(xmxGb, totalMemoryGb());
    }

    static int initialHeapGb(int xmxGb, int totalGb) {
        return totalGb > 0 && (totalGb <= 16 || totalGb - xmxGb < 4) ? Math.max(1, xmxGb / 2) : xmxGb;
    }

    /**
     * What to install where. {@code profileKey}/{@code profileName} name the launcher profile (the default instance
     * keeps the original "evade-client" profile); {@code javaDir} is the profile's Java override: null leaves the
     * profile's own setting alone, blank removes it, anything else sets it.
     */
    public record Options(Path minecraftDir, Path gameDir, int memoryGb, boolean copySettings, boolean voiceChat,
                          boolean performanceMods, boolean installClips, boolean shaders,
                          String profileKey, String profileName, String javaDir,
                          boolean packFeatures, boolean dynamicLights, java.util.Set<String> optional,
                          java.util.Set<String> shaderPacks, String minecraft) {
        /**
         * {@code optional}: the {@link OptionalMods} groups switched on (none: the default); {@code shaderPacks}: the
         * {@link ShaderPacks} keys ticked for the Shaders option (null: the defaults).
         */
        public Options {
            if (minecraft == null) minecraft = MC_VERSION;
            optional = optional == null ? java.util.Set.of() : java.util.Set.copyOf(optional);
            shaderPacks = java.util.Collections.unmodifiableSet(ShaderPacks.clean(shaderPacks));
        }
        public Options(Path minecraftDir, Path gameDir, int memoryGb, boolean copySettings, boolean voiceChat,
                       boolean performanceMods, boolean installClips, boolean shaders,
                       String profileKey, String profileName, String javaDir,
                       boolean packFeatures, boolean dynamicLights, java.util.Set<String> optional, java.util.Set<String> shaderPacks) {
            this(minecraftDir, gameDir, memoryGb, copySettings, voiceChat, performanceMods, installClips, shaders,
                    profileKey, profileName, javaDir, packFeatures, dynamicLights, optional, shaderPacks, MC_VERSION);
        }
        public Options(Path minecraftDir, Path gameDir, int memoryGb, boolean copySettings, boolean voiceChat,
                       boolean performanceMods, boolean installClips, boolean shaders,
                       String profileKey, String profileName, String javaDir,
                       boolean packFeatures, boolean dynamicLights, java.util.Set<String> optional) {
            this(minecraftDir, gameDir, memoryGb, copySettings, voiceChat, performanceMods, installClips, shaders,
                    profileKey, profileName, javaDir, packFeatures, dynamicLights, optional, null);
        }
        public Options(Path minecraftDir, Path gameDir, int memoryGb, boolean copySettings, boolean voiceChat,
                       boolean performanceMods, boolean installClips, boolean shaders,
                       String profileKey, String profileName, String javaDir, boolean packFeatures, boolean dynamicLights) {
            this(minecraftDir, gameDir, memoryGb, copySettings, voiceChat, performanceMods, installClips, shaders,
                    profileKey, profileName, javaDir, packFeatures, dynamicLights, java.util.Set.of());
        }
        /** Resource pack features on and dynamic lights off: the defaults. */
        public Options(Path minecraftDir, Path gameDir, int memoryGb, boolean copySettings, boolean voiceChat,
                       boolean performanceMods, boolean installClips, boolean shaders,
                       String profileKey, String profileName, String javaDir) {
            this(minecraftDir, gameDir, memoryGb, copySettings, voiceChat, performanceMods, installClips, shaders,
                    profileKey, profileName, javaDir, true, false);
        }
        public Options(Path minecraftDir, Path gameDir, int memoryGb, boolean copySettings, boolean voiceChat,
                       boolean performanceMods, boolean installClips, boolean shaders) {
            this(minecraftDir, gameDir, memoryGb, copySettings, voiceChat, performanceMods, installClips, shaders,
                    PROFILE_KEY, PROFILE_NAME, null);
        }
        public Options(Path minecraftDir, Path gameDir, int memoryGb, boolean copySettings, boolean voiceChat,
                       boolean performanceMods, boolean installClips) {
            this(minecraftDir, gameDir, memoryGb, copySettings, voiceChat, performanceMods, installClips, false);
        }
    }

    /** What's available to install (fetched before installing so the UI can show versions). */
    public record Release(String evadeVersion, String evadeUrl, String evadeSha256, String loaderVersion,
                          String fabricApiVersion, String fabricApiUrl, String fabricApiSha512, String fabricApiFile,
                          ModFile voiceChat, java.util.List<ModFile> performance,
                          String clipsVersion, String clipsUrl, String clipsSha256, String ffmpegUrl, String ffmpegShaUrl,
                          ModFile iris, ModFile irisSodium, ModFile shaderPack,
                          java.util.List<ModFile> packFeatures, ModFile dynamicLights,
                          java.util.Map<String, java.util.List<ModFile>> optional,
                          java.util.Map<String, ModFile> shaderPacks, String minecraft) {
        /**
         * {@code optional}: each {@link OptionalMods} group's files (with their libraries); a missing group isn't available.
         * {@code shaderPacks}: each {@link ShaderPacks} key's newest pack on Modrinth; a missing key isn't available.
         * {@code shaderPack} is Photon's (the same as {@code shaderPacks.get("photon")}).
         */
        public Release {
            if (minecraft == null) minecraft = MC_VERSION;
            optional = optional == null ? java.util.Map.of() : java.util.Map.copyOf(optional);
            if (shaderPacks == null) shaderPacks = shaderPack == null ? java.util.Map.of() : java.util.Map.of(ShaderPacks.PHOTON.key(), shaderPack);
            else shaderPacks = java.util.Map.copyOf(shaderPacks);
        }
        public Release(String evadeVersion, String evadeUrl, String evadeSha256, String loaderVersion,
                       String fabricApiVersion, String fabricApiUrl, String fabricApiSha512, String fabricApiFile,
                       ModFile voiceChat, java.util.List<ModFile> performance,
                       String clipsVersion, String clipsUrl, String clipsSha256, String ffmpegUrl, String ffmpegShaUrl,
                       ModFile iris, ModFile irisSodium, ModFile shaderPack,
                       java.util.List<ModFile> packFeatures, ModFile dynamicLights,
                       java.util.Map<String, java.util.List<ModFile>> optional) {
            this(evadeVersion, evadeUrl, evadeSha256, loaderVersion, fabricApiVersion, fabricApiUrl, fabricApiSha512, fabricApiFile,
                    voiceChat, performance, clipsVersion, clipsUrl, clipsSha256, ffmpegUrl, ffmpegShaUrl, iris, irisSodium, shaderPack,
                    packFeatures, dynamicLights, optional, null, MC_VERSION);
        }
        public Release(String evadeVersion, String evadeUrl, String evadeSha256, String loaderVersion,
                       String fabricApiVersion, String fabricApiUrl, String fabricApiSha512, String fabricApiFile,
                       ModFile voiceChat, java.util.List<ModFile> performance,
                       String clipsVersion, String clipsUrl, String clipsSha256, String ffmpegUrl, String ffmpegShaUrl,
                       ModFile iris, ModFile irisSodium, ModFile shaderPack,
                       java.util.List<ModFile> packFeatures, ModFile dynamicLights,
                       java.util.Map<String, java.util.List<ModFile>> optional, java.util.Map<String, ModFile> shaderPacks) {
            this(evadeVersion, evadeUrl, evadeSha256, loaderVersion, fabricApiVersion, fabricApiUrl, fabricApiSha512, fabricApiFile,
                    voiceChat, performance, clipsVersion, clipsUrl, clipsSha256, ffmpegUrl, ffmpegShaUrl, iris, irisSodium, shaderPack,
                    packFeatures, dynamicLights, optional, shaderPacks, MC_VERSION);
        }
        public Release(String evadeVersion, String evadeUrl, String evadeSha256, String loaderVersion,
                       String fabricApiVersion, String fabricApiUrl, String fabricApiSha512, String fabricApiFile,
                       ModFile voiceChat, java.util.List<ModFile> performance,
                       String clipsVersion, String clipsUrl, String clipsSha256, String ffmpegUrl, String ffmpegShaUrl,
                       ModFile iris, ModFile irisSodium, ModFile shaderPack,
                       java.util.List<ModFile> packFeatures, ModFile dynamicLights) {
            this(evadeVersion, evadeUrl, evadeSha256, loaderVersion, fabricApiVersion, fabricApiUrl, fabricApiSha512, fabricApiFile,
                    voiceChat, performance, clipsVersion, clipsUrl, clipsSha256, ffmpegUrl, ffmpegShaUrl, iris, irisSodium, shaderPack,
                    packFeatures, dynamicLights, java.util.Map.of());
        }
        public Release(String evadeVersion, String evadeUrl, String evadeSha256, String loaderVersion,
                       String fabricApiVersion, String fabricApiUrl, String fabricApiSha512, String fabricApiFile,
                       ModFile voiceChat, java.util.List<ModFile> performance,
                       String clipsVersion, String clipsUrl, String clipsSha256, String ffmpegUrl, String ffmpegShaUrl,
                       ModFile iris, ModFile irisSodium, ModFile shaderPack) {
            this(evadeVersion, evadeUrl, evadeSha256, loaderVersion, fabricApiVersion, fabricApiUrl, fabricApiSha512, fabricApiFile,
                    voiceChat, performance, clipsVersion, clipsUrl, clipsSha256, ffmpegUrl, ffmpegShaUrl, iris, irisSodium, shaderPack,
                    java.util.List.of(), null);
        }
    }

    /** A mod file on Modrinth, with the project ids of the mods it needs. */
    public record ModFile(String name, String version, String url, String sha512, String filename,
                          String projectId, java.util.List<String> requires, java.util.Map<String, String> requiredVersions) {}

    /** "mc1.21.11-0.8.14-fabric" or "0.8.14+mc1.21.11" as "0.8.14": the Sodium version a player would recognise. */
    static String sodiumShort(String v) {
        if (v == null) return "—";
        var m = java.util.regex.Pattern.compile("(\\d+\\.\\d+\\.\\d+)").matcher(v.replaceAll("mc\\d+\\.\\d+(\\.\\d+)?", ""));
        return m.find() ? m.group(1) : v;
    }

    public record Installed(String evadeVersion, String loaderVersion, String fabricApiVersion) {}

    /** An extra mod to install, and the option ("perf", "voice", "shaders") it comes from. */
    private record Extra(ModFile file, String group) {}


    static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private HttpClient http;

    /** Made on first use: it takes a tenth of a second, which the window shouldn't wait for. */
    private synchronized HttpClient http() {
        if (http == null) http = HttpClient.newBuilder()
                .proxy(ProxySelector.getDefault())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        return http;
    }

    // ------------------------------------------------------------------ locations

    public static Path defaultMinecraftDir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            return Paths.get(appData != null ? appData : home, ".minecraft");
        }
        if (os.contains("mac")) return Paths.get(home, "Library", "Application Support", "minecraft");
        return Paths.get(home, ".minecraft");
    }

    /** Evade gets its own game folder so its mods and config never touch the player's normal setup. */
    public static Path defaultGameDir(Path minecraftDir) {
        return minecraftDir.resolve("evade");
    }

    public static Installed readInstalled(Path gameDir) {
        JsonObject o = readMarker(gameDir);
        return o == null ? null : new Installed(str(o, "evade"), str(o, "loader"), str(o, "fabricApi"));
    }

    /** The previous install's marker (evade-install.json), or null. */
    static JsonObject readMarker(Path gameDir) {
        try {
            Path f = gameDir.resolve("evade-install.json");
            if (!Files.exists(f)) return null;
            JsonElement e = JsonParser.parseString(Files.readString(f));
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ release lookup

    /**
     * Looks up what to install. A failure names the source that couldn't be reached (evadeclient.com, Fabric or
     * Modrinth); the optional extras never fail the lookup, they're just left out.
     */
    public Release fetchRelease() throws IOException, InterruptedException {
        return fetchRelease(MC_VERSION);
    }

    /**
     * What to install for Minecraft {@code mc}: Evade's build for it (version.json lists the {@value #MC_VERSION} build
     * at the top, and every other version's under "versions"), and each extra mod's build for {@code mc} on Modrinth.
     */
    public Release fetchRelease(String mc) throws IOException, InterruptedException {
        if (!GameVersions.supported(mc)) throw new IOException("Evade isn't made for Minecraft " + mc);
        JsonObject site;
        try {
            // never a cached copy; signature (when enabled) and never-older checks in ReleaseManifest
            site = ReleaseManifest.fetch(http(), SITE);
        } catch (IOException | RuntimeException e) {
            throw new IOException(e.getMessage() != null && e.getMessage().contains("release list") ? e.getMessage() : "Couldn't reach " + host(SITE), e);
        }
        MsAuth.approved = Boolean.getBoolean("evade.msauth") || "true".equals(str(site, "microsoftSignIn")); // the site's switch
        JsonObject build = buildFor(site, mc);
        tested = testedMods(site, mc);
        if (build == null) throw new IOException("Evade for Minecraft " + mc + " isn't out yet");
        String evadeVersion = str(build, "version"), file0 = ReleaseManifest.safeFile(str(build, "file"));
        String evadeSha = str(build, "sha256");
        if (evadeVersion == null || file0 == null || !ReleaseManifest.sha256(evadeSha))
            throw new IOException(host(SITE) + " sent an incomplete version list");
        String evadeUrl = SITE + "/" + file0 + bust(evadeSha);

        String loader = null;
        try {
            for (JsonElement e : getJson(loaderMeta(mc)).getAsJsonArray()) {
                JsonObject l = e.getAsJsonObject().getAsJsonObject("loader");
                if (l.get("stable").getAsBoolean()) { loader = l.get("version").getAsString(); break; }
            }
        } catch (IOException | RuntimeException e) {
            throw new IOException("Couldn't reach Fabric (" + host(loaderMeta(mc)) + ")", e);
        }
        if (loader == null) throw new IOException("No stable Fabric Loader found for " + mc);

        boolean full = GameVersions.orDefault(mc).full(); // false: Evade is the only mod (1.8.9)
        String query = "?game_versions=" + enc("[\"" + mc + "\"]") + "&loaders=" + enc("[\"fabric\"]");
        JsonObject api = null;
        String apiVersion = null, apiUrl = null, apiSha = null, apiFile = null;
        if (full) try {
            JsonArray versions = getJson(MODRINTH + query).getAsJsonArray();
            for (JsonElement e : versions) {
                JsonObject v = e.getAsJsonObject();
                if ("release".equals(str(v, "version_type"))) { api = v; break; }
            }
            if (api == null && !versions.isEmpty()) api = versions.get(0).getAsJsonObject();
            if (api != null) {
                JsonObject file = null;
                for (JsonElement f : api.getAsJsonArray("files")) {
                    if (f.getAsJsonObject().get("primary").getAsBoolean()) file = f.getAsJsonObject();
                }
                if (file == null) file = api.getAsJsonArray("files").get(0).getAsJsonObject();
                apiVersion = str(api, "version_number");
                apiUrl = str(file, "url");
                apiSha = file.getAsJsonObject("hashes").get("sha512").getAsString();
                apiFile = str(file, "filename");
            }
        } catch (IOException | RuntimeException e) {
            throw new IOException("Couldn't reach Modrinth (Fabric API)", e);
        }
        if (full && (api == null || apiUrl == null || apiFile == null)) throw new IOException("No Fabric API release found for " + mc);

        ModFile voice = null;
        if (full) try { voice = latestOnModrinth("Simple Voice Chat", SVC + query); } catch (Exception e) { /* optional: install without voice chat */ }

        java.util.List<ModFile> perf = full ? modsWithLibraries(PERF, query) : java.util.List.of();
        java.util.List<ModFile> packFeatures = full ? modsWithLibraries(PACK_FEATURES, query) : java.util.List.of();
        java.util.List<ModFile> lightsList = full ? modsWithLibraries(new String[][]{DYNAMIC_LIGHTS}, query) : java.util.List.of();
        // LambDynamicLights only needs Fabric API; anything more (a library we couldn't add) leaves it out.
        ModFile dynamicLights = lightsList.size() == 1 ? lightsList.get(0) : null;

        // Shaders (optional): Iris, the exact Sodium build it asks for, and the shader packs the player can tick (ShaderPacks).
        ModFile iris = null, irisSodium = null, pack = null;
        if (full) try { iris = latestOnModrinth("Iris", "https://api.modrinth.com/v2/project/iris/version" + query); } catch (Exception e) { /* no shaders */ }
        if (iris != null) {
            String sodiumVersion = iris.requiredVersions().get(SODIUM_ID);
            try {
                if (sodiumVersion != null) irisSodium = modFileFromVersion("Sodium", getJson("https://api.modrinth.com/v2/version/" + sodiumVersion).getAsJsonObject());
            } catch (Exception e) { /* fall back below */ }
            if (irisSodium == null) {
                // No exact build named (or it couldn't be fetched): the newest Sodium, which the FPS mods also use.
                for (ModFile f : perf) if (SODIUM_ID.equals(f.projectId())) irisSodium = f;
                if (irisSodium == null) {
                    try { irisSodium = latestOnModrinth("Sodium", "https://api.modrinth.com/v2/project/sodium/version" + query); } catch (Exception e) { /* below */ }
                }
            }
            // Iris can't run without Sodium: no Sodium, no shaders.
            if (irisSodium == null) iris = null;
        }
        // Everyone gets the Sodium build Iris asks for unless the release list names a tested one: Sodium Extra and
        // other add-ons follow that same stable build. (Dec 8 2026: Sodium 0.8.15 came out while Sodium Extra 0.9.5
        // still demanded exactly 0.8.14, so "newest Sodium" stopped the game from starting for players without shaders.)
        if (irisSodium != null && !tested.containsKey("sodium")) {
            final ModFile pinned = irisSodium;
            perf.replaceAll(f -> SODIUM_ID.equals(f.projectId()) ? pinned : f);
        }
        java.util.Map<String, ModFile> shaderPacks = new java.util.LinkedHashMap<>();
        if (iris != null) {
            ModFile ours = evadeShaders(site);
            if (ours != null) shaderPacks.put(ShaderPacks.EVADE.key(), ours);
            for (ShaderPacks.Pack sp : ShaderPacks.ALL) {
                if (sp.ours()) continue;
                try {
                    ModFile f = shaderPackOnModrinth(sp, mc);
                    if (f != null) shaderPacks.put(sp.key(), f);
                } catch (Exception e) { /* Iris still installs; that pack is reported as not available */ }
            }
            pack = shaderPacks.get(ShaderPacks.PHOTON.key());
        }

        // Evade Clips: the Windows .exe on Windows (it finds Java itself), the jar everywhere else.
        String clipsVersion = null, clipsUrl = null, clipsSha = null, ffUrl = null, ffSha = null;
        if (site.has("clips") && site.get("clips").isJsonObject()) {
            JsonObject c = site.getAsJsonObject("clips");
            clipsVersion = str(c, "version");
            JsonObject pick = WINDOWS && c.has("windows") ? c.getAsJsonObject("windows") : c.getAsJsonObject("jar");
            String cf = pick == null ? null : ReleaseManifest.safeFile(str(pick, "file"));
            if (cf != null && ReleaseManifest.sha256(str(pick, "sha256"))) { clipsSha = str(pick, "sha256"); clipsUrl = SITE + "/" + cf + bust(clipsSha); }
            if (WINDOWS && c.has("ffmpeg") && c.get("ffmpeg").isJsonObject()) {
                JsonObject f = c.getAsJsonObject("ffmpeg");
                ffUrl = str(f, "url");
                // A pinned build's SHA-256 in the release list; else (older lists) the URL of the builder's own checksum.
                ffSha = ReleaseManifest.sha256(str(f, "sha256")) ? str(f, "sha256").strip() : str(f, "sha256url");
            }
        }
        // Optional extras (off by default): each group is only offered when all its mods and their libraries were found.
        java.util.Map<String, java.util.List<ModFile>> optional = new java.util.LinkedHashMap<>();
        if (full) for (OptionalMods.Group g : OptionalMods.GROUPS) {
            java.util.List<ModFile> files = modsWithLibraries(g.mods(), query, g.newest());
            Set<String> got = new HashSet<>();
            for (ModFile f : files) got.add(f.name());
            boolean all = true;
            for (String[] m : g.mods()) all &= got.contains(m[1]);
            if (all && !files.isEmpty()) optional.put(g.key(), files);
        }
        return new Release(evadeVersion, evadeUrl, evadeSha, loader, apiVersion, apiUrl, apiSha, apiFile, voice, perf,
                clipsVersion, clipsUrl, clipsSha, ffUrl, ffSha, iris, irisSodium, pack, packFeatures, dynamicLights, optional, shaderPacks, mc);
    }

    /**
     * Evade's build for {@code mc} in version.json: the top level for {@value #MC_VERSION} (as every launcher before
     * versions expects), {@code "versions": {"26.3": {"version", "file", "sha256"}}} for the others. Null when the
     * site doesn't list one.
     */
    static JsonObject buildFor(JsonObject site, String mc) {
        String top = str(site, "minecraft");
        if (mc.equals(top != null ? top : MC_VERSION)) return site;
        if (site.has("versions") && site.get("versions").isJsonObject()) {
            JsonElement e = site.getAsJsonObject("versions").get(mc);
            if (e != null && e.isJsonObject()) return e.getAsJsonObject();
        }
        return null;
    }

    /**
     * Evade Shaders as version.json lists it ({@code "shaders":{"evade":{"file","version","sha256"}}}), or null when it
     * isn't listed (an older site) or the entry is incomplete. Downloaded from evadeclient.com with a query naming its
     * checksum, so no cache serves an older build; installed as "Evade Shaders v&lt;version&gt;.zip". The checksum is
     * SHA-256 (see {@link #hashAlgo}).
     */
    static ModFile evadeShaders(JsonObject site) {
        try {
            if (site == null || !site.has("shaders") || !site.get("shaders").isJsonObject()) return null;
            JsonObject sh = site.getAsJsonObject("shaders");
            if (!sh.has("evade") || !sh.get("evade").isJsonObject()) return null;
            JsonObject e = sh.getAsJsonObject("evade");
            String file = str(e, "file"), version = str(e, "version"), sha = str(e, "sha256");
            if (file == null || version == null || sha == null || !sha.matches("[0-9a-fA-F]{64}")) return null;
            if (ReleaseManifest.safeFile(file) == null) return null;
            String name = ShaderPacks.EVADE.name() + " v" + version.strip() + ".zip";
            if (!plainName(name)) return null;
            return new ModFile(ShaderPacks.EVADE.name(), version.strip(), SITE + "/" + file + bust(sha), sha.toLowerCase(Locale.ROOT), name,
                    null, java.util.List.of(), java.util.Map.of());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** The hash a checksum is: SHA-256 for 64 hex digits (Evade's own files), SHA-512 otherwise (Modrinth's). */
    static String hashAlgo(String hex) {
        return hex != null && hex.length() == 64 ? "SHA-256" : "SHA-512";
    }

    /**
     * A shader pack's newest release for this Minecraft version with the Iris loader (the newest beta when there's no
     * release), or null. For a pack published as one version per edition, only that edition's versions count.
     */
    ModFile shaderPackOnModrinth(ShaderPacks.Pack sp) throws IOException, InterruptedException {
        return shaderPackOnModrinth(sp, MC_VERSION);
    }

    ModFile shaderPackOnModrinth(ShaderPacks.Pack sp, String mc) throws IOException, InterruptedException {
        JsonArray versions = getJson("https://api.modrinth.com/v2/project/" + sp.slug() + "/version?game_versions="
                + enc("[\"" + mc + "\"]") + "&loaders=" + enc("[\"iris\"]")).getAsJsonArray();
        JsonObject pick = null, any = null;
        for (JsonElement e : versions) {
            JsonObject v = e.getAsJsonObject();
            if (sp.variant() != null && !isEdition(v, sp.variant())) continue;
            if (any == null) any = v;
            if ("release".equals(str(v, "version_type"))) { pick = v; break; }
        }
        if (pick == null) pick = any;
        return pick == null ? null : modFileFromVersion(sp.name(), pick);
    }

    /** Whether a Modrinth version is the {@code edition} one ("... 2.02 Medium", file "... v2.02 Medium.zip"). */
    static boolean isEdition(JsonObject v, String edition) {
        String e = lower(edition), name = str(v, "name") == null ? "" : lower(str(v, "name").strip());
        if (name.endsWith(" " + e)) return true;
        if (v.has("files") && v.get("files").isJsonArray()) {
            for (JsonElement f : v.getAsJsonArray("files")) {
                String fn = f.isJsonObject() ? str(f.getAsJsonObject(), "filename") : null;
                if (fn != null && lower(fn).endsWith(" " + e + ".zip")) return true;
            }
        }
        return false;
    }

    /**
     * The newest build of each listed mod for this Minecraft version, plus the libraries they need (e.g. Cloth Config
     * for MoreCulling), resolved from Modrinth's dependency lists. A mod with no build is skipped, and so is one whose
     * library couldn't be found: Minecraft refuses to start when a required library is missing.
     */
    private java.util.List<ModFile> modsWithLibraries(String[][] list, String query) {
        return modsWithLibraries(list, query, false);
    }

    /** {@code newest}: the listed mods' newest build even when it's an alpha or beta (their libraries still prefer releases). */
    private java.util.List<ModFile> modsWithLibraries(String[][] list, String query, boolean newest) {
        java.util.List<ModFile> out = new java.util.ArrayList<>();
        for (String[] m : list) {
            try {
                String url = "https://api.modrinth.com/v2/project/" + m[0] + "/version" + query;
                ModFile f = newest ? newestOnModrinth(m[1], url) : latestOnModrinth(m[1], url);
                if (f != null) out.add(f);
            } catch (Exception e) { /* optional: skip that one */ }
        }
        Set<String> have = new HashSet<>(), missing = new HashSet<>();
        for (ModFile f : out) have.add(f.projectId());
        for (int i = 0; i < out.size(); i++) {
            for (String dep : out.get(i).requires()) {
                if (dep == null || dep.equals(FABRIC_API_ID) || have.contains(dep) || missing.contains(dep)) continue;
                try {
                    String title = str(getJson("https://api.modrinth.com/v2/project/" + dep).getAsJsonObject(), "title");
                    ModFile lib = latestOnModrinth(title != null ? title : dep, "https://api.modrinth.com/v2/project/" + dep + "/version" + query);
                    if (lib != null) { out.add(lib); have.add(dep); } else missing.add(dep);
                } catch (Exception e) {
                    missing.add(dep);
                }
            }
        }
        for (boolean changed = true; changed; ) {
            Set<String> ids = new HashSet<>();
            for (ModFile f : out) ids.add(f.projectId());
            changed = out.removeIf(f -> f.requires().stream().anyMatch(d -> d != null && !d.equals(FABRIC_API_ID) && !ids.contains(d)));
        }
        return out;
    }

    /**
     * The builds of other people's mods that Evade's in-game test suite last passed with, per project slug (from the
     * release list's "testedMods" for this Minecraft version). Empty when the list has none (older lists).
     */
    private volatile java.util.Map<String, String> tested = java.util.Map.of();

    /** {@code site.testedMods[mc]} as slug -> Modrinth version number (only plain, safe strings are kept). */
    static java.util.Map<String, String> testedMods(JsonObject site, String mc) {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        try {
            if (site == null || !site.has("testedMods") || !site.get("testedMods").isJsonObject()) return out;
            JsonObject all = site.getAsJsonObject("testedMods");
            if (!all.has(mc) || !all.get(mc).isJsonObject()) return out;
            for (var e : all.getAsJsonObject(mc).entrySet()) {
                if (!e.getValue().isJsonPrimitive()) continue;
                String v = e.getValue().getAsString();
                if (e.getKey().matches("[a-z0-9_-]{1,64}") && v.length() <= 100) out.put(e.getKey(), v);
            }
        } catch (RuntimeException ignored) {
            // a malformed entry only means nothing is pinned
        }
        return out;
    }

    /** The slug in a Modrinth "project/<slug>/version" URL, or null. */
    static String slugOf(String url) {
        int a = url == null ? -1 : url.indexOf("/project/");
        if (a < 0) return null;
        int b = url.indexOf('/', a + 9);
        return b < 0 ? null : url.substring(a + 9, b);
    }

    /**
     * The build Evade was tested with for this Minecraft version when Modrinth still lists it, else the newest release
     * (falling back to the newest beta), or null if there's none. A brand-new release of Sodium or another FPS mod
     * reaches players only after Evade's tests have passed with it and the release list names it.
     */
    ModFile latestOnModrinth(String name, String url) throws IOException, InterruptedException {
        JsonArray versions = getJson(url).getAsJsonArray();
        JsonObject pick = null;
        String want = tested.get(String.valueOf(slugOf(url)));
        if (want != null) {
            for (JsonElement e : versions) {
                JsonObject v = e.getAsJsonObject();
                if (want.equals(str(v, "version_number"))) { pick = v; break; }
            }
        }
        if (pick == null) for (JsonElement e : versions) {
            JsonObject v = e.getAsJsonObject();
            if ("release".equals(str(v, "version_type"))) { pick = v; break; }
        }
        if (pick == null && !versions.isEmpty()) pick = versions.get(0).getAsJsonObject();
        if (pick == null) return null;
        return modFileFromVersion(name, pick);
    }

    /** The newest build for this Minecraft version, whatever its type (Modrinth lists newest first), or null. */
    ModFile newestOnModrinth(String name, String url) throws IOException, InterruptedException {
        JsonArray versions = getJson(url).getAsJsonArray();
        return versions.isEmpty() ? null : modFileFromVersion(name, versions.get(0).getAsJsonObject());
    }

    /** A Modrinth version object as a ModFile: primary file, hash, and the projects (and exact versions) it requires. */
    static ModFile modFileFromVersion(String name, JsonObject pick) {
        JsonObject file = null;
        for (JsonElement f : pick.getAsJsonArray("files")) if (f.getAsJsonObject().get("primary").getAsBoolean()) file = f.getAsJsonObject();
        if (file == null) file = pick.getAsJsonArray("files").get(0).getAsJsonObject();
        java.util.List<String> requires = new java.util.ArrayList<>();
        java.util.Map<String, String> versions = new java.util.HashMap<>();
        for (JsonElement d : pick.getAsJsonArray("dependencies")) {
            JsonObject dep = d.getAsJsonObject();
            if (!"required".equals(str(dep, "dependency_type")) || str(dep, "project_id") == null) continue;
            requires.add(str(dep, "project_id"));
            if (str(dep, "version_id") != null) versions.put(str(dep, "project_id"), str(dep, "version_id"));
        }
        return new ModFile(name, str(pick, "version_number"), str(file, "url"),
                file.getAsJsonObject("hashes").get("sha512").getAsString(), str(file, "filename"), str(pick, "project_id"), requires, versions);
    }

    // ------------------------------------------------------------------ install

    static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    /** Where Evade Clips keeps its settings (and where it records its install location for Evade Client). */
    public static Path clipsDataDir() {
        String override = System.getProperty("evade.clipsData");
        if (override != null) return Paths.get(override);
        if (WINDOWS && System.getenv("APPDATA") != null) return Paths.get(System.getenv("APPDATA"), "EvadeClips");
        return Paths.get(System.getProperty("user.home"), ".evade-clips");
    }

    /** Where the Evade Clips app itself is installed. */
    public static Path clipsAppDir() {
        String override = System.getProperty("evade.clipsApp");
        if (override != null) return Paths.get(override);
        if (WINDOWS && System.getenv("LOCALAPPDATA") != null) return Paths.get(System.getenv("LOCALAPPDATA"), "Programs", "Evade Clips");
        return clipsDataDir().resolve("app");
    }

    /** True when ffmpeg is already where the built-in Evade Clips looks (its data folder or the old separate app's). */
    static boolean ffmpegPresent() {
        String exe = WINDOWS ? "ffmpeg.exe" : "ffmpeg";
        for (Path d : new Path[]{clipsDataDir().resolve("ffmpeg").resolve("bin"), clipsDataDir().resolve("ffmpeg"),
                clipsAppDir().resolve("ffmpeg").resolve("bin"), clipsAppDir().resolve("ffmpeg")})
            if (net.evadeclient.clips.core.Ffmpeg.works(d.resolve(exe))) return true;
        return false;
    }

    /**
     * Evade Clips is built into the launcher now, so installing it only means getting ffmpeg (Windows; it records
     * and edits the video) into Clips' data folder, where the app finds it. Skipped when it's already there. A failed
     * or stalled download is reported but harmless: Clips offers the download itself when it's opened.
     */
    void ensureFfmpeg(Release r, Progress p) throws Exception {
        if (!WINDOWS || r.ffmpegUrl() == null || ffmpegPresent()) return;
        Path bin = clipsDataDir().resolve("ffmpeg").resolve("bin");
        Files.createDirectories(bin);
        Path zip = bin.resolveSibling("ffmpeg-download.zip");
        try {
            p.update(0.9, "Downloading ffmpeg for Evade Clips (records and edits video)");
            String expected = ffmpegSha(r.ffmpegShaUrl());
            download(r.ffmpegUrl(), zip, expected, "SHA-256", 0.9, 0.96, p, "Downloading ffmpeg");
            unzipFfmpeg(zip, bin);
        } finally {
            try { Files.deleteIfExists(zip); Files.deleteIfExists(zip.resolveSibling(zip.getFileName() + ".part")); } catch (Exception ignored) {}
        }
    }

    /**
     * The SHA-256 ffmpeg's zip must have: the pinned one from the release list, or (older lists) the one the builder
     * publishes at that URL. No checksum, no install: never fetched unchecked.
     */
    private String ffmpegSha(String pinnedOrUrl) throws IOException, InterruptedException {
        if (pinnedOrUrl == null || pinnedOrUrl.isBlank()) throw new IOException("No checksum is listed for ffmpeg, so it wasn't downloaded");
        if (ReleaseManifest.sha256(pinnedOrUrl)) return pinnedOrUrl.strip();
        if (!pinnedOrUrl.startsWith("https://")) throw new IOException("ffmpeg's checksum address isn't https");
        HttpResponse<String> sha = http().send(request(pinnedOrUrl), HttpResponse.BodyHandlers.ofString());
        String first = sha.statusCode() == 200 ? sha.body().strip().split("\\s+")[0] : "";
        if (!ReleaseManifest.sha256(first)) throw new IOException("ffmpeg's checksum couldn't be fetched, so ffmpeg wasn't downloaded");
        return first;
    }

    /** Pulls ffmpeg.exe and ffprobe.exe out of an ffmpeg build zip (whatever folder they're in). */
    static void unzipFfmpeg(Path zip, Path binDir) throws IOException {
        Files.createDirectories(binDir);
        int found = 0;
        try (var z = new java.util.zip.ZipInputStream(Files.newInputStream(zip))) {
            java.util.zip.ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String name = e.getName().replace('\\', '/');
                String file = name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (!e.isDirectory() && (file.equals("ffmpeg.exe") || file.equals("ffprobe.exe"))) {
                    net.evadeclient.clips.core.Ffmpeg.extract(z, binDir.resolve(file));
                    found++;
                }
            }
        }
        if (found < 2) throw new IOException("The ffmpeg download didn't contain ffmpeg.exe and ffprobe.exe");
    }

    /**
     * Installs or updates Evade Client. Everything is downloaded and checked into a staging folder before the mods
     * folder is touched, so a failed download leaves the working install as it was.
     *
     * @return what was left out (extras that couldn't be downloaded or aren't available right now), for the player
     */
    public List<String> install(Options o, Release r, Progress p) throws Exception {
        // An instance stays on the Minecraft it was made for: never put another version's mods in it.
        if (!o.minecraft().equals(r.minecraft()))
            throw new IOException("This instance is for Minecraft " + o.minecraft() + ", not " + r.minecraft());
        Path mc = o.minecraftDir();
        Path game = o.gameDir();
        Path mods = game.resolve("mods");
        Files.createDirectories(mc);
        Files.createDirectories(mods);
        List<String> skipped = new ArrayList<>();
        JsonObject prev = readMarker(game);

        // 1. Fabric's version file for the launcher (fetched now, written once the mods are in place).
        p.update(0.05, "Setting up Fabric Loader " + r.loaderVersion());
        JsonObject profile;
        try {
            profile = getJson(loaderMeta(r.minecraft()) + "/" + r.loaderVersion() + "/profile/json").getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            throw new IOException("Couldn't reach Fabric (" + host(loaderMeta(r.minecraft())) + ")", e);
        }
        String versionId = versionId(r.minecraft());
        profile.addProperty("id", versionId);

        Path staging = game.resolve(".evade-staging");
        try {
            deleteTree(staging);
            Files.createDirectories(staging);
            Path aside = staging.resolve("old");

            // 2. Fabric API and Evade Client: both downloaded and hash-checked first, then swapped in together.
            List<Path> core = new ArrayList<>();
            if (r.fabricApiUrl() != null) {
                Path api = staging.resolve(safeName(r.fabricApiFile()));
                p.update(0.15, "Downloading Fabric API " + r.fabricApiVersion());
                download(r.fabricApiUrl(), api, r.fabricApiSha512(), "SHA-512", 0.15, 0.55, p);
                core.add(api);
            }
            Path evade = staging.resolve(safeName("evade-client-" + r.evadeVersion() + ".jar"));
            p.update(0.55, "Downloading Evade Client v" + r.evadeVersion());
            download(r.evadeUrl(), evade, r.evadeSha256(), "SHA-256", 0.55, 0.75, p);
            core.add(evade);
            swapIn(mods, aside, core, n -> n.startsWith("evade-client") || n.startsWith("fabric-api"));
            Set<String> placed = new HashSet<>();
            for (Path f : core) placed.add(lower(f.getFileName().toString()));

            Path versionDir = mc.resolve("versions").resolve(versionId);
            Files.createDirectories(versionDir);
            writeAtomic(versionDir.resolve(versionId + ".json"), GSON.toJson(profile));
            // Some launchers expect a jar next to the json even though inheritsFrom supplies the real one.
            Path stub = versionDir.resolve(versionId + ".jar");
            if (!Files.exists(stub)) Files.write(stub, new byte[0]);

            // 3. Extras: FPS mods, shaders and voice chat (each optional; a failure never stops the install).
            JsonObject marker = installExtras(o, r, game, mods, staging, aside, prev, placed, skipped, p);

            // 4. Carry over the player's settings and server list the first time.
            if (o.copySettings()) {
                p.update(0.83, "Copying your settings");
                // 1.8.9 writes its options another way (key numbers, not names): only the server list carries over.
                for (String f : GameVersions.orDefault(o.minecraft()).full() ? new String[]{"options.txt", "servers.dat"} : new String[]{"servers.dat"}) {
                    Path src = mc.resolve(f), dst = game.resolve(f);
                    if (Files.exists(src) && !Files.exists(dst)) Files.copy(src, dst);
                }
            }

            // 5. Evade Clips is built into the launcher: it only needs ffmpeg (Windows). Optional: reported, not fatal.
            String clips = prev != null ? str(prev, "clips") : null;
            if (o.installClips()) {
                try {
                    ensureFfmpeg(r, p);
                } catch (InterruptedException e) {
                    throw e;
                } catch (Exception e) {
                    System.err.println("ffmpeg: " + e.getMessage());
                    skipped.add("ffmpeg for Evade Clips (Clips downloads it when you open it)");
                }
            }

            marker.addProperty("evade", r.evadeVersion());
            marker.addProperty("loader", r.loaderVersion());
            marker.addProperty("fabricApi", r.fabricApiVersion());
            marker.addProperty("minecraft", r.minecraft());
            marker.addProperty("installedAt", Instant.now().toString());
            if (clips != null) marker.addProperty("clips", clips);
            writeAtomic(game.resolve("evade-install.json"), GSON.toJson(marker));

            // 6. Launcher profile.
            p.update(0.97, "Adding the Evade Client profile");
            writeProfiles(o);
            // 7. Windows: run Minecraft's Java on the fast graphics card (laptops often default to the weak one).
            // Its own switch in Settings > Launcher ("Faster graphics card"); turning it off removes what Evade set.
            if (WINDOWS && Launcher.loadSettings().preferGpu) preferHighPerformanceGpu(mc);
        } finally {
            try { deleteTree(staging); } catch (Exception ignored) {}
        }
        p.update(1.0, "Done");
        return skipped;
    }

    /**
     * FPS mods, shaders (Iris, its Sodium and the shader pack) and voice chat. All are downloaded first; then each one
     * that arrived replaces its old copy, one that didn't keeps its old copy, anything whose required mods are missing
     * is left out (Minecraft won't start otherwise), and extras the player turned off are removed. An option that's on
     * but can't be installed right now keeps what's already there.
     *
     * @return the install marker so far: which files were added, for which option and project, and the shader pack
     */
    private JsonObject installExtras(Options o, Release r, Path game, Path mods, Path staging, Path aside, JsonObject prev,
                                     Set<String> placed, List<String> skipped, Progress p) throws Exception {
        // What the last install added.
        Set<String> prevAdded = new HashSet<>();
        Map<String, String> prevGroup = new HashMap<>(), prevByProject = new HashMap<>();
        if (prev != null) {
            if (prev.has("addedFiles") && prev.get("addedFiles").isJsonArray()) {
                for (JsonElement f : prev.getAsJsonArray("addedFiles")) {
                    String n = f.isJsonPrimitive() ? f.getAsString() : null;
                    if (plainName(n) && lower(n).endsWith(".jar")) prevAdded.add(lower(n));
                }
            }
            if (prev.has("addedGroups") && prev.get("addedGroups").isJsonObject()) {
                for (var e : prev.getAsJsonObject("addedGroups").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) prevGroup.put(lower(e.getKey()), e.getValue().getAsString());
                }
            }
            if (prev.has("addedProjects") && prev.get("addedProjects").isJsonObject()) {
                for (var e : prev.getAsJsonObject("addedProjects").entrySet()) {
                    String n = e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : null;
                    if (plainName(n)) prevByProject.put(e.getKey(), n);
                }
            }
        }

        List<ModFile> perfList = r.performance() == null ? List.of() : r.performance();
        ModFile perfSodium = null;
        for (ModFile f : perfList) if (SODIUM_ID.equals(f.projectId())) perfSodium = f;
        boolean perfOn = o.performanceMods(), voiceOn = o.voiceChat(), shadersOn = o.shaders();
        boolean perfAvail = !perfList.isEmpty(), voiceAvail = r.voiceChat() != null;
        List<ModFile> packList = r.packFeatures() == null ? List.of() : r.packFeatures();
        boolean packsOn = o.packFeatures(), lightsOn = o.dynamicLights();
        boolean packsAvail = !packList.isEmpty(), lightsAvail = r.dynamicLights() != null;
        if (packsOn && !packsAvail) skipped.add("Resource pack features aren't available right now");
        if (lightsOn && !lightsAvail) skipped.add("Dynamic lights aren't available right now");
        ModFile irisSodium = r.irisSodium() != null ? r.irisSodium() : perfOn ? perfSodium : null;
        boolean shadersGo = shadersOn && r.iris() != null && irisSodium != null;
        if (perfOn && !perfAvail) skipped.add("FPS mods aren't available right now");
        if (voiceOn && !voiceAvail) skipped.add("Voice chat isn't available right now");
        if (shadersOn && r.iris() == null) skipped.add("Shaders aren't available right now");
        else if (shadersOn && irisSodium == null) skipped.add("Shaders skipped: Sodium could not be found");

        // Options that are on but can't be installed this time keep what's already there.
        Set<String> keepGroups = new HashSet<>();
        if (perfOn && !perfAvail) keepGroups.add(PERF_GROUP);
        if (voiceOn && !voiceAvail) keepGroups.add(VOICE_GROUP);
        if (shadersOn && !shadersGo) keepGroups.add(SHADERS_GROUP);
        if (packsOn && !packsAvail) keepGroups.add(PACKS_GROUP);
        if (lightsOn && !lightsAvail) keepGroups.add(LIGHTS_GROUP);

        List<Extra> wanted = new ArrayList<>();
        if (perfOn) for (ModFile f : perfList) wanted.add(new Extra(f, PERF_GROUP));
        if (shadersGo) {
            // Iris needs one exact Sodium build: it takes the place of the latest Sodium.
            wanted.removeIf(e -> SODIUM_ID.equals(e.file().projectId()));
            wanted.add(new Extra(irisSodium, SHADERS_GROUP));
            wanted.add(new Extra(r.iris(), SHADERS_GROUP));
        } else if (keepGroups.contains(SHADERS_GROUP) && anyJar(mods, "iris")) {
            // The installed Iris stays, so its Sodium does too (a newer Sodium could be one it doesn't support).
            wanted.removeIf(e -> SODIUM_ID.equals(e.file().projectId()));
        }
        if (voiceOn && voiceAvail) wanted.add(new Extra(r.voiceChat(), VOICE_GROUP));
        if (packsOn) for (ModFile f : packList) wanted.add(new Extra(f, PACKS_GROUP));
        if (lightsOn && lightsAvail) wanted.add(new Extra(r.dynamicLights(), LIGHTS_GROUP));
        // Optional extras: a group that's on but not available this time keeps what it installed before.
        for (OptionalMods.Group gr : OptionalMods.GROUPS) {
            if (!o.optional().contains(gr.key())) continue;
            List<ModFile> files = r.optional() == null ? null : r.optional().get(gr.key());
            if (files == null || files.isEmpty()) {
                skipped.add(gr.label() + " isn't available right now");
                keepGroups.add(gr.group());
                continue;
            }
            for (ModFile f : files) wanted.add(new Extra(f, gr.group()));
        }
        Set<String> seen = new HashSet<>();
        wanted.removeIf(e -> e.file().projectId() != null && !seen.add(e.file().projectId()));
        Map<String, String> names = new HashMap<>();
        names.put(SODIUM_ID, "Sodium");
        for (Extra e : wanted) if (e.file().projectId() != null) names.put(e.file().projectId(), e.file().name());

        // A. Download everything into staging.
        int packCount = 0;
        if (shadersGo) for (String k : o.shaderPacks()) if (r.shaderPacks().containsKey(k)) packCount++;
        int total = wanted.size() + packCount, idx = 0;
        Map<Extra, Path> fetched = new LinkedHashMap<>();
        List<Extra> failed = new ArrayList<>();
        for (Extra e : wanted) {
            ModFile f = e.file();
            double a = 0.75 + 0.08 * idx / Math.max(1, total), b = 0.75 + 0.08 * (idx + 1) / Math.max(1, total);
            idx++;
            p.update(a, "Downloading " + f.name() + " " + f.version());
            try {
                Path dir = staging.resolve("extra-" + idx);
                Files.createDirectories(dir);
                Path s = dir.resolve(safeName(f.filename()));
                download(f.url(), s, f.sha512(), "SHA-512", a, b, p);
                fetched.put(e, s);
            } catch (InterruptedException ex) {
                throw ex;
            } catch (Exception ex) {
                failed.add(e);
            }
        }

        // A2. A mod whose fabric.mod.json won't accept the build of another mod downloaded with it would stop the game
        //     (Dec 8 2026: Sodium Extra 0.9.5 accepts only Sodium 0.8.14, and Sodium 0.8.15 came out). Leave it out and
        //     say so; a later Play brings it back once it has a build that matches.
        Map<Path, Extra> byStaged = new HashMap<>();
        List<ModChecks.Meta> stagedMetas = new ArrayList<>();
        for (var en : fetched.entrySet()) {
            ModChecks.Meta m = ModChecks.read(en.getValue());
            if (m == null) continue;
            stagedMetas.add(m);
            byStaged.put(en.getValue(), en.getKey());
        }
        for (ModChecks.Meta[] c : ModChecks.versionClashes(stagedMetas)) {
            Extra e = byStaged.get(c[0].file());
            if (e == null || fetched.remove(e) == null) continue;
            skipped.add(e.file().name() + " skipped: it doesn't work with " + c[1].name() + " " + ModChecks.shortVersion(c[1].version()) + " yet");
        }

        // B. What failed keeps its old copy (an older version beats none). Then leave out anything whose required
        //    mods won't be there.
        Set<String> keep = new HashSet<>();
        Map<Extra, List<Path>> kept = new LinkedHashMap<>();
        for (Extra e : failed) {
            List<Path> old = oldCopies(mods, e.file(), placed, keep, prevByProject);
            kept.put(e, old);
            for (Path q : old) keep.add(lower(q.getFileName().toString()));
        }
        Set<String> present = new HashSet<>();
        present.add(FABRIC_API_ID);
        for (Extra e : fetched.keySet()) present.add(e.file().projectId());
        for (var en : kept.entrySet()) if (!en.getValue().isEmpty()) present.add(en.getKey().file().projectId());
        Set<Extra> dropped = new HashSet<>();
        Set<String> causes = new HashSet<>();
        for (boolean changed = true; changed; ) {
            changed = false;
            List<Extra> candidates = new ArrayList<>(fetched.keySet());
            for (var en : kept.entrySet()) if (!en.getValue().isEmpty() && !dropped.contains(en.getKey())) candidates.add(en.getKey());
            for (Extra e : candidates) {
                String need = null;
                for (String d : e.file().requires()) if (d != null && !present.contains(d)) { need = d; break; }
                if (need == null) continue;
                changed = true;
                dropped.add(e);
                present.remove(e.file().projectId());
                fetched.remove(e);
                List<Path> old = kept.remove(e);
                if (old != null) for (Path q : old) keep.remove(lower(q.getFileName().toString()));
                causes.add(need);
                skipped.add(e.file().name() + " skipped: it needs " + names.getOrDefault(need, "a mod") + ", which couldn't be downloaded");
            }
        }

        // C. Swap in what arrived.
        JsonArray added = new JsonArray();
        JsonObject groups = new JsonObject(), projects = new JsonObject();
        List<String> perfNames = new ArrayList<>(), packNames = new ArrayList<>();
        Map<String, List<String>> optionalNames = new LinkedHashMap<>();
        String voiceVersion = "", lightsVersion = "";
        boolean irisReady = false;
        Set<Extra> swapFailed = new HashSet<>();
        for (var en : fetched.entrySet()) {
            ModFile f = en.getKey().file();
            String name = en.getValue().getFileName().toString();
            try {
                swapIn(mods, aside, List.of(en.getValue()), n -> isOldCopy(n, f, placed, keep, prevByProject));
            } catch (IOException ex) {
                // Couldn't replace it (the swap put the old files back): keep what's there.
                List<Path> old = oldCopies(mods, f, placed, keep, prevByProject);
                kept.put(en.getKey(), old);
                swapFailed.add(en.getKey());
                for (Path q : old) keep.add(lower(q.getFileName().toString()));
                continue;
            }
            placed.add(lower(name));
            record(added, groups, projects, name, en.getKey().group(), f.projectId());
            if (en.getKey().group().equals(VOICE_GROUP)) voiceVersion = f.version();
            else if (en.getKey().group().equals(PERF_GROUP)) perfNames.add(f.name() + " " + f.version());
            else if (en.getKey().group().equals(PACKS_GROUP)) packNames.add(f.name() + " " + f.version());
            else if (en.getKey().group().equals(LIGHTS_GROUP)) lightsVersion = f.version();
            else if (OptionalMods.byGroup(en.getKey().group()) != null)
                optionalNames.computeIfAbsent(en.getKey().group().substring(2), k -> new ArrayList<>()).add(f.name() + " " + f.version());
            if (r.iris() != null && f.projectId() != null && f.projectId().equals(r.iris().projectId())) irisReady = true;
        }
        for (var en : kept.entrySet()) {
            ModFile f = en.getKey().file();
            List<Path> old = en.getValue();
            // A library whose absence already took a mod down was reported with that mod.
            boolean library = KNOWN.stream().noneMatch(k -> k[1].equals(f.name()));
            if (!(old.isEmpty() && library && causes.contains(f.projectId()))) {
                skipped.add(f.name() + (!old.isEmpty() ? " wasn't updated (kept the old one)"
                        : swapFailed.contains(en.getKey()) ? " couldn't be installed" : " couldn't be downloaded"));
            }
            for (Path q : old) record(added, groups, projects, q.getFileName().toString(), en.getKey().group(), f.projectId());
            if (!old.isEmpty() && en.getKey().group().equals(VOICE_GROUP) && prev != null && str(prev, "voiceChat") != null) voiceVersion = str(prev, "voiceChat");
            if (!old.isEmpty() && r.iris() != null && f.projectId() != null && f.projectId().equals(r.iris().projectId())) irisReady = true;
        }

        // D. Remove our extras that are no longer wanted (turned off, superseded, or left out above). The player's own
        //    mods are never touched.
        Map<String, String> projectOf = new HashMap<>();
        for (var e : prevByProject.entrySet()) projectOf.put(lower(e.getValue()), e.getKey());
        List<Path> leftovers = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(mods)) {
            for (Path q : ds) leftovers.add(q);
        }
        for (Path q : leftovers) {
            String n = q.getFileName().toString(), l = lower(n);
            if (!l.endsWith(".jar") || !Files.isRegularFile(q) || placed.contains(l) || keep.contains(l)) continue;
            String[] owner = knownOwner(l);
            if (owner == null && !prevAdded.contains(l)) continue;
            String group = prevGroup.getOrDefault(l, groupOf(owner));
            boolean sodium = owner != null && owner[1].equals("Sodium");
            if (keepGroups.contains(group) || (sodium && (keepGroups.contains(PERF_GROUP) || keepGroups.contains(SHADERS_GROUP)))) {
                record(added, groups, projects, n, group, projectOf.get(l));
                if (group.equals(VOICE_GROUP) && prev != null && str(prev, "voiceChat") != null) voiceVersion = str(prev, "voiceChat");
                if (owner != null && owner[1].equals("Iris")) irisReady = true;
                continue;
            }
            try {
                Files.deleteIfExists(q);
            } catch (IOException ex) {
                skipped.add("An old copy of " + (owner != null ? owner[1] : n) + " couldn't be removed");
            }
        }

        // E. Shader packs: the ticked ones into shaderpacks/, from Modrinth. Unticked ones Evade added are removed; the
        //    player's own packs are never touched.
        JsonObject packRecord = installShaderPacks(o, r, game, staging, prev, shadersOn, shadersGo && irisReady, skipped, idx, total, p);
        String packVersion = packSummary(packRecord, shadersGo && irisReady);

        JsonObject marker = new JsonObject();
        marker.addProperty("voiceChat", voiceVersion);
        marker.addProperty("performanceMods", String.join(", ", perfNames));
        marker.addProperty("packFeatures", String.join(", ", packNames));
        marker.addProperty("dynamicLights", lightsVersion);
        JsonObject optional = new JsonObject();
        for (var e : optionalNames.entrySet()) optional.addProperty(e.getKey(), String.join(", ", e.getValue()));
        // A group kept as it was (on, but not available this time) keeps its record.
        if (prev != null && prev.has("optional") && prev.get("optional").isJsonObject()) {
            for (var e : prev.getAsJsonObject("optional").entrySet()) {
                if (!optional.has(e.getKey()) && keepGroups.contains("x-" + e.getKey()) && e.getValue().isJsonPrimitive()) optional.add(e.getKey(), e.getValue());
            }
        }
        marker.add("optional", optional);
        marker.addProperty("shaders", packVersion);
        marker.add("shaderPacks", packRecord);
        // Older launchers only know these two: they keep managing Photon and Complementary Reimagined after a downgrade.
        String photonFile = packFile(packRecord, ShaderPacks.PHOTON.key()), lightFile = packFile(packRecord, ShaderPacks.REIMAGINED.key());
        if (photonFile != null) marker.addProperty("shaderPackFile", photonFile);
        if (lightFile != null) marker.addProperty("lightPackFile", lightFile);
        marker.add("addedFiles", added);
        marker.add("addedGroups", groups);
        marker.add("addedProjects", projects);
        return marker;
    }

    private static void record(JsonArray added, JsonObject groups, JsonObject projects, String file, String group, String projectId) {
        for (JsonElement e : added) if (e.getAsString().equalsIgnoreCase(file)) return;
        added.add(file);
        groups.addProperty(file, group);
        if (projectId != null && !projects.has(projectId)) projects.addProperty(projectId, file);
    }

    /** Jars in mods/ that are older copies of f (not ones placed or kept in this run). */
    private static List<Path> oldCopies(Path mods, ModFile f, Set<String> placed, Set<String> keep, Map<String, String> prevByProject) throws IOException {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(mods)) {
            for (Path q : ds) if (Files.isRegularFile(q) && isOldCopy(q.getFileName().toString(), f, placed, keep, prevByProject)) out.add(q);
        }
        return out;
    }

    /**
     * Whether the jar called {@code name} is another copy of f: same file name, the file the last install added for f's
     * project, the same name stem before the version, or a known prefix of f's.
     */
    private static boolean isOldCopy(String name, ModFile f, Set<String> placed, Set<String> keep, Map<String, String> prevByProject) {
        String l = lower(name);
        if (!l.endsWith(".jar") || placed.contains(l) || keep.contains(l)) return false;
        if (f.filename() != null && l.equals(lower(f.filename()))) return true;
        String was = f.projectId() != null ? prevByProject.get(f.projectId()) : null;
        if (was != null && l.equals(lower(was))) return true;
        String st = f.filename() != null ? stem(f.filename()) : null;
        if (st != null && st.equals(stem(name))) return true;
        String[] owner = knownOwner(l);
        return owner != null && owner[1].equals(f.name());
    }

    /**
     * The part of a mod's file name before its version ("sodium-fabric-" for sodium-fabric-0.6.13+mc1.21.11.jar), used
     * to find older copies of the same mod; null when the name has no usable stem.
     */
    static String stem(String file) {
        String n = lower(file);
        if (n.endsWith(".jar")) n = n.substring(0, n.length() - 4);
        for (int i = 1; i < n.length(); i++) {
            char c = n.charAt(i), b = n.charAt(i - 1);
            if (Character.isDigit(c) && (b == '-' || b == '_' || b == '+' || b == ' ')) {
                String s = n.substring(0, i);
                return s.length() >= 4 && s.chars().filter(Character::isLetter).count() >= 3 ? s : null;
            }
        }
        return null;
    }

    /**
     * Which instance option adds the Modrinth project {@code slug} ("FPS mods", "Shaders" or "Voice chat"), or null
     * when it's not one the installer manages. Those are switched with the option, not installed by hand.
     */
    static String optionForSlug(String slug) {
        if (slug == null) return null;
        if (slug.equals("iris")) return "Shaders";
        if (slug.equals("simple-voice-chat")) return "Voice chat";
        for (String[] m : PERF) if (m[0].equals(slug)) return "FPS mods";
        for (String[] m : PACK_FEATURES) if (m[0].equals(slug)) return "Pack features";
        if (slug.equals(DYNAMIC_LIGHTS[0])) return "Dynamic lights";
        OptionalMods.Group g = OptionalMods.forSlug(slug);
        return g != null ? g.label() : null;
    }

    /** The option group a known mod (a {@link #KNOWN} entry, or null for a library) belongs to. */
    private static String groupOf(String[] owner) {
        if (owner == null) return PERF_GROUP;
        if (owner[1].equals("Iris")) return SHADERS_GROUP;
        if (owner[1].equals("Simple Voice Chat")) return VOICE_GROUP;
        if (owner == DYNAMIC_LIGHTS) return LIGHTS_GROUP;
        for (String[] m : PACK_FEATURES) if (m == owner) return PACKS_GROUP;
        OptionalMods.Group opt = OptionalMods.forEntry(owner);
        if (opt != null) return opt.group();
        return PERF_GROUP;
    }

    /** The option a jar in mods/ belongs to, from the install marker's record and the known names; null for the player's own. */
    static String optionForJar(JsonObject marker, String fileName) {
        String l = lower(fileName.endsWith(".disabled") ? fileName.substring(0, fileName.length() - 9) : fileName);
        if (l.startsWith("evade-client") || l.startsWith("fabric-api")) return "Evade";
        if (marker != null && marker.has("addedGroups") && marker.get("addedGroups").isJsonObject()) {
            for (var e : marker.getAsJsonObject("addedGroups").entrySet()) {
                if (lower(e.getKey()).equals(l) && e.getValue().isJsonPrimitive()) return groupLabel(e.getValue().getAsString());
            }
        }
        String[] owner = knownOwner(l);
        if (owner == null) return null;
        return groupLabel(groupOf(owner));
    }

    private static String groupLabel(String group) {
        OptionalMods.Group opt = OptionalMods.byGroup(group);
        if (opt != null) return opt.label();
        return switch (group) {
            case SHADERS_GROUP -> "Shaders";
            case VOICE_GROUP -> "Voice chat";
            case PACKS_GROUP -> "Pack features";
            case LIGHTS_GROUP -> "Dynamic lights";
            default -> "FPS mods";
        };
    }

    /**
     * Why the instance in {@code gameDir} should be updated before playing, or null when it's current: not installed,
     * a newer Evade / Fabric Loader / Fabric API, or a newer version of an extra mod its options ask for.
     */
    static String updateReason(Path gameDir, Release r, boolean perf, boolean voice, boolean shaders) {
        return updateReason(gameDir, r, perf, voice, shaders, false, false);
    }

    static String updateReason(Path gameDir, Release r, boolean perf, boolean voice, boolean shaders, boolean packs, boolean lights) {
        return updateReason(gameDir, r, perf, voice, shaders, packs, lights, Set.of());
    }

    static String updateReason(Path gameDir, Release r, boolean perf, boolean voice, boolean shaders, boolean packs, boolean lights,
                               Set<String> optional) {
        return updateReason(gameDir, r, perf, voice, shaders, packs, lights, optional, null);
    }

    /**
     * What's wrong with the files Evade put in the mods folder (a power cut or a failing drive can leave a jar cut
     * short, and Minecraft then won't start), or null. Mods the player added, removed or switched off are their own.
     */
    static String brokenFile(Path gameDir, JsonObject marker) {
        Set<String> ours = new HashSet<>();
        if (marker.has("addedFiles") && marker.get("addedFiles").isJsonArray())
            for (JsonElement f : marker.getAsJsonArray("addedFiles")) if (f.isJsonPrimitive()) ours.add(lower(f.getAsString()));
        boolean evade = false;
        String damaged = null;
        try (Stream<Path> s = Files.list(gameDir.resolve("mods"))) {
            for (Path f : s.toList()) {
                String n = lower(f.getFileName().toString());
                boolean own = n.startsWith("evade-client");
                evade |= own;
                if (n.endsWith(".jar") && (own || n.startsWith("fabric-api-") || ours.contains(n)) && !wholeJar(f)) damaged = f.getFileName().toString();
            }
        } catch (IOException e) {
            if (!(e instanceof java.nio.file.NoSuchFileException)) return null; // can't tell
        }
        if (!evade) return "Evade Client's file is missing from the mods folder";
        return damaged == null ? null : damaged + " is damaged";
    }

    /** True when {@code e} came from a server or the connection, not from the files on this PC. */
    static boolean connectionTrouble(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.http.HttpTimeoutException || t instanceof java.net.ConnectException || t instanceof java.net.UnknownHostException
                    || t instanceof java.nio.channels.UnresolvedAddressException) return true;
            String m = String.valueOf(t.getMessage());
            if (t instanceof IOException && (m.startsWith("Couldn't reach ") || m.startsWith("Couldn't download ") || m.startsWith("The download from "))) return true;
        }
        return false;
    }

    /** True when an instance has a finished install whose files are whole, so it can start without downloading anything. */
    static boolean playable(Path mc, Path gameDir, String minecraft) {
        JsonObject m = readMarker(gameDir);
        if (m == null || !minecraft.equals(str(m, "minecraft")) || brokenFile(gameDir, m) != null) return false;
        String id = versionId(minecraft);
        return readJsonObject(mc.resolve("versions").resolve(id).resolve(id + ".json")).has("mainClass");
    }

    /** True unless the file is certainly not a complete jar: it starts like one, and its table of contents is there and fits. */
    static boolean wholeJar(Path f) {
        try (var ch = java.nio.channels.FileChannel.open(f)) {
            long size = ch.size();
            if (size < 22) return false;
            int n = (int) Math.min(size, 22 + 0xFFFF);
            java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(n).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            while (b.hasRemaining() && ch.read(b, size - n + b.position()) > 0) { }
            for (int i = n - 22; i >= 0; i--) {
                if (b.getInt(i) != 0x06054b50) continue;
                long table = b.getInt(i + 12) & 0xFFFFFFFFL, at = b.getInt(i + 16) & 0xFFFFFFFFL;
                if (at == 0xFFFFFFFFL || at + table <= size - n + i) return true;
            }
            return false;
        } catch (IOException e) {
            return true; // busy or not readable right now: not known to be damaged
        }
    }

    /** {@code shaderPacks}: the {@link ShaderPacks} keys ticked (null: the defaults). */
    static String updateReason(Path gameDir, Release r, boolean perf, boolean voice, boolean shaders, boolean packs, boolean lights,
                               Set<String> optional, Set<String> shaderPacks) {
        JsonObject m = readMarker(gameDir);
        if (m == null) return "Evade Client isn't installed in this instance yet";
        if (r == null) return null;
        String broken = brokenFile(gameDir, m);
        if (broken != null) return broken;
        if (!r.evadeVersion().equals(str(m, "evade"))) return "Evade Client v" + r.evadeVersion() + " is out";
        if (!r.loaderVersion().equals(str(m, "loader"))) return "Fabric Loader " + r.loaderVersion() + " is out";
        if (r.fabricApiVersion() != null && !r.fabricApiVersion().equals(str(m, "fabricApi"))) return "Fabric API " + shortVersion(r.fabricApiVersion()) + " is out";
        if (voice && r.voiceChat() != null && !r.voiceChat().version().equals(str(m, "voiceChat"))) return "Simple Voice Chat " + r.voiceChat().version() + " is out";
        if (perf && r.performance() != null) {
            Set<String> have = new HashSet<>();
            String names = str(m, "performanceMods");
            if (names != null) for (String n : names.split(",\\s*")) have.add(n.trim());
            boolean irisSodium = shaders && r.iris() != null;
            for (ModFile f : r.performance()) {
                if (irisSodium && SODIUM_ID.equals(f.projectId())) continue; // shaders bring their own Sodium build
                if (!have.contains(f.name() + " " + f.version())) return f.name() + " " + f.version() + " is out";
            }
        }
        if (shaders && r.iris() != null) {
            JsonObject rec = m.has("shaderPacks") && m.get("shaderPacks").isJsonObject() ? m.getAsJsonObject("shaderPacks") : null;
            for (String key : ShaderPacks.clean(shaderPacks)) {
                ModFile f = r.shaderPacks().get(key);
                if (f == null || f.filename() == null) continue;
                // Markers from before the pack chooser name Photon and Complementary Reimagined on their own.
                String have = rec != null ? packFile(rec, key)
                        : key.equals(ShaderPacks.PHOTON.key()) ? str(m, "shaderPackFile")
                        : key.equals(ShaderPacks.REIMAGINED.key()) ? str(m, "lightPackFile") : null;
                if (have == null) return f.name() + " " + f.version() + " isn't added yet";
                if (!have.equalsIgnoreCase(f.filename())) return f.name() + " " + f.version() + " is out";
                String sha = rec != null && rec.get(key).isJsonObject() ? str(rec.getAsJsonObject(key), "sha") : null;
                boolean adopted = rec != null && rec.getAsJsonObject(key).has("adopted");
                if (!adopted && sha != null && f.sha512() != null && !sha.equalsIgnoreCase(f.sha512())) return "A new build of " + f.name() + " " + f.version() + " is out";
            }
        }
        if (packs && r.packFeatures() != null && !r.packFeatures().isEmpty()) {
            Set<String> have = new HashSet<>();
            // A library both groups need is recorded once, under whichever group asked first.
            for (String key : new String[]{"packFeatures", "performanceMods"}) {
                String names = str(m, key);
                if (names != null) for (String n : names.split(",\\s*")) have.add(n.trim());
            }
            for (ModFile f : r.packFeatures()) if (!have.contains(f.name() + " " + f.version())) return f.name() + " " + f.version() + " is out";
        }
        if (lights && r.dynamicLights() != null && !r.dynamicLights().version().equals(str(m, "dynamicLights")))
            return r.dynamicLights().name() + " " + r.dynamicLights().version() + " is out";
        if (optional != null && !optional.isEmpty() && r.optional() != null) {
            JsonObject rec = m.has("optional") && m.get("optional").isJsonObject() ? m.getAsJsonObject("optional") : new JsonObject();
            Set<String> have = new HashSet<>();
            // A library shared with another group is recorded once, under whichever group installed it first.
            for (var e : rec.entrySet()) if (e.getValue().isJsonPrimitive()) for (String n : e.getValue().getAsString().split(",\\s*")) have.add(n.trim());
            for (String key : new String[]{"performanceMods", "packFeatures"}) {
                String names = str(m, key);
                if (names != null) for (String n : names.split(",\\s*")) have.add(n.trim());
            }
            for (String key : optional) {
                List<ModFile> files = r.optional().get(key);
                if (files == null) continue;
                for (ModFile f : files) if (!have.contains(f.name() + " " + f.version())) return f.name() + " " + f.version() + " is out";
            }
        }
        return null;
    }

    static String shortVersion(String v) {
        int plus = v == null ? -1 : v.indexOf('+');
        return plus > 0 ? v.substring(0, plus) : v;
    }

    /** The known extra mod (see {@link #KNOWN}) that a lowercase jar name belongs to, or null. */
    private static String[] knownOwner(String lowerName) {
        String[] best = null;
        int bestLen = -1;
        for (String[] m : KNOWN) {
            for (int i = 2; i < m.length; i++) {
                String px = lower(m[i]);
                if (lowerName.startsWith(px) && px.length() > bestLen) { best = m; bestLen = px.length(); }
            }
        }
        return best;
    }

    private static boolean anyJar(Path dir, String prefix) throws IOException {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
            for (Path q : ds) {
                String[] owner = knownOwner(lower(q.getFileName().toString()));
                if (lower(q.getFileName().toString()).endsWith(".jar") && owner != null && owner[2].equals(prefix)) return true;
            }
        }
        return false;
    }

    /**
     * Installers before 1.4 didn't record the pack's file name, only its version: find that file by the new pack's
     * name prefix ("complementaryreimagined_") and the old version. Null unless exactly one file matches.
     */
    private static String guessOldPack(Path packs, String newName, String oldVersion) {
        String n = lower(newName), v = lower(oldVersion.trim());
        int cut = n.indexOf('_');
        if (cut <= 0 || v.isEmpty() || !Files.isDirectory(packs)) return null;
        String prefix = n.substring(0, cut + 1), found = null;
        // The version as a whole token: "r5.1" must not match "r5.11".
        java.util.regex.Pattern version = java.util.regex.Pattern.compile("(?<![0-9a-z])" + java.util.regex.Pattern.quote(v) + "(?![0-9a-z])");
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(packs)) {
            for (Path q : ds) {
                String l = lower(q.getFileName().toString());
                if (!Files.isRegularFile(q) || l.equals(n) || !l.startsWith(prefix) || !version.matcher(l.substring(prefix.length())).find()) continue;
                if (found != null) return null;
                found = q.getFileName().toString();
            }
        } catch (IOException e) {
            return null;
        }
        return found;
    }

    /**
     * Installs the ticked shader packs (see {@link ShaderPacks}) into shaderpacks/: each one's newest file from Modrinth,
     * SHA-512 checked, replacing the copy Evade added last time. A pack that's unticked (or every pack, with Shaders
     * off) is removed, but only the file Evade added. A pack that can't be downloaded keeps its old copy; with Shaders
     * on but Iris not set up this time, the ticked packs stay as they are. A file of the same name the player already
     * had is left in place: Evade uses it when it's the same file, and never removes it.
     *
     * @param ready Iris (and its Sodium) are in place, so packs may be installed
     * @return the record for the install marker: pack key -> {name, file, version[, adopted]}
     */
    JsonObject installShaderPacks(Options o, Release r, Path game, Path staging, JsonObject prev, boolean shadersOn, boolean ready,
                                          List<String> skipped, int idx, int total, Progress p) throws InterruptedException {
        Path packs = game.resolve("shaderpacks");
        Map<String, String[]> was = previousPacks(prev, packs, r.shaderPacks().get(ShaderPacks.PHOTON.key()));
        Set<String> chosen = shadersOn ? o.shaderPacks() : Set.of();
        Map<String, String[]> now = new LinkedHashMap<>();
        // A pack file Iris may be set to -> the file that replaces it (null: removed, Iris moves to the first ticked pack).
        Map<String, String> renames = new HashMap<>();
        for (ShaderPacks.Pack sp : ShaderPacks.ALL) {
            if (!chosen.contains(sp.key())) continue;
            String[] old = was.get(sp.key());
            boolean oldThere = old != null && Files.isRegularFile(packs.resolve(old[0]));
            ModFile f = r.shaderPacks().get(sp.key());
            String name = f != null && plainName(f.filename()) ? f.filename() : null;
            if (!ready || name == null) {
                if (ready) skipped.add(sp.name() + " isn't available right now");
                if (oldThere) now.put(sp.key(), old);
                continue;
            }
            boolean rebuilt = false;
            if (oldThere && old[0].equalsIgnoreCase(name)) {
                // Same name: kept, unless Evade added it and the file changed under the same version (Evade Shaders
                // keeps its name until its version changes, so a new build is told apart by its checksum).
                rebuilt = !"1".equals(old[2]) && sameFile(packs.resolve(old[0]), f) == Boolean.FALSE;
                if (!rebuilt) {
                    now.put(sp.key(), new String[]{old[0], f.version(), old[2]});
                    continue;
                }
            }
            Path target = packs.resolve(name);
            if (Files.exists(target) && !rebuilt) {
                // The player's own copy under the same name: used when it's the same file, never replaced or removed.
                boolean same = Files.isRegularFile(target) && sameFile(target, f) == Boolean.TRUE;
                if (same) {
                    now.put(sp.key(), new String[]{name, f.version(), "1"});
                    if (oldThere) {
                        renames.put(old[0], name);
                        carryOptions(packs, old[0], name);
                        if (!"1".equals(old[2])) deleteQuietly(packs.resolve(old[0]));
                    }
                } else {
                    skipped.add(sp.name() + " wasn't added: you already have a different " + name);
                    if (oldThere) now.put(sp.key(), old);
                }
                continue;
            }
            double a = 0.75 + 0.08 * idx / Math.max(1, total), b = 0.75 + 0.08 * (idx + 1) / Math.max(1, total);
            idx++;
            p.update(a, "Downloading " + sp.name() + " " + f.version());
            try {
                Path dir = staging.resolve("pack-" + sp.key());
                Files.createDirectories(dir);
                download(f.url(), dir.resolve(name), f.sha512(), hashAlgo(f.sha512()), a, b, p);
                Files.createDirectories(packs);
                move(dir.resolve(name), target);
                now.put(sp.key(), new String[]{name, f.version(), ""});
                if (oldThere && !rebuilt) {
                    renames.put(old[0], name);
                    carryOptions(packs, old[0], name);
                    if (!"1".equals(old[2])) deleteQuietly(packs.resolve(old[0]));
                }
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                skipped.add(sp.name() + (oldThere ? " wasn't updated (kept the old one)" : " couldn't be downloaded"));
                if (oldThere) now.put(sp.key(), old);
            }
        }
        // Packs Evade added that aren't wanted any more.
        Set<String> nowFiles = new HashSet<>();
        for (String[] v : now.values()) nowFiles.add(lower(v[0]));
        for (var e : was.entrySet()) {
            if (now.containsKey(e.getKey()) || chosen.contains(e.getKey())) continue;
            String[] old = e.getValue();
            if (nowFiles.contains(lower(old[0]))) continue;
            renames.putIfAbsent(old[0], null);
            if (!"1".equals(old[2])) deleteQuietly(packs.resolve(old[0]));
        }
        if (shadersOn && ready) {
            String first = now.isEmpty() ? null : now.values().iterator().next()[0];
            try { pointIris(game.resolve("config").resolve("iris.properties"), renames, first); } catch (IOException ignored) { /* Iris picks a pack itself */ }
        }
        JsonObject out = new JsonObject();
        for (var e : now.entrySet()) {
            ShaderPacks.Pack sp = ShaderPacks.byKey(e.getKey());
            JsonObject one = new JsonObject();
            one.addProperty("name", sp != null ? sp.name() : e.getKey());
            one.addProperty("file", e.getValue()[0]);
            one.addProperty("version", e.getValue()[1]);
            ModFile f = r.shaderPacks().get(e.getKey());
            // The checksum of what's there now, so an update check can see a new build under the same name.
            if (f != null && f.sha512() != null && e.getValue()[0].equalsIgnoreCase(f.filename())) one.addProperty("sha", f.sha512());
            if ("1".equals(e.getValue()[2])) one.addProperty("adopted", true);
            out.add(e.getKey(), one);
        }
        return out;
    }

    /** Whether a file is {@code f} by its checksum; null when that can't be told (no checksum, unreadable). */
    private static Boolean sameFile(Path file, ModFile f) {
        if (f.sha512() == null || f.sha512().isBlank()) return null;
        try {
            return f.sha512().equalsIgnoreCase(hashOf(file, hashAlgo(f.sha512())));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Iris keeps a pack's settings in shaderpacks/&lt;file&gt;.txt: when a newer file replaces a pack, its settings come
     * along (unless the new file already has some).
     */
    static void carryOptions(Path packs, String from, String to) {
        if (from == null || to == null || from.equalsIgnoreCase(to)) return;
        Path a = packs.resolve(from + ".txt"), b = packs.resolve(to + ".txt");
        try {
            if (Files.isRegularFile(a) && !Files.exists(b)) Files.copy(a, b);
        } catch (IOException ignored) { /* the pack starts on its defaults */ }
    }

    private static void deleteQuietly(Path f) {
        try { Files.deleteIfExists(f); } catch (IOException ignored) { /* a harmless extra pack */ }
    }

    private static String hashOf(Path f, String algo) throws Exception {
        MessageDigest md = MessageDigest.getInstance(algo);
        try (InputStream in = Files.newInputStream(f)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return java.util.HexFormat.of().formatHex(md.digest());
    }

    /**
     * The shader packs the last install added: key -> {file, version, "1" when it was the player's own file}. Markers
     * from launchers before the pack chooser recorded Photon ({@code shaderPackFile}, its version in {@code shaders};
     * before 1.4 only the version, so the file is found by name) and Complementary Reimagined ({@code lightPackFile}).
     */
    static Map<String, String[]> previousPacks(JsonObject prev, Path packs, ModFile photonNow) {
        Map<String, String[]> out = new LinkedHashMap<>();
        if (prev == null) return out;
        if (prev.has("shaderPacks") && prev.get("shaderPacks").isJsonObject()) {
            for (var e : prev.getAsJsonObject("shaderPacks").entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject one = e.getValue().getAsJsonObject();
                String file = str(one, "file"), version = str(one, "version");
                boolean adopted = one.has("adopted") && one.get("adopted").isJsonPrimitive() && one.get("adopted").getAsBoolean();
                if (plainName(file)) out.put(e.getKey(), new String[]{file, version == null ? "" : version, adopted ? "1" : ""});
            }
            return out;
        }
        String main = str(prev, "shaderPackFile"), version = str(prev, "shaders") == null ? "" : str(prev, "shaders");
        if (!plainName(main)) main = null;
        if (main == null && !version.isBlank() && photonNow != null && photonNow.filename() != null) main = guessOldPack(packs, photonNow.filename(), version);
        if (main != null) {
            ShaderPacks.Pack sp = ShaderPacks.byFile(main);
            out.put(sp != null ? sp.key() : "old:" + main, new String[]{main, version, ""});
        }
        String light = str(prev, "lightPackFile");
        if (plainName(light)) out.putIfAbsent(ShaderPacks.REIMAGINED.key(), new String[]{light, "", ""});
        return out;
    }

    /** The {@code shaders} line of the marker: the packs and versions, "Iris" with none, "" when shaders aren't set up. */
    private static String packSummary(JsonObject record, boolean ready) {
        List<String> parts = new ArrayList<>();
        for (var e : record.entrySet()) {
            JsonObject one = e.getValue().getAsJsonObject();
            parts.add(str(one, "name") + " " + str(one, "version"));
        }
        if (parts.isEmpty()) return ready ? "Iris" : "";
        return String.join(", ", parts);
    }

    /** The file a marker's shader pack record holds for {@code key}, or null. */
    static String packFile(JsonObject record, String key) {
        if (record == null || !record.has(key) || !record.get(key).isJsonObject()) return null;
        String f = str(record.getAsJsonObject(key), "file");
        return plainName(f) ? f : null;
    }

    /**
     * Points Iris at the shader packs Evade just installed: on a first install (no iris.properties yet, or no pack
     * chosen in it) at {@code first}, which is Evade Shaders by default; afterwards only when Iris was set to a pack file
     * Evade replaced (to its new file) or removed (to {@code first}). Only that one line changes; a pack the player
     * picked themselves is left alone.
     */
    static void pointIris(Path cfg, Map<String, String> renames, String first) throws IOException {
        if (!Files.exists(cfg)) {
            if (first == null) return;
            Files.createDirectories(cfg.getParent());
            Files.writeString(cfg, "enableShaders=true\nshaderPack=" + propertyValue(first) + "\n", StandardCharsets.ISO_8859_1);
            return;
        }
        if (first != null) {
            // Iris has never had a pack chosen (no shaderPack line, or an empty one): Evade's first pack becomes it.
            Properties all = new Properties();
            try (var in = Files.newBufferedReader(cfg, StandardCharsets.ISO_8859_1)) { all.load(in); } catch (IllegalArgumentException e) { return; }
            String now = all.getProperty("shaderPack");
            if (now == null || now.isBlank()) {
                List<String> lines = new ArrayList<>(Files.readAllLines(cfg, StandardCharsets.ISO_8859_1));
                lines.removeIf(l -> l.stripLeading().matches("shaderPack\\s*[=:]?\\s*"));
                if (all.getProperty("enableShaders") == null) lines.add("enableShaders=true");
                lines.add("shaderPack=" + propertyValue(first));
                writeAtomic(cfg, String.join(System.lineSeparator(), lines) + System.lineSeparator(), StandardCharsets.ISO_8859_1);
                return;
            }
        }
        if (renames.isEmpty()) return;
        // Iris writes it with java.util.Properties: ISO-8859-1 with \\u escapes, so the bytes round-trip unchanged.
        List<String> lines = new ArrayList<>(Files.readAllLines(cfg, StandardCharsets.ISO_8859_1));
        boolean changed = false;
        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i).stripLeading();
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("!")) continue;
            Properties one = new Properties();
            try { one.load(new StringReader(lines.get(i))); } catch (IllegalArgumentException e) { continue; }
            String was = one.getProperty("shaderPack");
            if (was == null || !renames.containsKey(was)) continue;
            String to = renames.get(was) != null ? renames.get(was) : first;
            if (to == null || to.equals(was)) continue;
            lines.set(i, "shaderPack=" + propertyValue(to));
            changed = true;
        }
        if (changed) writeAtomic(cfg, String.join(System.lineSeparator(), lines) + System.lineSeparator(), StandardCharsets.ISO_8859_1);
    }

    /** As {@link #pointIris}: one pack replaced by another (or, with no iris.properties yet, {@code pack} chosen). */
    static void pointIrisAt(Path cfg, String prevPack, String pack) throws IOException {
        pointIris(cfg, prevPack == null ? Map.of() : Map.of(prevPack, pack), pack);
    }

    /** A value escaped the way java.util.Properties writes it. */
    static String propertyValue(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> b.append("\\\\");
                case '=', ':', '#', '!' -> b.append('\\').append(c);
                case '\t' -> b.append("\\t");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\f' -> b.append("\\f");
                case ' ' -> b.append(i == 0 ? "\\ " : " ");
                default -> {
                    if (c < 0x20 || c > 0x7e) b.append(String.format(Locale.ROOT, "\\u%04X", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.toString();
    }

    /**
     * Adds (or refreshes) the Evade Client profile. An existing profile is updated in place: only the fields the
     * installer owns change, so the player's own Java, resolution and JVM arguments survive a reinstall. In existing JVM
     * arguments only the -Xms/-Xmx values are replaced; the default G1 flags are written only for a new profile.
     */
    /**
     * Adds or refreshes the instance's profile in the launcher's profile list (and in the Microsoft Store launcher's
     * list when there is one), marking it the most recently used so the Minecraft Launcher selects it.
     */
    public static void writeProfiles(Options o) throws IOException {
        Path mc = o.minecraftDir();
        addProfile(mc.resolve("launcher_profiles.json"), true, o);
        Path store = mc.resolve("launcher_profiles_microsoft_store.json");
        if (Files.exists(store)) addProfile(store, false, o);
    }

    /** Removes a profile from both of the launcher's profile lists (a missing one is fine). */
    public static void removeProfiles(Path mc, String key) throws IOException {
        for (Path file : List.of(mc.resolve("launcher_profiles.json"), mc.resolve("launcher_profiles_microsoft_store.json"))) {
            if (!Files.exists(file)) continue;
            JsonObject root;
            try {
                JsonElement parsed = JsonParser.parseString(Files.readString(file));
                if (!parsed.isJsonObject()) continue;
                root = parsed.getAsJsonObject();
            } catch (RuntimeException e) {
                continue;
            }
            if (!root.has("profiles") || !root.get("profiles").isJsonObject() || !root.getAsJsonObject("profiles").has(key)) continue;
            root.getAsJsonObject("profiles").remove(key);
            writeAtomic(file, GSON.toJson(root));
        }
    }

    /** A profile from the launcher's profile list, or null. */
    public static JsonObject readProfile(Path mc, String key) {
        JsonObject root = readJsonObject(mc.resolve("launcher_profiles.json"));
        JsonElement p = root.has("profiles") && root.get("profiles").isJsonObject() ? root.getAsJsonObject("profiles").get(key) : null;
        return p != null && p.isJsonObject() ? p.getAsJsonObject() : null;
    }

    /** True for a file with nothing in it but blanks or zero bytes. */
    private static boolean emptied(Path f) throws IOException {
        for (byte b : Files.readAllBytes(f)) if (b != 0 && !Character.isWhitespace(b)) return false;
        return true;
    }

    private static void addProfile(Path file, boolean createIfMissing, Options o) throws IOException {
        JsonObject root;
        Path saved = file.resolveSibling(file.getFileName() + ".evade-backup");
        if (Files.exists(file) && emptied(file)) {
            // A power cut can leave the list empty. Nothing in it is left to lose: start from Evade's copy, or a new list.
            root = readJsonObject(saved);
            if (root.size() == 0) root.addProperty("version", 3);
        } else if (Files.exists(file)) {
            try {
                JsonElement parsed = JsonParser.parseString(Files.readString(file));
                if (!parsed.isJsonObject()) throw new IOException("not a JSON object");
                root = parsed.getAsJsonObject();
            } catch (IOException | RuntimeException e) {
                throw new IOException("Your Minecraft Launcher's profile list (" + file.getFileName() + ") couldn't be read. "
                        + "Open the Minecraft Launcher once, close it, and try again.", e);
            }
            // Keep a backup the first time we touch the player's launcher config.
            if (!Files.exists(saved)) Files.copy(file, saved);
        } else if (createIfMissing) {
            root = new JsonObject();
            root.add("settings", new JsonObject());
            root.addProperty("version", 3);
        } else {
            return;
        }
        if (!root.has("profiles") || !root.get("profiles").isJsonObject()) root.add("profiles", new JsonObject());
        JsonObject profiles = root.getAsJsonObject("profiles");

        String now = Instant.now().truncatedTo(ChronoUnit.MILLIS).toString();
        JsonElement existing = profiles.get(o.profileKey());
        JsonObject prof = existing != null && existing.isJsonObject() ? existing.getAsJsonObject().deepCopy() : new JsonObject();
        prof.addProperty("name", o.profileName());
        prof.addProperty("type", "custom");
        if (!prof.has("created")) prof.addProperty("created", now);
        prof.addProperty("lastUsed", now); // newest, so the launcher selects it
        prof.addProperty("lastVersionId", versionId(o.minecraft()));
        prof.addProperty("icon", iconDataUri());
        prof.addProperty("gameDir", o.gameDir().toAbsolutePath().toString());
        prof.addProperty("javaArgs", javaArgs(str(prof, "javaArgs"), o.memoryGb()));
        if (o.javaDir() != null) {
            if (o.javaDir().isBlank()) prof.remove("javaDir");
            else prof.addProperty("javaDir", o.javaDir());
        }
        profiles.add(o.profileKey(), prof);

        writeAtomic(file, GSON.toJson(root));
    }

    /**
     * Sets Windows' per-app graphics preference to "High performance" for every Java the Minecraft Launcher ships
     * (Settings > System > Display > Graphics shows the same choice). On a laptop with two GPUs this moves the game
     * off the integrated one; with a single GPU it changes nothing. Only the current user's registry is touched, and a
     * choice the player already made for that file is kept. Never fails the install.
     */
    static void preferHighPerformanceGpu(Path minecraftDir) {
        GpuPreference.apply(minecraftDir);
    }

    /**
     * Windows: closes a running Evade Clips so its file can be replaced. Asks politely first (like closing the
     * window), then ends it and the Java it started. Waits until the file is free, at most about 8 seconds.
     */
    static void closeRunningClips(Path exe) {
        String image = exe.getFileName().toString();
        // Evade-Clips.exe only starts Java (javaw.exe) and exits; that Java keeps the .exe open. So match every
        // process whose command line or program path mentions the file, not just the image name.
        String needle = exe.toAbsolutePath().toString().replace("'", "''");
        String ps = "$n='" + needle + "'; Get-CimInstance Win32_Process | Where-Object { "
                + "($_.CommandLine -and $_.CommandLine.IndexOf($n, [StringComparison]::OrdinalIgnoreCase) -ge 0) -or "
                + "($_.ExecutablePath -and $_.ExecutablePath -ieq $n) } | ForEach-Object { %s }";
        try {
            run("taskkill", "/T", "/IM", image);
            powershell(String.format(ps, "$null = $_.CimInstance; try { (Get-Process -Id $_.ProcessId).CloseMainWindow() | Out-Null } catch {}"));
            for (int i = 0; i < 10 && locked(exe); i++) Thread.sleep(300);
            if (locked(exe)) {
                run("taskkill", "/F", "/T", "/IM", image);
                powershell(String.format(ps, "Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue"));
            }
            for (int i = 0; i < 17 && locked(exe); i++) Thread.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // Not fatal: the caller falls back to updating it on the next start.
        }
    }

    /** Runs a short PowerShell command with its text in plain sight (no encoded command, no hidden window). */
    private static void powershell(String script) throws Exception {
        if (script.indexOf('"') >= 0) throw new IllegalArgumentException("double quotes don't survive the command line");
        run("powershell", "-NoProfile", "-NonInteractive", "-Command", script);
    }

    private static void run(String... cmd) throws Exception {
        Process pr = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        pr.getInputStream().readAllBytes();
        pr.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** True while another program holds {@code file} open (Windows refuses to open it for writing). */
    private static boolean locked(Path file) {
        if (!Files.exists(file)) return false;
        try (var ch = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.WRITE)) {
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /** A query naming the file's checksum, so no cache can answer with an older build of it. */
    private static String bust(String sha) {
        return sha == null || sha.length() < 10 ? "?t=" + System.currentTimeMillis() : "?v=" + sha.substring(0, 10);
    }

    /** Low-pause G1 settings: short GC pauses, no forced full GCs. */
    static final String G1_FLAGS = "-XX:+UnlockExperimentalVMOptions -XX:+UseG1GC "
            + "-XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=37 -XX:+DisableExplicitGC -XX:G1NewSizePercent=20 "
            + "-XX:G1MaxNewSizePercent=40 -XX:G1ReservePercent=20 -XX:G1HeapRegionSize=16M -XX:G1MixedGCCountTarget=4 "
            + "-XX:InitiatingHeapOccupancyPercent=15 -XX:G1RSetUpdatingPauseTimePercent=5 -XX:MaxTenuringThreshold=1 "
            + "-XX:+PerfDisableSharedMem";

    /**
     * Turns off Java's attach feature in the game, so a cheat tool can't load a Java agent into a running Evade
     * (the in-game guard, {@code net.evadeclient.guard.InjectionGuard}, catches the other ways in).
     */
    static final String GUARD_FLAG = "-XX:+DisableAttachMechanism";

    /** The profile's JVM arguments for this memory choice, keeping everything else the player set. */
    static String javaArgs(String existing, int memoryGb) {
        String xmx = "-Xmx" + memoryGb + "G", xms = "-Xms" + initialHeapGb(memoryGb) + "G";
        if (existing == null || existing.isBlank()) return xms + " " + xmx + " " + G1_FLAGS + " " + GUARD_FLAG;
        String args = existing.trim();
        java.util.regex.Pattern mx = java.util.regex.Pattern.compile("(?<!\\S)-Xmx\\S*"), ms = java.util.regex.Pattern.compile("(?<!\\S)-Xms\\S*");
        args = mx.matcher(args).find() ? mx.matcher(args).replaceAll(java.util.regex.Matcher.quoteReplacement(xmx)) : xmx + " " + args;
        args = ms.matcher(args).replaceAll(java.util.regex.Matcher.quoteReplacement(xms));
        return withGuardFlag(args);
    }

    /**
     * {@code args} with Evade's attach-off flag, and without the options that would load a cheat into the game at
     * start: Java agents ({@code -javaagent}, {@code -agentpath}, {@code -agentlib}), extra boot classes, and the
     * options that switch attach back on.
     */
    static String withGuardFlag(String args) {
        List<String> keep = new ArrayList<>();
        for (String a : args == null ? new String[0] : args.strip().split("\\s+")) {
            if (a.isEmpty() || isCheatLoadArg(a) || keep.contains(a)) continue;
            keep.add(a);
        }
        if (!keep.contains(GUARD_FLAG)) keep.add(GUARD_FLAG);
        return String.join(" ", keep);
    }

    /** A JVM option that loads code into the game before Evade starts, or re-opens attach. */
    static boolean isCheatLoadArg(String a) {
        String l = a.toLowerCase(Locale.ROOT);
        return l.startsWith("-javaagent:") || l.startsWith("-agentpath:") || l.startsWith("-agentlib:")
                || l.startsWith("-xbootclasspath/a:") || l.startsWith("-xbootclasspath/p:") || l.startsWith("-xbootclasspath:")
                || l.equals("-xx:-disableattachmechanism") || l.equals("-xx:+enabledynamicagentloading")
                || l.startsWith("-djdk.attach.allowattachself");
    }

    private static String iconDataUri() throws IOException {
        try (InputStream in = InstallerCore.class.getResourceAsStream("/evade/icon-128.png")) {
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(in.readAllBytes());
        }
    }

    // ------------------------------------------------------------------ file helpers

    /**
     * Moves staged files into dir, replacing the old files {@code isOld} picks out (given lowercase names) and any file
     * with a staged file's name. Old files are moved aside first and put back if anything fails, so the folder is never
     * left half-replaced (Minecraft refuses to start with two copies of a mod, or with none of a needed one).
     */
    private static void swapIn(Path dir, Path aside, List<Path> staged, Predicate<String> isOld) throws IOException {
        Set<String> stagedNames = new HashSet<>();
        for (Path s : staged) stagedNames.add(lower(s.getFileName().toString()));
        List<Path> old = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
            for (Path f : ds) {
                String l = lower(f.getFileName().toString());
                if (Files.isRegularFile(f) && (stagedNames.contains(l) || (l.endsWith(".jar") && isOld.test(l)))) old.add(f);
            }
        }
        List<Path[]> movedAside = new ArrayList<>();
        List<Path> movedIn = new ArrayList<>();
        try {
            Files.createDirectories(aside);
            for (Path f : old) {
                Path to = aside.resolve(f.getFileName().toString());
                for (int i = 1; Files.exists(to); i++) to = aside.resolve(f.getFileName() + "." + i);
                move(f, to);
                movedAside.add(new Path[]{f, to});
            }
            for (Path s : staged) {
                Path t = dir.resolve(s.getFileName().toString());
                move(s, t);
                movedIn.add(t);
            }
        } catch (IOException | RuntimeException e) {
            for (Path t : movedIn) try { Files.deleteIfExists(t); } catch (IOException ignored) {}
            for (int i = movedAside.size() - 1; i >= 0; i--) {
                try { move(movedAside.get(i)[1], movedAside.get(i)[0]); } catch (IOException ignored) {}
            }
            throw e;
        }
        for (Path[] m : movedAside) try { Files.deleteIfExists(m[1]); } catch (IOException ignored) {}
    }

    /** Renames a file into place, atomically where the file system can. */
    static void move(Path from, Path to) throws IOException {
        // On Windows, antivirus (Defender) briefly locks a program that was just written while it scans it, so a
        // move right after a download can fail for a second or two. Retry for a while before giving up.
        long deadline = System.currentTimeMillis() + (WINDOWS ? 8000 : 0);
        while (true) {
            try {
                try {
                    Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (FileSystemException e) {
                if (e instanceof java.nio.file.NoSuchFileException || System.currentTimeMillis() >= deadline) throw e;
                try { Thread.sleep(400); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); throw e; }
            }
        }
    }

    static void writeAtomic(Path file, String content) throws IOException {
        writeAtomic(file, content, StandardCharsets.UTF_8);
    }

    static void writeAtomic(Path file, byte[] content) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        // on the disk before it takes the old file's place: a power cut would otherwise leave an empty file
        try (var ch = java.nio.channels.FileChannel.open(tmp, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING)) {
            java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(content);
            while (b.hasRemaining()) ch.write(b);
            ch.force(true);
        }
        move(tmp, file);
    }

    private static void writeAtomic(Path file, String content, java.nio.charset.Charset cs) throws IOException {
        writeAtomic(file, content.getBytes(cs));
    }

    static JsonObject readJsonObject(Path f) {
        try {
            if (Files.exists(f)) {
                JsonElement e = JsonParser.parseString(Files.readString(f));
                if (e.isJsonObject()) return e.getAsJsonObject();
            }
        } catch (Exception ignored) {}
        return new JsonObject();
    }

    static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path q : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(q);
        }
    }

    /** A bare file name that stays inside the folder it's put in (no paths, drive letters or streams). */
    static boolean plainName(String n) {
        return n != null && !n.isBlank() && !n.contains("/") && !n.contains("\\") && !n.contains(":")
                && !n.equals(".") && !n.equals("..");
    }

    private static String safeName(String n) throws IOException {
        if (!plainName(n)) throw new IOException("The download server sent an unexpected file name: " + n);
        return n;
    }

    private static String lower(String s) { return s.toLowerCase(Locale.ROOT); }

    // ------------------------------------------------------------------ http helpers

    /** A page as text (HTTP 200 only). */
    String getText(String url) throws IOException, InterruptedException {
        HttpResponse<InputStream> res = http().send(request(url), HttpResponse.BodyHandlers.ofInputStream());
        // the request's own time limit ends once the headers arrive: a page that stops halfway needs its own
        try (InputStream in = stallGuard(res.body(), PAGE_STALL_MS)) {
            if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode() + " from " + host(url));
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** A page (a version list, news) is given up on when nothing arrives for this long. */
    static long PAGE_STALL_MS = 15_000;

    JsonElement getJson(String url) throws IOException, InterruptedException {
        return JsonParser.parseString(getText(url));
    }

    void download(String url, Path target, String expectedHash, String algo,
                          double from, double to, Progress p) throws Exception {
        download(url, target, expectedHash, algo, from, to, p, null);
    }

    /** A download stops (instead of hanging forever) if no data arrives for this long. */
    static final long STALL_MS = 30_000;

    /**
     * Downloads to target (via a .part file), checking the hash. With a label, the status line shows live
     * progress ("label · 34 of 101 MB · 2.1 MB/s") so big downloads don't look frozen.
     */
    void download(String url, Path target, String expectedHash, String algo,
                          double from, double to, Progress p, String label) throws Exception {
        if (!allowedDownload(url)) throw new IOException("Won't download " + target.getFileName() + " from " + host(url) + " (not an allowed host)");
        if (expectedHash == null || expectedHash.isBlank())
            throw new IOException("No checksum is listed for " + target.getFileName() + ", so it wasn't downloaded");
        HttpResponse<InputStream> res = http().send(request(url), HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() != 200) {
            try { res.body().close(); } catch (IOException ignored) {}
            throw new IOException("Couldn't download " + target.getFileName() + " from " + host(url) + " (HTTP " + res.statusCode()
                    + "). Try again in a few minutes.");
        }
        long total = res.headers().firstValueAsLong("content-length").orElse(-1);
        MessageDigest md = MessageDigest.getInstance(algo);
        Path tmp = target.resolveSibling(target.getFileName() + ".part");
        long start = System.nanoTime(), lastMsg = 0;
        InputStream in = stallGuard(res.body(), STALL_MS);
        try (var out = Files.newOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            long done = 0;
            int n, resumes = 0;
            while (true) {
                try {
                    if (paused) {
                        // Paused: let the connection go, keep what's downloaded, then carry on from that byte.
                        in.close();
                        if (label != null) p.update(total > 0 ? from + (to - from) * Math.min(1.0, done / (double) total) : from, "Paused · " + label);
                        while (paused) Thread.sleep(150);
                        in = resumePatiently(url, done);
                        continue;
                    }
                    n = in.read(buf);
                } catch (IOException e) {
                    // A dropped connection carries on from where it stopped (a few times) instead of starting over.
                    if (paused || done > 0 && resumes++ < 3) {
                        try { in.close(); } catch (IOException ignored) {}
                        if (!paused) in = resumePatiently(url, done);
                        continue;
                    }
                    throw e;
                }
                if (n <= 0) break;
                out.write(buf, 0, n);
                md.update(buf, 0, n);
                done += n;
                p.bytes(n);
                if (done > MAX_DOWNLOAD) throw new IOException(target.getFileName() + " is larger than any file the launcher installs");
                long now = System.nanoTime();
                String msg = null;
                if (label != null && now - lastMsg > 250_000_000L) {
                    lastMsg = now;
                    double secs = Math.max(0.001, (now - start) / 1e9);
                    msg = String.format(Locale.ROOT, "%s · %d%s MB · %.1f MB/s", label, done >> 20,
                            total > 0 ? " of " + (total >> 20) : "", done / 1048576.0 / secs);
                }
                if (total > 0) p.update(from + (to - from) * Math.min(1.0, done / (double) total), msg);
                else if (msg != null) p.update(from, msg);
            }
        } catch (IOException e) {
            Files.deleteIfExists(tmp);
            if (diskFull(target, e)) throw new IOException("There isn't enough space on the drive for " + target.getFileName() + ". Free some up and try again.", e);
            throw new IOException("The download from " + host(url) + " stopped (" + e.getMessage() + "). Check your connection and try again.", e);
        } finally {
            try { in.close(); } catch (IOException ignored) {}
        }
        String actual = HexFormat.of().formatHex(md.digest());
        if (!actual.equalsIgnoreCase(expectedHash.strip())) {
            Files.deleteIfExists(tmp);
            throw new ChecksumMismatch("Download check failed for " + target.getFileName() + " (file was corrupted or changed). Try again.");
        }
        move(tmp, target);
    }

    /** True when {@code e} is a full drive (Windows, Linux and macOS each word it their own way). */
    static boolean diskFull(Path at, IOException e) {
        String m = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
        if (m.contains("no space left") || m.contains("not enough space") || m.contains("quota exceeded")) return true;
        try { return Files.getFileStore(at.getParent()).getUsableSpace() < 1 << 20; } catch (IOException | RuntimeException x) { return false; }
    }

    /** How long to wait before each new try at carrying on (Wi-Fi often needs a few seconds to come back). */
    static long[] RESUME_WAITS = {0, 1000, 3000, 6000};

    private InputStream resumePatiently(String url, long from) throws IOException, InterruptedException {
        IOException last = null;
        for (long wait : RESUME_WAITS) {
            if (wait > 0) Thread.sleep(wait);
            try { return resume(url, from); } catch (IOException e) { last = e; }
        }
        throw last;
    }

    /** Pause / Resume on the install screen: downloads stop between reads and carry on from the same byte. */
    static volatile boolean paused;

    /**
     * Opens {@code url} again from byte {@code from} (HTTP Range). A server that ignores the range sends the whole file:
     * its first {@code from} bytes are read past, so the file and its checksum come out the same either way.
     */
    InputStream resume(String url, long from) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", USER_AGENT).header("Range", "bytes=" + from + "-")
                .timeout(Duration.ofSeconds(60)).GET().build();
        HttpResponse<InputStream> res = http().send(req, HttpResponse.BodyHandlers.ofInputStream());
        InputStream in = stallGuard(res.body(), STALL_MS);
        if (res.statusCode() == 206) return in;
        if (res.statusCode() == 200) { in.skipNBytes(from); return in; }
        in.close();
        throw new IOException("HTTP " + res.statusCode() + " when carrying on");
    }

    /** A download that didn't match the hash its release list gave (the list may be stale: see StaleReleaseRetry). */
    static final class ChecksumMismatch extends IOException {
        ChecksumMismatch(String message) { super(message); }
    }

    /** No single download the launcher makes (the largest is ffmpeg, about 100 MB) is larger than this. */
    static final long MAX_DOWNLOAD = 512L << 20;

    /** Hosts Evade's own downloads may come from: evadeclient.com, Modrinth's CDN and ffmpeg's builders (gyan.dev, GitHub). */
    static final Set<String> DOWNLOAD_HOSTS = Set.of("cdn.modrinth.com", "www.gyan.dev", "gyan.dev", "github.com");

    /** True for a URL on evadeclient.com (or the site the launcher was pointed at) or an https URL on {@link #DOWNLOAD_HOSTS}. */
    static boolean allowedDownload(String url) {
        if (url == null) return false;
        if (url.startsWith(SITE + "/")) return true;
        // The launcher's own tests serve files from a local server (set only by installer/build.gradle's test task).
        if (Boolean.getBoolean("evade.test.loopbackDownloads") && url.startsWith("http://127.0.0.1:")) return true;
        return ContentApi.allowed(url, DOWNLOAD_HOSTS);
    }

    /** Closes the stream if no bytes arrive for stallMs, so a dead connection fails instead of hanging forever. */
    static InputStream stallGuard(InputStream in, long stallMs) {
        java.util.concurrent.atomic.AtomicLong last = new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis());
        Thread watch = new Thread(() -> {
            while (true) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                if (System.currentTimeMillis() - last.get() > stallMs) {
                    try { in.close(); } catch (Exception ignored) {}
                    return;
                }
            }
        }, "download-stall-watch");
        watch.setDaemon(true);
        watch.start();
        return new java.io.FilterInputStream(in) {
            @Override public int read(byte[] b, int off, int len) throws IOException {
                int n = super.read(b, off, len);
                last.set(System.currentTimeMillis());
                return n;
            }
            @Override public void close() throws IOException {
                watch.interrupt();
                super.close();
            }
        };
    }

    static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).header("User-Agent", USER_AGENT).timeout(Duration.ofSeconds(60)).GET().build();
    }

    static String str(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : null; }

    static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    static String host(String url) {
        try {
            String h = URI.create(url).getHost();
            return h != null ? h : url;
        } catch (IllegalArgumentException e) {
            return url;
        }
    }
}
