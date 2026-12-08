package net.evadeclient.clips.core;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * How much memory another process (the ffmpeg recorder) holds, so Clips can step in long before it slows the PC
 * down. Windows: the memory it has committed (what Task Manager calls "Commit size": it counts what Windows pushed
 * out to the page file too, which is exactly what made John's PC lag). Linux: resident memory. Elsewhere: unknown.
 */
public final class ProcessMemory {
    private ProcessMemory() {}

    private static final int PROCESS_QUERY_LIMITED_INFORMATION = 0x1000;
    private static volatile boolean windowsBroken;

    /** Bytes of memory the process holds, or -1 when that can't be told. */
    public static long of(Process p) {
        if (p == null || !p.isAlive()) return -1;
        try {
            if (Ffmpeg.WINDOWS) return windowsBroken ? -1 : windows(p.pid());
            Path status = Path.of("/proc", String.valueOf(p.pid()), "status");
            if (Files.isReadable(status)) {
                for (String line : Files.readAllLines(status)) {
                    if (line.startsWith("VmRSS:")) return Long.parseLong(line.replaceAll("[^0-9]", "")) * 1024;
                }
            }
        } catch (Throwable t) {
            if (Ffmpeg.WINDOWS) {
                windowsBroken = true;
                System.err.println("[clips] can't read the recorder's memory use: " + t);
            }
        }
        return -1;
    }

    /** PROCESS_MEMORY_COUNTERS.PagefileUsage (the commit charge) through K32GetProcessMemoryInfo. */
    private static long windows(long pid) {
        Function open = Function.getFunction("kernel32", "OpenProcess", Function.ALT_CONVENTION);
        Function info = Function.getFunction("kernel32", "K32GetProcessMemoryInfo", Function.ALT_CONVENTION);
        Function close = Function.getFunction("kernel32", "CloseHandle", Function.ALT_CONVENTION);
        Pointer h = (Pointer) open.invoke(Pointer.class, new Object[]{PROCESS_QUERY_LIMITED_INFORMATION, false, (int) pid});
        if (h == null) return -1;
        try {
            int p = Native.SIZE_T_SIZE;
            // DWORD cb, DWORD PageFaultCount, then 8 SIZE_T: PeakWorkingSetSize, WorkingSetSize, QuotaPeakPagedPoolUsage,
            // QuotaPagedPoolUsage, QuotaPeakNonPagedPoolUsage, QuotaNonPagedPoolUsage, PagefileUsage, PeakPagefileUsage.
            int size = 8 + 8 * p;
            Memory m = new Memory(size);
            m.clear();
            m.setInt(0, size);
            Object ok = info.invoke(Integer.class, new Object[]{h, m, size});
            if (!(ok instanceof Integer i) || i == 0) return -1;
            long off = 8L + 6L * p;
            return p == 8 ? m.getLong(off) : m.getInt(off) & 0xFFFFFFFFL;
        } finally {
            close.invoke(Integer.class, new Object[]{h});
        }
    }

    /** The PC's memory in bytes, or -1 when unknown. */
    public static long totalRam() {
        try {
            java.lang.management.OperatingSystemMXBean os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (os instanceof com.sun.management.OperatingSystemMXBean sun) return sun.getTotalMemorySize();
        } catch (Throwable ignored) {}
        return -1;
    }

    /**
     * Most memory the recorder may hold before Clips restarts it: a sixth of the PC's memory, between 1.5 and 4 GB
     * (2.5 GB on a 16 GB PC). A healthy recorder stays well under 1 GB even at 1440p 60 FPS; what's above that is
     * frames piling up because something fell behind.
     */
    public static long recorderCap() {
        long ram = totalRam();
        long gb = 1L << 30;
        if (ram <= 0) return 2 * gb;
        return Math.max(3 * gb / 2, Math.min(4 * gb, ram / 6));
    }
}
