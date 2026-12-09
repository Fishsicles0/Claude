package net.evadeclient.guard;

import net.evadeclient.EvadeClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps cheat clients out of a running Evade.
 *
 * <p>The launcher starts the game with {@code -XX:+DisableAttachMechanism}, so the easy way in (Java's attach
 * feature) is shut. This guard catches the rest:
 * <ul>
 *   <li><b>At start</b>: Java agents and extra boot classes in the launch options, and known cheat clients among
 *       the loaded Fabric mods.</li>
 *   <li><b>Every few seconds</b>: the game's loaded native libraries (the JVM's own list, {@code VM.dynlibs}). A
 *       DLL injector (the "open injector, pick Minecraft, click inject" kind) loads a DLL that finds the running
 *       Java VM ({@code JNI_GetCreatedJavaVMs}) or is a JVMTI agent ({@code Agent_OnAttach}), then defines its
 *       cheat classes from there. Java's own agent and debugger libraries showing up mean the same. Game overlays
 *       (Discord, OBS, NVIDIA, Steam, RivaTuner) don't touch the Java VM, so they don't set it off.</li>
 * </ul>
 * When it finds one, Evade tells the server (a second {@code evade:hello} with {@code guard.tripped}, so servers
 * running the Evade plugin can kick or log it), leaves the server and closes the game with a screen that names
 * what it found.
 *
 * <p>An honest limit: a check that runs on the player's PC can be cut out of a modified copy of Evade. This stops
 * the ordinary injector; servers still need their own anti-cheat for the rest.
 */
public final class InjectionGuard {
    private InjectionGuard() {}

    /** Seconds between native-library checks. */
    static final int PERIOD_S = 3;
    /** The game closes this long after a trip, whatever the screen shows. */
    static final long HARD_EXIT_MS = 45_000;

    /** Fabric mod ids of hacked clients (their add-ons depend on them, so they're caught too). */
    static final Set<String> CHEAT_MOD_IDS = Set.of(
            "meteor-client", "wurst", "aristois", "bleachhack", "liquidbounce", "thunderhack",
            "boze", "rusherhack", "inertia", "wolfram", "coffeeclient", "jex");

    /** What an injected DLL names to find the running Java VM, or exports as a JVMTI agent. */
    private static final byte[][] VM_HOOK_NAMES = {
            "JNI_GetCreatedJavaVMs".getBytes(StandardCharsets.US_ASCII),
            "Agent_OnAttach".getBytes(StandardCharsets.US_ASCII),
    };

    /**
     * Libraries that mods load on purpose and that hook the VM as part of what they do (a profiler). Matched on
     * the lower-case file name's start.
     */
    static final List<String> KNOWN_GOOD_PREFIXES = List.of("libasyncprofiler", "asyncprofiler");

    private static volatile String tripped;
    private static volatile boolean started;
    private static final Map<String, Boolean> scanned = new HashMap<>();
    private static Path javaHome;

    /** Why the guard closed the game, or null. */
    public static String tripReason() { return tripped; }

    /** Whether the guard runs in this game (it doesn't in a development run, where debuggers are normal). */
    public static boolean active() { return started; }

    /** Starts the guard: the start checks now, the library watch on a background thread. Call first in init. */
    public static void start() {
        if (started) return;
        // -Devade.guard.test=true turns it on in a development run too (it can only switch the guard on).
        if (FabricLoader.getInstance().isDevelopmentEnvironment() && !Boolean.getBoolean("evade.guard.test")) {
            EvadeClient.LOG.info("Injection guard: off in a development run");
            return;
        }
        started = true;
        try {
            javaHome = Path.of(System.getProperty("java.home")).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            javaHome = null;
        }
        registerHooks();
        String r = checkLaunchArgs(ManagementFactory.getRuntimeMXBean().getInputArguments());
        if (r == null) r = checkMods();
        if (r != null) {
            trip(r);
            return;
        }
        Thread t = new Thread(InjectionGuard::watch, "Evade Injection Guard");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    // ------------------------------------------------------------------ checks

    /** A reason if the JVM was started with something that loads extra code into it, else null. */
    static String checkLaunchArgs(List<String> args) {
        for (String a : args) {
            String l = a.toLowerCase(Locale.ROOT);
            if (l.startsWith("-javaagent:")) return "a Java agent in the launch options (" + fileName(a.substring(11)) + ")";
            if (l.startsWith("-agentpath:")) return "a native agent in the launch options (" + fileName(a.substring(11)) + ")";
            if (l.startsWith("-agentlib:")) return "a native agent in the launch options (" + a.substring(10).split("[=,]")[0] + ")";
            if (l.startsWith("-xbootclasspath")) return "extra boot classes in the launch options";
        }
        return null;
    }

    /** A reason if a known cheat client is among the loaded mods, else null. */
    private static String checkMods() {
        for (var mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId().toLowerCase(Locale.ROOT);
            if (CHEAT_MOD_IDS.contains(id)) return "the cheat client " + mod.getMetadata().getName() + " in your mods folder";
        }
        return null;
    }

    private static void watch() {
        while (tripped == null) {
            try {
                String r = checkNativeLibraries(loadedLibraries());
                if (r != null) { trip(r); return; }
            } catch (Throwable e) {
                EvadeClient.LOG.debug("Injection guard: library check failed", e);
            }
            try { Thread.sleep(PERIOD_S * 1000L); } catch (InterruptedException e) { return; }
        }
    }

    /** The JVM's list of loaded native libraries ({@code jcmd <pid> VM.dynlibs}, asked in-process). */
    static List<String> loadedLibraries() throws Exception {
        var server = ManagementFactory.getPlatformMBeanServer();
        var name = new javax.management.ObjectName("com.sun.management:type=DiagnosticCommand");
        Object out = server.invoke(name, "vmDynlibs", new Object[]{null}, new String[]{String[].class.getName()});
        return parseDynlibs(String.valueOf(out));
    }

    private static final Pattern LIB_PATH = Pattern.compile("([A-Za-z]:\\\\.+|/.+)$");
    private static final Pattern LIB_EXT = Pattern.compile("(?i).*\\.(dll|so(\\.[0-9.]+)?|dylib)$");

    /** The library paths in a {@code VM.dynlibs} answer (Windows: "base\tpath"; Linux: /proc/self/maps lines). */
    static List<String> parseDynlibs(String text) {
        Set<String> out = new LinkedHashSet<>();
        for (String line : text.split("\\R")) {
            Matcher m = LIB_PATH.matcher(line.strip());
            if (!m.find()) continue;
            String p = m.group(1).strip();
            int sp = p.indexOf(" (deleted)");
            if (sp > 0) p = p.substring(0, sp);
            if (LIB_EXT.matcher(p).matches()) out.add(p);
        }
        return new ArrayList<>(out);
    }

    /** A reason if one of {@code libs} is a cheat hooking the VM, else null. Each file is read once. */
    static String checkNativeLibraries(List<String> libs) {
        for (String lib : libs) {
            Path p;
            try {
                p = Path.of(lib).toAbsolutePath().normalize();
            } catch (InvalidPathException e) {
                continue;
            }
            String file = p.getFileName() == null ? lib : p.getFileName().toString().toLowerCase(Locale.ROOT);
            boolean jdk = javaHome != null && startsWithIgnoreCase(p, javaHome);
            if (jdk) {
                // The JDK's own agent libraries only load for an agent or a debugger.
                if (file.equals("instrument.dll") || file.startsWith("libinstrument.")) return "a Java agent loaded into the game";
                if (file.equals("jdwp.dll") || file.startsWith("libjdwp.")) return "a debugger attached to the game";
                continue;
            }
            if (KNOWN_GOOD_PREFIXES.stream().anyMatch(file::startsWith)) continue;
            String key = p.toString();
            Boolean hooks;
            synchronized (scanned) { hooks = scanned.get(key); }
            if (hooks == null) {
                hooks = hooksVm(p);
                synchronized (scanned) { scanned.put(key, hooks); }
            }
            if (hooks) return "an injected program (" + p.getFileName() + ")";
        }
        return null;
    }

    /** Whether the library at {@code p} names the VM-finding call or the agent entry point. */
    static boolean hooksVm(Path p) {
        try (InputStream in = Files.newInputStream(p)) {
            return containsAny(in, VM_HOOK_NAMES);
        } catch (IOException | RuntimeException e) {
            return false; // gone or locked: nothing to judge
        }
    }

    /** Streams {@code in} looking for any of {@code needles}. */
    static boolean containsAny(InputStream in, byte[][] needles) throws IOException {
        int longest = 0;
        for (byte[] n : needles) longest = Math.max(longest, n.length);
        byte[] buf = new byte[1 << 16];
        int keep = 0, read;
        while ((read = in.read(buf, keep, buf.length - keep)) > 0) {
            int len = keep + read;
            for (byte[] n : needles) if (indexOf(buf, len, n) >= 0) return true;
            keep = Math.min(longest - 1, len);
            System.arraycopy(buf, len - keep, buf, 0, keep);
        }
        return false;
    }

    private static int indexOf(byte[] hay, int len, byte[] n) {
        outer:
        for (int i = 0; i <= len - n.length; i++) {
            if (hay[i] != n[0]) continue;
            for (int j = 1; j < n.length; j++) if (hay[i + j] != n[j]) continue outer;
            return i;
        }
        return -1;
    }

    private static boolean startsWithIgnoreCase(Path p, Path prefix) {
        String a = p.toString().toLowerCase(Locale.ROOT), b = prefix.toString().toLowerCase(Locale.ROOT);
        return a.equals(b) || a.startsWith(b.endsWith(p.getFileSystem().getSeparator()) ? b : b + p.getFileSystem().getSeparator());
    }

    private static String fileName(String path) {
        String s = path.split("=", 2)[0];
        int i = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        return i >= 0 ? s.substring(i + 1) : s;
    }

    // ------------------------------------------------------------------ what happens on a trip

    /** Records the first reason, tells the server, and closes the game. Safe from any thread. */
    static void trip(String reason) {
        synchronized (InjectionGuard.class) {
            if (tripped != null) return;
            tripped = reason;
        }
        EvadeClient.LOG.error("Injection guard: found {}. Closing the game.", reason);
        // Whatever the screen shows (a cheat can open its own), the game ends.
        Thread hard = new Thread(() -> {
            try { Thread.sleep(HARD_EXIT_MS); } catch (InterruptedException ignored) {}
            Runtime.getRuntime().halt(0);
        }, "Evade Injection Guard exit");
        hard.setDaemon(true);
        hard.start();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) mc.execute(InjectionGuard::onTripped);
    }

    /** On the game thread: tell the server, then (a moment later, so the message goes out) leave and show why. */
    private static void onTripped() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            net.evadeclient.api.ServerApi.sendGuardTrip(tripped);
            Thread later = new Thread(() -> {
                try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
                mc.execute(InjectionGuard::leaveAndShow);
            }, "Evade Injection Guard leave");
            later.setDaemon(true);
            later.start();
        } else {
            leaveAndShow();
        }
    }

    private static void leaveAndShow() {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.level != null) {
                boolean sp = mc.isLocalServer();
                mc.level.disconnect(net.minecraft.network.chat.Component.literal("Evade closed the game"));
                if (sp) mc.disconnectWithSavingScreen(); else mc.disconnectWithProgressScreen();
            }
        } catch (RuntimeException e) {
            EvadeClient.LOG.warn("Injection guard: couldn't leave the server cleanly", e);
        }
        show(mc);
    }

    private static void show(Minecraft mc) {
        if (!(mc.screen instanceof GuardScreen)) mc.setScreen(new GuardScreen(tripped));
    }

    private static void registerHooks() {
        // No screen but the guard's once it trips, and no joining a server.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (tripped != null && !(screen instanceof GuardScreen)) client.execute(() -> show(client));
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (tripped != null && client.screen == null) show(client);
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (tripped != null) client.execute(InjectionGuard::onTripped);
        });
    }
}
