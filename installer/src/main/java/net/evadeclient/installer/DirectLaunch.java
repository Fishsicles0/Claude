package net.evadeclient.installer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Starts Minecraft itself, for a player signed in through {@link MsAuth}: reads the instance's version file (Fabric's,
 * on top of Mojang's), fetches whatever is missing from Mojang and Fabric (each file checked against its SHA-1), and
 * runs the game with the instance's own profile settings. It shares .minecraft's versions, libraries and assets with
 * the Minecraft Launcher, in the same layout, so nothing is downloaded twice. Java is Evade's own copy: running the
 * Minecraft Launcher's would lock files that launcher wants to update.
 */
final class DirectLaunch {
    private static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json",
            JAVA = "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json",
            ASSETS = "https://resources.download.minecraft.net/", LIBRARIES = "https://libraries.minecraft.net/";
    private static final List<String> HOSTS = List.of("piston-meta.mojang.com", "piston-data.mojang.com", "launchermeta.mojang.com", "launcher.mojang.com",
            "libraries.minecraft.net", "resources.download.minecraft.net", "maven.fabricmc.net", "maven.legacyfabric.net", "repo.legacyfabric.net");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final Path mc, runtimes;
    private final InstallerCore.Progress p;

    /** {@code mc}: the .minecraft folder. {@code runtimes}: where Evade keeps its copies of Java. */
    DirectLaunch(Path mc, Path runtimes, InstallerCore.Progress p) {
        this.mc = mc;
        this.runtimes = runtimes;
        this.p = p;
    }

    /** A file the game needs; {@code size} is -1 when it isn't listed. */
    private record Need(Path path, String url, String sha1, long size) {}

    /** The game's command line, everything it needs being on disk. The token is in it: never log it. */
    List<String> prepare(String versionId, Path gameDir, JsonObject profile, MsAuth.Session who) throws Exception {
        p.update(0.02, "Checking Minecraft's files");
        JsonObject v = version(versionId);
        Path libs = mc.resolve("libraries"), assets = mc.resolve("assets");
        List<Need> need = new ArrayList<>();
        Map<String, Path> classpath = new LinkedHashMap<>();
        for (JsonElement e : v.getAsJsonArray("libraries")) library(e.getAsJsonObject(), libs, classpath, need);
        String base = InstallerCore.str(v, "jar");
        Path client = inside(mc.resolve("versions"), base + "/" + base + ".jar");
        need.add(listed(v.getAsJsonObject("downloads").getAsJsonObject("client"), client));
        classpath.put("client", client);

        JsonObject ai = v.getAsJsonObject("assetIndex");
        Path index = inside(assets.resolve("indexes"), InstallerCore.str(ai, "id") + ".json");
        fetch(listed(ai, index));
        for (var o : object(index).getAsJsonObject("objects").entrySet()) {
            JsonObject a = o.getValue().getAsJsonObject();
            String h = InstallerCore.str(a, "hash");
            if (h == null || !h.matches("[0-9a-f]{40}")) throw new IOException("Minecraft's asset list is damaged");
            String rel = h.substring(0, 2) + "/" + h;
            need.add(new Need(assets.resolve("objects").resolve(rel), ASSETS + rel, h, a.get("size").getAsLong()));
        }
        String java = InstallerCore.str(profile, "javaDir");
        if (java == null || java.isBlank()) {
            JsonObject jv = v.has("javaVersion") ? v.getAsJsonObject("javaVersion") : null;
            java = java(jv != null ? InstallerCore.str(jv, "component") : "jre-legacy", need).toString();
        }
        // Mojang's logging setup: on old versions it is what closes the Log4Shell hole, so never start without it.
        String logging = null;
        JsonObject log = v.has("logging") && v.getAsJsonObject("logging").has("client") ? v.getAsJsonObject("logging").getAsJsonObject("client") : null;
        if (log != null) {
            JsonObject f = log.getAsJsonObject("file");
            Path conf = inside(assets.resolve("log_configs"), InstallerCore.str(f, "id"));
            fetch(listed(f, conf));
            logging = fill(InstallerCore.str(log, "argument"), Map.of("path", conf.toString()));
        }
        fetchAll(need, "Downloading Minecraft", 0.05, 0.95);
        for (Path x : executables) x.toFile().setExecutable(true);

        Path natives = runtimes.resolve("natives").resolve(versionId);
        Files.createDirectories(natives);
        for (Path jar : nativeJars) extract(jar, natives);
        Files.createDirectories(gameDir);
        JsonObject res = profile.has("resolution") && profile.get("resolution").isJsonObject() ? profile.getAsJsonObject("resolution") : null;
        Map<String, String> vars = new HashMap<>();
        vars.put("natives_directory", natives.toString());
        vars.put("launcher_name", "evade-launcher");
        vars.put("launcher_version", LauncherInfo.VERSION);
        vars.put("classpath", String.join(File.pathSeparator, classpath.values().stream().map(Path::toString).toList()));
        vars.put("classpath_separator", File.pathSeparator);
        vars.put("library_directory", libs.toString());
        vars.put("auth_player_name", who.name());
        vars.put("version_name", versionId);
        vars.put("game_directory", gameDir.toString());
        vars.put("assets_root", assets.toString());
        vars.put("assets_index_name", InstallerCore.str(ai, "id"));
        vars.put("auth_uuid", who.uuid());
        vars.put("auth_access_token", who.token());
        vars.put("auth_session", "token:" + who.token() + ":" + who.uuid());
        vars.put("user_type", "msa");
        vars.put("user_properties", "{}");
        vars.put("clientid", MsAuth.CLIENT_ID);
        vars.put("auth_xuid", "");
        vars.put("version_type", "release");
        if (res != null) {
            vars.put("resolution_width", InstallerCore.str(res, "width"));
            vars.put("resolution_height", InstallerCore.str(res, "height"));
        }
        Map<String, Boolean> features = Map.of("has_custom_resolution", res != null);

        List<String> cmd = new ArrayList<>();
        cmd.add(java);
        String own = InstallerCore.str(profile, "javaArgs");
        for (String a : InstallerCore.withGuardFlag(own == null ? "" : own).split(" ")) if (!a.isBlank()) cmd.add(a);
        if (logging != null) cmd.add(logging);
        JsonObject args = v.getAsJsonObject("arguments");
        if (args != null) {
            arguments(args.getAsJsonArray("jvm"), vars, features, cmd);
            cmd.add(InstallerCore.str(v, "mainClass"));
            arguments(args.getAsJsonArray("game"), vars, features, cmd);
        } else { // Minecraft 1.12 and older
            cmd.addAll(List.of("-Djava.library.path=" + natives, "-cp", vars.get("classpath"), InstallerCore.str(v, "mainClass")));
            for (String a : InstallerCore.str(v, "minecraftArguments").split(" ")) cmd.add(fill(a, vars));
        }
        p.update(1, "Starting Minecraft");
        return cmd;
    }

    /**
     * Runs the game. Its output isn't kept (old versions print the sign-in token): the game writes its own log. A game
     * that ends within a few seconds failed to start, and its first error line comes back as the message.
     */
    static Process start(List<String> cmd, Path gameDir) throws IOException, InterruptedException {
        Path err = Files.createTempFile("evade-start", ".txt");
        try {
            Process pr = new ProcessBuilder(cmd).directory(gameDir.toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(err.toFile()).start();
            if (pr.waitFor(4, TimeUnit.SECONDS) && pr.exitValue() != 0) {
                String why = Files.readString(err, StandardCharsets.ISO_8859_1).lines().map(String::strip)
                        .filter(l -> !l.isEmpty() && !l.startsWith("Picked up") && !l.contains("token")).findFirst().orElse("exit code " + pr.exitValue());
                throw new IOException("Minecraft closed as it started: " + (why.length() > 160 ? why.substring(0, 160) + "…" : why));
            }
            return pr;
        } finally {
            if (!err.toFile().delete()) err.toFile().deleteOnExit(); // Windows: the running game still holds it
        }
    }

    // ------------------------------------------------------------------ version files

    /** The version file merged onto the ones it inherits from; "jar" is the Mojang version at the bottom. */
    private JsonObject version(String id) throws IOException, InterruptedException {
        Path f = inside(mc.resolve("versions"), id + "/" + id + ".json");
        if (!Files.isRegularFile(f)) {
            JsonObject found = null;
            for (JsonElement e : json(MANIFEST).getAsJsonArray("versions")) if (id.equals(InstallerCore.str(e.getAsJsonObject(), "id"))) found = e.getAsJsonObject();
            if (found == null) throw new IOException("Minecraft " + id + " isn't on Mojang's list");
            fetch(new Need(f, InstallerCore.str(found, "url"), InstallerCore.str(found, "sha1"), -1));
        }
        JsonObject v = object(f);
        String parent = InstallerCore.str(v, "inheritsFrom");
        if (parent == null) { v.addProperty("jar", id); return v; }
        if (parent.equals(id)) throw new IOException("The version file for " + id + " is damaged");
        JsonObject out = version(parent).deepCopy();
        JsonArray libs = new JsonArray();
        if (v.has("libraries")) libs.addAll(v.getAsJsonArray("libraries")); // the child's first: its builds win
        libs.addAll(out.getAsJsonArray("libraries"));
        out.add("libraries", libs);
        if (v.has("mainClass")) out.add("mainClass", v.get("mainClass"));
        if (v.has("arguments") && out.has("arguments")) for (String k : List.of("jvm", "game")) {
            JsonArray extra = v.getAsJsonObject("arguments").getAsJsonArray(k);
            if (extra != null) out.getAsJsonObject("arguments").getAsJsonArray(k).addAll(extra);
        }
        return out;
    }

    private void library(JsonObject l, Path libs, Map<String, Path> classpath, List<Need> need) throws IOException, InterruptedException {
        if (!allowed(l.getAsJsonArray("rules"), Map.of())) return;
        if (l.has("natives")) { // Minecraft 1.18 and older: the system's own files come in a jar to unpack
            String kind = InstallerCore.str(l.getAsJsonObject("natives"), osName());
            JsonObject all = l.getAsJsonObject("downloads").getAsJsonObject("classifiers");
            JsonObject mine = kind == null || all == null ? null : all.getAsJsonObject(kind.replace("${arch}", osArch().equals("x86") ? "32" : "64"));
            if (mine != null) {
                Path jar = inside(libs, InstallerCore.str(mine, "path"));
                need.add(listed(mine, jar));
                nativeJars.add(jar);
            }
        }
        String[] n = InstallerCore.str(l, "name").split(":");
        String key = n[0] + ":" + n[1] + (n.length > 3 ? ":" + n[3] : "");
        if (classpath.containsKey(key)) return; // a newer build is already on the list
        JsonObject art = l.has("downloads") ? l.getAsJsonObject("downloads").getAsJsonObject("artifact") : null;
        Need f;
        if (art != null) f = listed(art, inside(libs, InstallerCore.str(art, "path")));
        else {
            if (l.has("downloads")) return; // natives only
            String rel = n[0].replace('.', '/') + "/" + n[1] + "/" + n[2] + "/" + n[1] + "-" + n[2] + (n.length > 3 ? "-" + n[3] : "") + ".jar";
            String root = InstallerCore.str(l, "url"), sha = InstallerCore.str(l, "sha1");
            String url = (root == null ? LIBRARIES : root.endsWith("/") ? root : root + "/") + rel;
            Path to = inside(libs, rel);
            if (sha == null) sha = Files.isRegularFile(to) ? sha1(to) : text(url + ".sha1").strip(); // no checksum listed: Maven keeps one next to the file
            f = new Need(to, url, sha, -1);
        }
        classpath.put(key, f.path());
        need.add(f);
    }

    private final List<Path> nativeJars = new ArrayList<>();

    /** The library files in {@code jar} (never its META-INF or a folder), flat into {@code to}. One already there is kept: a running game may hold it. */
    static void extract(Path jar, Path to) throws IOException {
        try (var z = new java.util.zip.ZipFile(jar.toFile())) {
            for (var en : java.util.Collections.list(z.entries())) {
                if (en.isDirectory() || en.getName().contains("/")) continue;
                Path f = inside(to, en.getName());
                if (Files.isRegularFile(f) && Files.size(f) == en.getSize()) continue;
                try (InputStream in = z.getInputStream(en)) { Files.copy(in, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            }
        }
    }

    /** Mojang's allow/disallow rules for this PC: the last one that applies decides. */
    static boolean allowed(JsonArray rules, Map<String, Boolean> features) {
        if (rules == null || rules.isEmpty()) return true;
        boolean ok = false;
        for (JsonElement e : rules) {
            JsonObject r = e.getAsJsonObject();
            boolean fits = true;
            if (r.has("os")) {
                JsonObject os = r.getAsJsonObject("os");
                String name = InstallerCore.str(os, "name"), arch = InstallerCore.str(os, "arch"), ver = InstallerCore.str(os, "version");
                if (name != null && !name.equals(osName())) fits = false;
                if (arch != null && !arch.equals(osArch())) fits = false;
                if (ver != null && !java.util.regex.Pattern.compile(ver).matcher(System.getProperty("os.version", "")).find()) fits = false;
            }
            if (r.has("features")) for (var f : r.getAsJsonObject("features").entrySet())
                if (features.getOrDefault(f.getKey(), false) != f.getValue().getAsBoolean()) fits = false;
            if (fits) ok = "allow".equals(InstallerCore.str(r, "action"));
        }
        return ok;
    }

    private static void arguments(JsonArray from, Map<String, String> vars, Map<String, Boolean> features, List<String> out) {
        if (from == null) return;
        for (JsonElement e : from) {
            if (e.isJsonPrimitive()) { out.add(fill(e.getAsString().strip(), vars)); continue; }
            JsonObject o = e.getAsJsonObject();
            if (!allowed(o.getAsJsonArray("rules"), features)) continue;
            JsonElement v = o.get("value");
            if (v.isJsonArray()) for (JsonElement x : v.getAsJsonArray()) out.add(fill(x.getAsString(), vars));
            else out.add(fill(v.getAsString(), vars));
        }
    }

    /** {@code ${name}} replaced once, left to right: a value is never expanded again. */
    static String fill(String s, Map<String, String> vars) {
        return java.util.regex.Pattern.compile("\\$\\{(\\w+)}").matcher(s)
                .replaceAll(m -> java.util.regex.Matcher.quoteReplacement(vars.getOrDefault(m.group(1), "")));
    }

    // ------------------------------------------------------------------ Java

    private final List<Path> executables = new ArrayList<>();

    /** Evade's copy of the Java that this Minecraft wants (Mojang's own build); its missing files join {@code need}. */
    private Path java(String component, List<Need> need) throws IOException, InterruptedException {
        if (component == null || !component.matches("[\\w-]{1,40}")) throw new IOException("This Minecraft version doesn't say which Java it needs");
        Path home = runtimes.resolve(component);
        Path list = runtimes.resolve(component + ".json");
        String os = osName().equals("windows") ? osArch().equals("arm64") ? "windows-arm64" : osArch().equals("x86") ? "windows-x86" : "windows-x64"
                : osName().equals("osx") ? osArch().equals("arm64") ? "mac-os-arm64" : "mac-os" : "linux";
        try {
            JsonObject here = json(JAVA).getAsJsonObject(os);
            JsonArray a = here != null ? here.getAsJsonArray(component) : null;
            if (a == null || a.isEmpty()) throw new IOException("Mojang has no Java for this PC (" + component + ", " + os + "). Choose a Java in Settings.");
            fetch(listed(a.get(0).getAsJsonObject().getAsJsonObject("manifest"), list));
        } catch (IOException e) {
            if (!Files.isRegularFile(list)) throw e; // offline: the copy already here
        }
        for (var en : object(list).getAsJsonObject("files").entrySet()) {
            JsonObject f = en.getValue().getAsJsonObject();
            if (!"file".equals(InstallerCore.str(f, "type"))) continue; // links only repeat licence texts
            Path to = inside(home, en.getKey());
            need.add(listed(f.getAsJsonObject("downloads").getAsJsonObject("raw"), to));
            if (f.has("executable") && f.get("executable").getAsBoolean()) executables.add(to);
        }
        return osName().equals("osx") ? home.resolve("jre.bundle/Contents/Home/bin/java") : home.resolve("bin").resolve(InstallerCore.WINDOWS ? "javaw.exe" : "java");
    }

    static String osName() {
        String o = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return o.contains("win") ? "windows" : o.contains("mac") ? "osx" : "linux";
    }

    static String osArch() {
        String a = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return a.contains("aarch64") || a.contains("arm64") ? "arm64" : a.equals("x86") || a.equals("i386") ? "x86" : "x86_64";
    }

    // ------------------------------------------------------------------ files

    private static Need listed(JsonObject d, Path to) throws IOException {
        String url = InstallerCore.str(d, "url"), sha = InstallerCore.str(d, "sha1");
        if (url == null || sha == null) throw new IOException("Minecraft's file list is damaged (" + to.getFileName() + ")");
        return new Need(to, url, sha, d.has("size") ? d.get("size").getAsLong() : -1);
    }

    /** {@code rel} under {@code root}, refusing a path that climbs out of it. */
    static Path inside(Path root, String rel) throws IOException {
        Path r = root.toAbsolutePath().normalize(), f = r.resolve(rel).normalize();
        if (!f.startsWith(r) || f.equals(r)) throw new IOException("A file list names a file outside its folder: " + rel);
        return f;
    }

    /** Fetches what's missing or damaged, eight at a time. Files already here are checked by size only: that takes a moment, not a minute. */
    private void fetchAll(List<Need> all, String label, double from, double to) throws Exception {
        Map<Path, Need> todo = new LinkedHashMap<>();
        long total = 0;
        for (Need n : all) {
            if (Files.isRegularFile(n.path()) && (n.size() < 0 || Files.size(n.path()) == n.size())) continue;
            if (todo.put(n.path(), n) == null) total += Math.max(0, n.size());
        }
        if (todo.isEmpty()) return;
        AtomicLong done = new AtomicLong();
        long sum = Math.max(1, total);
        ExecutorService pool = Executors.newFixedThreadPool(8, r -> { Thread t = new Thread(r, "minecraft-files"); t.setDaemon(true); return t; });
        try {
            List<Future<?>> jobs = new ArrayList<>();
            for (Need n : todo.values()) jobs.add(pool.submit(() -> { fetch(n); done.addAndGet(Math.max(0, n.size())); return null; }));
            for (Future<?> j : jobs) {
                while (true) {
                    p.update(from + (to - from) * Math.min(1, done.get() / (double) sum), label + " · " + (done.get() >> 20) + " of " + (total >> 20) + " MB");
                    try { j.get(200, TimeUnit.MILLISECONDS); break; } catch (java.util.concurrent.TimeoutException ignored) { }
                }
            }
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception x ? x : e;
        } finally {
            pool.shutdownNow();
        }
    }

    /** One file, checked against its SHA-1 before it takes its place (two tries). */
    private void fetch(Need n) throws IOException, InterruptedException {
        if (Files.isRegularFile(n.path()) && n.sha1().equalsIgnoreCase(sha1(n.path()))) return;
        Files.createDirectories(n.path().getParent());
        Path tmp = Files.createTempFile(n.path().getParent(), ".evade", ".part");
        try {
            for (int go = 1; ; go++) {
                try {
                    HttpResponse<InputStream> r = get(n.url(), HttpResponse.BodyHandlers.ofInputStream());
                    try (InputStream in = InstallerCore.stallGuard(r.body(), InstallerCore.STALL_MS); var out = Files.newOutputStream(tmp)) {
                        if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode());
                        byte[] b = new byte[64 * 1024];
                        for (int k; (k = in.read(b)) > 0; ) { out.write(b, 0, k); p.bytes(k); }
                    }
                    if (!n.sha1().equalsIgnoreCase(sha1(tmp))) throw new IOException("the file was damaged on the way");
                    break;
                } catch (IOException e) {
                    if (go == 2) throw new IOException("Couldn't download " + n.path().getFileName() + " from " + URI.create(n.url()).getHost() + " (" + e.getMessage() + "). Check your connection and try again.", e);
                }
            }
            InstallerCore.move(tmp, n.path());
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Follows a redirect (Legacy Fabric's files have moved) only to another allowed host, over https. */
    private <T> HttpResponse<T> get(String url, HttpResponse.BodyHandler<T> as) throws IOException, InterruptedException {
        for (int hop = 0; ; hop++) {
            HttpResponse<T> r = http.send(request(url), as);
            String to = r.statusCode() / 100 == 3 ? r.headers().firstValue("location").orElse(null) : null;
            if (to == null || hop == 3) return r;
            if (r.body() instanceof InputStream in) in.close();
            url = URI.create(url).resolve(to).toString();
        }
    }

    private static HttpRequest request(String url) throws IOException {
        URI u = URI.create(url);
        if (!"https".equals(u.getScheme()) || !HOSTS.contains(u.getHost())) throw new IOException("Won't download from " + u.getHost() + " (not an allowed host)");
        return HttpRequest.newBuilder(u).timeout(Duration.ofSeconds(60)).header("User-Agent", LauncherInfo.USER_AGENT).GET().build();
    }

    private String text(String url) throws IOException, InterruptedException {
        HttpResponse<String> r = get(url, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode() + " from " + URI.create(url).getHost());
        return r.body();
    }

    private JsonObject json(String url) throws IOException, InterruptedException { return JsonParser.parseString(text(url)).getAsJsonObject(); }

    private static JsonObject object(Path f) throws IOException {
        try {
            return JsonParser.parseString(Files.readString(f)).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException(f.getFileName() + " is damaged. Use Repair on the instance's page.", e);
        }
    }

    private static String sha1(Path f) throws IOException {
        try (InputStream in = Files.newInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] b = new byte[64 * 1024];
            for (int k; (k = in.read(b)) > 0; ) md.update(b, 0, k);
            return HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
