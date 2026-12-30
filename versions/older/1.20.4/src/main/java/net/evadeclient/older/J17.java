package net.evadeclient.older;

import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;

/** Small things newer Java versions have built in: this version of the game runs on Java 17. */
public final class J17 {
    private J17() {}

    public static <T> T first(List<T> l) { return l.isEmpty() ? none() : l.get(0); }
    public static <T> T last(List<T> l) { return l.isEmpty() ? none() : l.get(l.size() - 1); }
    public static <T> T removeFirst(List<T> l) { return l.isEmpty() ? none() : l.remove(0); }
    public static <T> T removeLast(List<T> l) { return l.isEmpty() ? none() : l.remove(l.size() - 1); }
    public static <T> void addFirst(List<T> l, T t) { l.add(0, t); }

    public static <T> T first(Deque<T> l) { return l.getFirst(); }
    public static <T> T last(Deque<T> l) { return l.getLast(); }
    public static <T> T removeFirst(Deque<T> l) { return l.removeFirst(); }
    public static <T> T removeLast(Deque<T> l) { return l.removeLast(); }
    public static <T> void addFirst(Deque<T> l, T t) { l.addFirst(t); }

    public static <T> T removeFirst(LinkedHashSet<T> s) {
        Iterator<T> i = s.iterator();
        T t = i.next();
        i.remove();
        return t;
    }

    public static <A, B> A first(com.mojang.datafixers.util.Pair<A, B> p) { return p.getFirst(); }

    private static <T> T none() { throw new java.util.NoSuchElementException(); }

    public static int clamp(long v, int min, int max) { return (int) Math.min(max, Math.max(v, min)); }
    public static float clamp(float v, float min, float max) { return Math.min(max, Math.max(v, min)); }
    public static double clamp(double v, double min, double max) { return Math.min(max, Math.max(v, min)); }
    public static long ceilDiv(long a, long b) { return -Math.floorDiv(-a, b); }

    /** A short job on a thread of its own. */
    public static void start(Runnable job) {
        Thread t = new Thread(job, "Evade job");
        t.setDaemon(true);
        t.start();
    }
}
