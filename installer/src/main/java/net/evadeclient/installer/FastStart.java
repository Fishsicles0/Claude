package net.evadeclient.installer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Makes the next start quicker with Java's class-data sharing. The .exe asks Java to keep a ready-to-map copy of the
 * launcher's classes ({@code %LOCALAPPDATA%\EvadeLauncher.jsa}, see installer/build.gradle), which only works on top of
 * Java's own archive, and the Java the Minecraft Launcher installs comes without one. So once, in the background, this
 * makes that archive inside Evade's own copy of Java (never in the Minecraft Launcher's, which it must leave alone).
 * Nothing depends on it: without either file the launcher just starts the slower way.
 */
final class FastStart {
    private FastStart() {}

    /** Call off the UI thread, once the launcher is up. */
    static void prepare() {
        try {
            for (String o : java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments())
                if (o.startsWith(FLAG)) renew(Path.of(o.substring(FLAG.length()).replace("\"", "")), SelfUpdate.selfPath());
        } catch (RuntimeException e) {
            System.err.println("Quick start not renewed: " + e.getMessage());
        }
        if (!InstallerCore.WINDOWS) return;
        String local = System.getenv("LOCALAPPDATA");
        if (local == null || local.isBlank()) return;
        try {
            prepare(Path.of(System.getProperty("java.home")), Path.of(local, "EvadeJava"), "javaw.exe", Path.of("bin", "server"));
        } catch (RuntimeException e) {
            System.err.println("Quick start not set up: " + e.getMessage());
        }
    }

    private static final String FLAG = "-XX:SharedArchiveFile=";

    /**
     * Java makes the archive when it is missing, but keeps one that was made from another copy of the launcher (before an
     * update, or in another folder) without ever using it. A note next to it says which copy it's from; when that isn't
     * this one it goes, and Java writes a new one. True when it went.
     */
    static boolean renew(Path archive, Path self) {
        if (self == null || archive.getParent() == null) return false;
        Path note = archive.resolveSibling(archive.getFileName() + ".txt");
        try {
            String me = self.toAbsolutePath() + "|" + Files.size(self) + "|" + Files.getLastModifiedTime(self).toMillis();
            boolean there = Files.exists(archive);
            if (there && Files.exists(note) && Files.readString(note).equals(me)) return false;
            if (there) Files.delete(archive); // this run couldn't use it, so nothing holds it open
            else Files.writeString(note, me); // Java writes it when this run ends
            return there;
        } catch (IOException e) {
            System.err.println("Quick start not renewed: " + e.getMessage());
            return false;
        }
    }

    /** True when the archive was made now. Only ever writes inside {@code own}. */
    static boolean prepare(Path home, Path own, String java, Path vmDir) {
        home = home.toAbsolutePath().normalize();
        own = own.toAbsolutePath().normalize();
        if (!home.equals(own)) return false;
        Path archive = own.resolve(vmDir).resolve("classes.jsa"), exe = own.resolve("bin").resolve(java);
        if (Files.exists(archive) || !Files.isRegularFile(exe)) return false;
        Path part = archive.resolveSibling("classes.part");
        try {
            Process p = new ProcessBuilder(List.of(exe.toString(), "-Xshare:dump", "-XX:SharedArchiveFile=" + part))
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!p.waitFor(90, TimeUnit.SECONDS)) { p.destroyForcibly(); p.waitFor(5, TimeUnit.SECONDS); }
            else if (p.exitValue() == 0 && Files.isRegularFile(part)) {
                Files.move(part, archive);
                return true;
            }
        } catch (IOException e) {
            System.err.println("Quick start not set up: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try { Files.deleteIfExists(part); } catch (IOException ignored) { }
        return false;
    }
}
