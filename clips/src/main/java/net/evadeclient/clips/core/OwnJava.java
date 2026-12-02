package net.evadeclient.clips.core;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Windows: keeps the Evade Launcher and Evade Clips off the Minecraft Launcher's own Java.
 * <p>
 * The .exe files find Java in the Minecraft Launcher's {@code runtime\java-runtime-delta} folder. A program running
 * from that folder keeps its files (awt.dll, jvm.dll) in use, so while Evade sat in the tray the Minecraft Launcher
 * could not update its Java and stopped with "Unable to delete file ... awt.dll ... Access is denied" (2 Dec 2026).
 * <p>
 * So on start, a copy running from the Minecraft Launcher's Java copies that Java once into Evade's own folder
 * ({@code %LOCALAPPDATA%\EvadeJava}), starts itself again from the copy and quits, all before any window
 * opens. The .exe files list that folder first, so later starts never touch the Minecraft Launcher's Java at all.
 * If anything goes wrong the program simply carries on where it is, as before.
 */
public final class OwnJava {
    private OwnJava() {}

    /** Set on the restarted copy, so it never restarts again. {@code -Devade.ownJava=off} turns all of this off. */
    static final String PROP = "evade.ownJava";
    /** Written last into a finished copy; a folder without it is a copy that was cut short. */
    public static final String MARKER = "evade-java.txt";

    /**
     * Restarts this program from Evade's own copy of Java when it runs from the Minecraft Launcher's. True when the
     * new copy started: the caller then returns from main at once, without opening anything.
     */
    public static boolean restartIfBorrowed(String mainClass, String[] args) {
        if (!Ffmpeg.WINDOWS || System.getProperty(PROP) != null) return false;
        try {
            Path home = Path.of(System.getProperty("java.home")).toAbsolutePath().normalize();
            if (!borrowed(home)) return false;
            String local = System.getenv("LOCALAPPDATA");
            if (local == null || local.isBlank()) return false;
            Path own = ensureCopy(home, Path.of(local, "EvadeJava"));
            if (own == null) return false;
            Path javaw = own.resolve("bin").resolve("javaw.exe");
            if (!Files.isRegularFile(javaw)) return false;
            List<String> cmd = command(javaw.toString(), jvmOptions(), System.getProperty("java.class.path"), mainClass, args);
            new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            return true;
        } catch (Throwable t) {
            System.err.println("Couldn't move to Evade's own Java, staying on this one: " + t);
            return false;
        }
    }

    /** Whether {@code javaHome} is a Java the Minecraft Launcher installed and updates (pure, so it can be tested). */
    public static boolean borrowed(Path javaHome) {
        String p = javaHome.toString().replace('/', '\\').toLowerCase(Locale.ROOT);
        return p.contains("\\runtime\\java-runtime-") || p.contains("\\microsoft.4297127d64ec6_8wekyb3d8bbwe\\")
                || p.contains("\\.minecraft\\runtime\\");
    }

    /** The command that starts {@code mainClass} again on {@code javaw} (pure, so it can be tested). */
    public static List<String> command(String javaw, List<String> jvmOptions, String classPath, String mainClass, String[] args) {
        List<String> cmd = new ArrayList<>();
        cmd.add(javaw);
        for (String o : jvmOptions) if (!o.startsWith("-D" + PROP + "=") && !o.startsWith("-agentlib") && !o.startsWith("-javaagent")) cmd.add(o);
        cmd.add("-D" + PROP + "=child");
        cmd.add("-cp");
        cmd.add(classPath);
        cmd.add(mainClass);
        cmd.addAll(List.of(args));
        return cmd;
    }

    /** The options this Java started with (launch4j's -Dlaunch4j.exefile, memory), or none when they can't be read. */
    private static List<String> jvmOptions() {
        try {
            return java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments();
        } catch (Throwable t) {
            List<String> out = new ArrayList<>();
            for (String k : List.of("launch4j.exefile", "launch4j.exedir")) {
                String v = System.getProperty(k);
                if (v != null) out.add("-D" + k + "=" + v);
            }
            return out;
        }
    }

    /**
     * Evade's own copy of {@code source} at {@code target}, copying it first when there's no finished copy. Two
     * programs starting at once take turns; a copy that was cut short is thrown away. Null when it couldn't be made.
     */
    public static Path ensureCopy(Path source, Path target) throws IOException {
        if (finished(target)) return target;
        Files.createDirectories(target.getParent());
        try (FileChannel ch = FileChannel.open(target.resolveSibling("EvadeJava.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock ignored = ch.lock()) {
            if (finished(target)) return target;
            Path tmp = target.resolveSibling("EvadeJava.part");
            deleteTree(tmp);
            if (Files.exists(target)) deleteTree(target);
            copyTree(source, tmp);
            Files.writeString(tmp.resolve(MARKER), "Copied by Evade from " + source + "\r\nSafe to delete: Evade copies it again.\r\n");
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
            return target;
        } catch (IOException e) {
            System.err.println("Couldn't copy Java for Evade: " + e.getMessage());
            return null;
        }
    }

    public static boolean finished(Path dir) {
        return Files.isRegularFile(dir.resolve(MARKER)) && Files.isDirectory(dir.resolve("bin"));
    }

    private static void copyTree(Path from, Path to) throws IOException {
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) throws IOException {
                Files.createDirectories(to.resolve(from.relativize(d).toString()));
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                Files.copy(f, to.resolve(from.relativize(f).toString()), StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                Files.delete(f);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
