package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * X56: one place that writes the big YAML files. Callers mark a file dirty instead of writing it; every 60 s the
 * dirty files are turned into text on the main thread (cheap, and safe against changes mid-write), then written off
 * the main thread to a .tmp file and moved into place in one step, so a crash never leaves half a file. Three
 * rolling .bak copies are kept, refreshed at most every 10 minutes. Shutdown writes everything straight away.
 */
final class SafeStore {
    private record Entry(YamlConfiguration cfg, File file) {}

    private static final Map<String, Entry> dirty = new LinkedHashMap<>();
    private static final Map<String, Long> lastBak = new LinkedHashMap<>();
    private static final Object IO = new Object();
    private static int writes, failures;

    private SafeStore() {}

    static void start(Plugin p) {
        Bukkit.getScheduler().runTaskTimer(p, () -> flush(p, false), 1200L, 1200L);
    }

    /** Marks a file to be written at the next flush. Main thread only. */
    static void mark(YamlConfiguration cfg, File file) {
        dirty.put(file.getAbsolutePath(), new Entry(cfg, file));
    }

    static int pending() {
        return dirty.size();
    }

    static String stats() {
        return writes + " writes, " + failures + " failed, " + dirty.size() + " waiting";
    }

    /** Writes every dirty file. now = true writes on this thread (shutdown); otherwise the disk work is async. */
    static void flush(Plugin p, boolean now) {
        if (dirty.isEmpty()) return;
        Map<File, String> snap = new LinkedHashMap<>();
        for (Entry e : dirty.values()) {
            try {
                snap.put(e.file(), e.cfg().saveToString());
            } catch (Throwable t) {
                failures++;
                p.getLogger().warning("SafeStore couldn't snapshot " + e.file().getName() + ": " + t);
            }
        }
        dirty.clear();
        Runnable w = () -> {
            synchronized (IO) {
                for (var en : snap.entrySet()) write(p, en.getKey(), en.getValue());
            }
        };
        if (now || !p.isEnabled()) w.run();
        else Bukkit.getScheduler().runTaskAsynchronously(p, w);
    }

    static boolean write(Plugin p, File f, String text) {
        try {
            Path target = f.toPath();
            Files.createDirectories(target.getParent());
            long t = System.currentTimeMillis();
            String key = f.getAbsolutePath();
            Long lb;
            synchronized (lastBak) {
                lb = lastBak.get(key);
            }
            if (Files.exists(target) && (lb == null || t - lb > 600_000L)) {
                Path b3 = Path.of(key + ".bak3"), b2 = Path.of(key + ".bak2"), b1 = Path.of(key + ".bak1");
                if (Files.exists(b2)) Files.move(b2, b3, StandardCopyOption.REPLACE_EXISTING);
                if (Files.exists(b1)) Files.move(b1, b2, StandardCopyOption.REPLACE_EXISTING);
                Files.copy(target, b1, StandardCopyOption.REPLACE_EXISTING);
                synchronized (lastBak) {
                    lastBak.put(key, t);
                }
            }
            Path tmp = Path.of(key + ".tmp");
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            writes++;
            return true;
        } catch (Throwable t) {
            failures++;
            p.getLogger().warning("SafeStore couldn't write " + f.getName() + ": " + t);
            return false;
        }
    }
}
