package net.evadeclient.clips.core;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Works out whether Minecraft is running, so clips get the right name and the replay buffer starts by itself.
 * Evade Clips only records Minecraft (with Evade Client): nothing else counts as a game. Minecraft Java is
 * recognised from its command line (Evade Client, Fabric, vanilla and other launchers); a Minecraft server,
 * an IDE or any other Java program is not a game, so it never starts the replay buffer.
 */
public final class GameDetector {
    /** A detected game: display name, process id. */
    public record Game(String name, long pid) {}

    /** The only game Evade Clips records. */
    public static final String MINECRAFT = "Minecraft";

    /** Command-line parts only a Minecraft <b>client</b> has (servers have none of them). */
    private static final List<String> MC_CLIENT = List.of("net.minecraft.client.main.main", "net.fabricmc.loader.impl.launch.knot.knotclient",
            "org.quiltmc.loader.impl.launch.knot.knotclient", "cpw.mods.bootstraplauncher", "--gamedir", "--assetsdir", "evadeclient");
    private static final List<String> MC_SERVER = List.of("server.jar", "minecraft_server", "nogui");
    /** The Java runtimes the official launcher installs, which only ever run the game (for when the command line is hidden). */
    private static final List<String> MC_RUNTIMES = List.of("/.minecraft/runtime/", "/minecraft launcher/runtime/", "/microsoft.4297127d64ec6_");

    private GameDetector() {}

    /**
     * "Minecraft" when the process is a Minecraft Java client, else null. {@code path} is the executable,
     * {@code cmdline} its full command line.
     */
    public static String identify(String path, String cmdline) {
        if (path == null) return null;
        String file = path.replace('\\', '/');
        file = file.substring(file.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        String exe = file.endsWith(".exe") ? file.substring(0, file.length() - 4) : file;
        String cl = cmdline == null ? "" : cmdline.toLowerCase(Locale.ROOT);
        // Minecraft Java runs as java/javaw.
        if (exe.equals("java") || exe.equals("javaw")) return minecraftClient(path, cl) ? MINECRAFT : null;
        return null;
    }

    /**
     * A Java process is Minecraft only when its command line shows a game client (servers, IDEs and other Java
     * programs aren't). Windows doesn't show other programs' command lines, so there the official launcher's
     * own Java runtime is the sign.
     */
    private static boolean minecraftClient(String path, String cl) {
        if (cl.isBlank()) {
            String p = path.replace('\\', '/').toLowerCase(Locale.ROOT);
            for (String r : MC_RUNTIMES) if (p.contains(r)) return true;
            return false;
        }
        for (String s : MC_SERVER) if (cl.contains(s)) return false;
        for (String c : MC_CLIENT) if (cl.contains(c)) return true;
        return false;
    }

    /** A running Minecraft client (the most recently started one), if any. */
    public static Optional<Game> detect() {
        Game best = null;
        java.time.Instant newest = java.time.Instant.MIN;
        long self = ProcessHandle.current().pid();
        for (ProcessHandle ph : (Iterable<ProcessHandle>) ProcessHandle.allProcesses()::iterator) {
            if (ph.pid() == self) continue;
            ProcessHandle.Info info = ph.info();
            Optional<String> cmd = info.command();
            if (cmd.isEmpty()) continue;
            String name = identify(cmd.get(), info.commandLine().orElse(""));
            if (name == null) continue;
            java.time.Instant started = info.startInstant().orElse(java.time.Instant.EPOCH);
            if (best == null || started.isAfter(newest)) { best = new Game(name, ph.pid()); newest = started; }
        }
        if (best == null) {
            // Windows hides other programs' command lines: Minecraft started with any other Java is only known
            // because Evade Client told us its process id. It counts for exactly as long as that process runs.
            long pid = knownPid;
            if (pid > 0 && pid != self && ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) best = new Game(MINECRAFT, pid);
        }
        return Optional.ofNullable(best);
    }

    private static volatile long knownPid;

    /** Voice chat apps whose sound can be recorded on its own track with no virtual cable (Windows). */
    public static final List<String> VOICE_APPS = List.of("discord", "discordptb", "discordcanary", "discorddevelopment",
            "ts3client_win64", "ts3client_win32", "teamspeak", "mumble", "guilded");

    /** A running voice chat app: its name as shown ("Discord") and the process at the top of its process tree. */
    public record VoiceApp(String name, long pid) {}

    /** One process, for {@link #voiceApp(List)}: id, parent id (-1 if none) and executable path. */
    public record Proc(long pid, long parent, String path) {}

    /** The running voice chat app, if any (Discord first). Its sound is recorded as the Voice chat track. */
    public static Optional<VoiceApp> voiceApp() {
        List<Proc> procs = new java.util.ArrayList<>();
        for (ProcessHandle ph : (Iterable<ProcessHandle>) ProcessHandle.allProcesses()::iterator) {
            Optional<String> cmd = ph.info().command();
            if (cmd.isEmpty()) continue;
            procs.add(new Proc(ph.pid(), ph.parent().map(ProcessHandle::pid).orElse(-1L), cmd.get()));
        }
        return voiceApp(procs);
    }

    /**
     * Picks the voice chat app from a process list: the first app of {@link #VOICE_APPS} that is running, and of its
     * processes the one whose parent isn't the same app (Discord runs a dozen Discord.exe; recording the top one's
     * process tree gets the one that actually plays the voices).
     */
    public static Optional<VoiceApp> voiceApp(List<Proc> procs) {
        java.util.Map<Long, String> exeOf = new java.util.HashMap<>();
        for (Proc p : procs) exeOf.put(p.pid(), exe(p.path()));
        for (String want : VOICE_APPS) {
            for (Proc p : procs) {
                if (!want.equals(exe(p.path()))) continue;
                if (want.equals(exeOf.get(p.parent()))) continue; // a child: its top process is listed too
                String shown = want.startsWith("discord") ? "Discord" : want.startsWith("ts3") || want.equals("teamspeak") ? "TeamSpeak"
                        : want.equals("mumble") ? "Mumble" : "Guilded";
                return Optional.of(new VoiceApp(shown, p.pid()));
            }
        }
        return Optional.empty();
    }

    /** "discord" from "C:\...\Discord.exe": the file name in lower case, without ".exe". */
    private static String exe(String path) {
        if (path == null) return "";
        String f = path.replace('\\', '/');
        f = f.substring(f.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        return f.endsWith(".exe") ? f.substring(0, f.length() - 4) : f;
    }

    /** Evade Client's process (it sends it with every request to the app). */
    public static void minecraftPid(long pid) { knownPid = pid; }
}
