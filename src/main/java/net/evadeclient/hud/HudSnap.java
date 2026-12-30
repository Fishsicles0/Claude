package net.evadeclient.hud;

/**
 * The HUD editor's magnetic snapping along one axis. A dragged widget is caught by the screen's safe edges and centre,
 * the edges and centres of the other widgets, the layout's own gap next to them, and equal spacing between two others.
 * Once caught it holds on until it is pulled {@link #HOLD} units away, so a small hand tremor never shakes it loose.
 *
 * <p>Works on plain numbers (HUD units), knows nothing of Minecraft and allocates nothing while dragging.
 */
public final class HudSnap {
    /** How close (HUD units) a widget is caught, and how far it must be pulled to let go. */
    public static final int CATCH = 5, HOLD = 8;

    /** What the widget is caught by. */
    public enum Kind { NONE, SCREEN, CENTRE, LINE, GAP, EVEN }

    /** The other widgets on this axis: start, end, and their start and end across it. */
    private int[] lo = new int[32], hi = new int[32], crossLo = new int[32], crossHi = new int[32];
    private int n;

    // The result of the last solve.
    public Kind kind = Kind.NONE;
    /** Where the widget starts, and the guide line's place on this axis. */
    public int at, line;
    /** How far the guide runs across the axis (from, to); the whole screen when {@code from > to}. */
    public int from, to;
    /** For {@link Kind#EVEN}: the two equal gaps (start and end of each) and their size. */
    public int gapA, gapB, gap;

    private int bestDist, heldAt;
    private boolean held;

    /** Forget the hold (a new drag). */
    public void release() { held = false; kind = Kind.NONE; }

    public void clear() { n = 0; }

    /** Another widget to line up with. */
    public void add(int start, int size, int crossStart, int crossSize) {
        if (n == lo.length) {
            lo = java.util.Arrays.copyOf(lo, n * 2);
            hi = java.util.Arrays.copyOf(hi, n * 2);
            crossLo = java.util.Arrays.copyOf(crossLo, n * 2);
            crossHi = java.util.Arrays.copyOf(crossHi, n * 2);
        }
        lo[n] = start; hi[n] = start + size; crossLo[n] = crossStart; crossHi[n] = crossStart + crossSize;
        n++;
    }

    /**
     * Snap a widget of {@code size} that wants to start at {@code pos} on a {@code screen}-long axis; it covers
     * {@code cross}..{@code cross + crossSize} across it. Returns where it should start, always inside the margins.
     */
    public int solve(int pos, int size, int screen, int cross, int crossSize, int margin, int spacing) {
        int max = Math.max(margin, screen - margin - size);
        boolean wasHeld = held;
        kind = Kind.NONE;
        at = pos;
        bestDist = CATCH + 1;

        tryAt(pos, margin, Kind.SCREEN, margin, 1, 0, margin, max);
        tryAt(pos, max, Kind.SCREEN, screen - margin, 1, 0, margin, max);
        tryAt(pos, screen / 2 - size / 2, Kind.CENTRE, screen / 2, 1, 0, margin, max);
        int cEnd = cross + crossSize;
        for (int i = 0; i < n; i++) {
            int f = Math.min(cross, crossLo[i]), t = Math.max(cEnd, crossHi[i]), mid = (lo[i] + hi[i]) / 2;
            tryAt(pos, lo[i], Kind.LINE, lo[i], f, t, margin, max);
            tryAt(pos, hi[i] - size, Kind.LINE, hi[i], f, t, margin, max);
            tryAt(pos, mid - size / 2, Kind.LINE, mid, f, t, margin, max);
            tryAt(pos, hi[i], Kind.LINE, hi[i], f, t, margin, max);
            tryAt(pos, lo[i] - size, Kind.LINE, lo[i], f, t, margin, max);
            if (cross < crossHi[i] && cEnd > crossLo[i]) { // beside it: the layout's own gap
                tryAt(pos, hi[i] + spacing, Kind.GAP, hi[i] + spacing, f, t, margin, max);
                tryAt(pos, lo[i] - spacing - size, Kind.GAP, lo[i] - spacing, f, t, margin, max);
            }
        }
        even(pos, size, cross, cEnd, margin, max);
        // Keep what it was caught by until it is pulled clear, unless something else is much closer.
        if (kind == Kind.NONE && wasHeld && Math.abs(pos - heldAt) <= HOLD) {
            bestDist = HOLD + 1;
            int keep = heldAt;
            solveHeld(keep, size, screen, cross, cEnd, margin, max, spacing);
        }
        held = kind != Kind.NONE;
        if (held) heldAt = at;
        return Math.max(margin, Math.min(max, at));
    }

    /** Find again what sits exactly at {@code keep}, so the guide drawn while holding on is the right one. */
    private void solveHeld(int keep, int size, int screen, int cross, int cEnd, int margin, int max, int spacing) {
        bestDist = 1;
        tryAt(keep, margin, Kind.SCREEN, margin, 1, 0, margin, max);
        tryAt(keep, max, Kind.SCREEN, screen - margin, 1, 0, margin, max);
        tryAt(keep, screen / 2 - size / 2, Kind.CENTRE, screen / 2, 1, 0, margin, max);
        for (int i = 0; i < n; i++) {
            int f = Math.min(cross, crossLo[i]), t = Math.max(cEnd, crossHi[i]), mid = (lo[i] + hi[i]) / 2;
            tryAt(keep, lo[i], Kind.LINE, lo[i], f, t, margin, max);
            tryAt(keep, hi[i] - size, Kind.LINE, hi[i], f, t, margin, max);
            tryAt(keep, mid - size / 2, Kind.LINE, mid, f, t, margin, max);
            tryAt(keep, hi[i], Kind.LINE, hi[i], f, t, margin, max);
            tryAt(keep, lo[i] - size, Kind.LINE, lo[i], f, t, margin, max);
            if (cross < crossHi[i] && cEnd > crossLo[i]) {
                tryAt(keep, hi[i] + spacing, Kind.GAP, hi[i] + spacing, f, t, margin, max);
                tryAt(keep, lo[i] - spacing - size, Kind.GAP, lo[i] - spacing, f, t, margin, max);
            }
        }
        even(keep, size, cross, cEnd, margin, max);
    }

    private void tryAt(int pos, int target, Kind k, int guide, int f, int t, int margin, int max) {
        if (target < margin || target > max) return;
        int d = Math.abs(pos - target);
        if (d >= bestDist) return;
        bestDist = d;
        kind = k;
        at = target;
        line = guide;
        from = f;
        to = t;
    }

    /** Equal spacing with two widgets in the same row or column: between them, or carrying their gap on past either. */
    private void even(int pos, int size, int cross, int cEnd, int margin, int max) {
        for (int a = 0; a < n; a++) {
            if (cross >= crossHi[a] || cEnd <= crossLo[a]) continue;
            for (int b = 0; b < n; b++) {
                if (a == b || cross >= crossHi[b] || cEnd <= crossLo[b]) continue;
                int g = lo[b] - hi[a];
                if (g <= 0 || !neighbours(a, b, cross, cEnd)) continue;
                int mid = Math.max(cross, Math.max(crossLo[a], crossLo[b])) / 2 + Math.min(cEnd, Math.min(crossHi[a], crossHi[b])) / 2;
                if (g > size) evenAt(pos, hi[a] + (g - size) / 2, (g - size) / 2, hi[a], hi[a] + (g - size) / 2 + size, mid, margin, max);
                evenAt(pos, hi[b] + g, g, hi[a], hi[b], mid, margin, max);
                evenAt(pos, lo[a] - g - size, g, lo[a] - g, hi[a], mid, margin, max);
            }
        }
    }

    /** Nothing else of this row or column sits between {@code a} and {@code b}. */
    private boolean neighbours(int a, int b, int cross, int cEnd) {
        for (int i = 0; i < n; i++)
            if (i != a && i != b && cross < crossHi[i] && cEnd > crossLo[i] && lo[i] < lo[b] && hi[i] > hi[a]) return false;
        return true;
    }

    private void evenAt(int pos, int target, int g, int first, int second, int mid, int margin, int max) {
        int before = bestDist;
        tryAt(pos, target, Kind.EVEN, mid, 1, 0, margin, max);
        if (bestDist < before) { gap = g; gapA = first; gapB = second; }
    }
}
