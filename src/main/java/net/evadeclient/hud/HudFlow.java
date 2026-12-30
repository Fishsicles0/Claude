package net.evadeclient.hud;

import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.TextHudModule;

import java.util.ArrayList;
import java.util.List;

/**
 * The in-game HUD layout pass, run by {@link Hud} before the widgets draw (render-only: stored positions and the HUD
 * editor's own geometry are untouched):
 * <ol>
 *   <li><b>Shared column width.</b> Text chips with a background that sit in one left- or right-anchored column
 *       (same edge, stacked at most 6 units apart) all take the widest one's width, so the column has one clean edge.</li>
 *   <li><b>Safe margin.</b> Every widget is kept {@link #MARGIN} units inside every screen edge.</li>
 *   <li><b>Push-apart.</b> A widget that overlaps one drawn before it (with a {@link #GAP}-unit gap) moves away along
 *       the vertical axis, away from the edge it is anchored to, so nothing overprints at any size. In windows
 *       narrower than 1920 px, a widget that can't fit vertically moves to the same row on the opposite edge, or
 *       failing that steps sideways.</li>
 * </ol>
 * Costs a few comparisons per widget pair per frame; no allocation once warm. Render thread only.
 */
public final class HudFlow {
    private HudFlow() {}

    /** Safe margin to every screen edge and the minimum gap between widgets, in HUD units. */
    public static final int MARGIN = 6, GAP = 4;
    /** Off for tests that need the raw positions. */
    public static boolean enabled = true;

    private static final List<HudElementModule> SHOWN = new ArrayList<>();
    /** How often the layout is recomputed while nothing structural changes (50 ms). */
    private static final long REFRESH_NS = 50_000_000L;
    private static long lastRun;
    private static int lastW = -1, lastH = -1, lastCount = -1;

    /** Forces the next {@link #apply} to recompute (editor closed, a widget moved or toggled, tests). */
    public static void invalidate() { lastRun = 0; lastW = -1; }
    private static int[] rx = new int[32], ry = new int[32], rw = new int[32], rh = new int[32];
    /** The scoreboard sidebar (drawn by the game in its own place, never moved by this pass): widgets move off it. */
    private static boolean obs;
    private static int ox, oy, ow, oh;
    /** Widgets laid out in the last pass (their final boxes are rx..rh[0..placed)), for {@link #clearBelow}. */
    private static int placed;

    /** Lay out {@code widgets} (those about to draw) on a {@code sw} x {@code sh} HUD. */
    public static void apply(List<HudElementModule> widgets, int sw, int sh) {
        // Widget sizes and positions barely change frame to frame: re-run the layout at most every REFRESH_NS (or at
        // once when the HUD size or the number of widgets changes) and keep the last offsets in between. This keeps the
        // measuring cost off most frames (the HUD cost budget).
        long now = System.nanoTime();
        int count = widgets.size();
        if (enabled && sw == lastW && sh == lastH && count == lastCount && now - lastRun < REFRESH_NS) {
            for (HudElementModule el : widgets) { el.layoutDx = el.flowDx; el.layoutDy = el.flowDy; } // the last layout
            return;
        }
        lastRun = now; lastW = sw; lastH = sh; lastCount = count;
        SHOWN.clear();
        for (HudElementModule el : widgets) {
            el.layoutDx = el.layoutDy = el.flowDx = el.flowDy = 0;
            if (el instanceof net.evadeclient.module.visuals.Scoreboard) continue; // drawn where it is: the obstacle below
            if (el.isEnabled() && el.shouldShow() && el.scaledWidth() > 0 && el.scaledHeight() > 0) SHOWN.add(el);
        }
        int[] sb = null;
        try {
            var board = net.evadeclient.EvadeClient.modules == null ? null : net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.visuals.Scoreboard.class);
            if (board != null && enabled) sb = board.flowObstacle();
        } catch (RuntimeException e) {
            sb = null; // no sidebar to avoid this frame
        }
        obs = sb != null;
        if (obs) { ox = sb[0]; oy = sb[1]; ow = sb[2]; oh = sb[3]; }
        if (!enabled) { for (HudElementModule el : SHOWN) el.layoutMinWidth = 0; return; }
        // Place the widgets nearest their own anchor edge first, so push-apart moves the ones further in (a compass at
        // the very top stays there and the chip under it steps down), whatever order the modules were registered in.
        // A stable sort: ties keep the registration order, so the result is the same at every window size.
        SHOWN.sort(java.util.Comparator.comparingInt(el -> el.y < 0 ? sh - (el.resolveY(sh) + el.scaledHeight()) : el.resolveY(sh)));
        int n = SHOWN.size();
        if (rx.length < n) { rx = new int[n * 2]; ry = new int[n * 2]; rw = new int[n * 2]; rh = new int[n * 2]; }
        for (int i = 0; i < n; i++) {
            HudElementModule el = SHOWN.get(i);
            rx[i] = el.resolveX(sw); ry[i] = el.resolveY(sh); rw[i] = el.scaledWidth(); rh[i] = el.scaledHeight();
        }
        var win = net.minecraft.client.Minecraft.getInstance().getWindow();
        boolean narrow = win != null && win.getWidth() < 1920;
        // Push-apart runs at every size: it only ever moves a widget that overlaps another, so a clean layout is
        // untouched, and nothing overprints at 1080p either. The sideways fallback stays a small-window rule.

        // Shared column widths change only widths (never positions), so they run at every size: one clean edge per
        // column at 1080p too.
        columns(n, sw);
        for (int i = 0; i < n; i++) {
            HudElementModule el = SHOWN.get(i);
            int dx = 0, dy = 0;
            // 2. Safe margin.
            if (rx[i] < MARGIN) dx = MARGIN - rx[i];
            else if (rx[i] + rw[i] > sw - MARGIN) dx = sw - MARGIN - rx[i] - rw[i];
            if (ry[i] < MARGIN) dy = MARGIN - ry[i];
            else if (ry[i] + rh[i] > sh - MARGIN) dy = sh - MARGIN - ry[i] - rh[i];
            rx[i] += dx;
            ry[i] += dy;
            // 3. Push-apart against the widgets already placed (a few rounds: a move can land on another one).
            boolean up = el.y < 0;
            int startY = ry[i], startDy = dy;
            for (int round = 0; round < 4; round++) {
                boolean moved = false;
                for (int j = 0; j < i; j++) {
                    if (!overlaps(i, j)) continue;
                    int shift = up ? (ry[j] - GAP) - (ry[i] + rh[i]) : (ry[j] + rh[j] + GAP) - ry[i];
                    ry[i] += shift;
                    dy += shift;
                    moved = true;
                }
                if (overlapsObs(i)) {
                    // Off the sidebar: the shorter way, up or down, that stays on screen.
                    int upShift = (oy - GAP) - (ry[i] + rh[i]), downShift = (oy + oh + GAP) - ry[i];
                    boolean upFits = ry[i] + upShift >= MARGIN, downFits = ry[i] + rh[i] + downShift <= sh - MARGIN;
                    int shift = upFits && (!downFits || -upShift <= downShift) ? upShift : downShift;
                    ry[i] += shift;
                    dy += shift;
                    moved = true;
                }
                if (!moved) break;
            }
            // 3b. Still on another widget (pushed back and forth between the sidebar and a column) or off the screen:
            // the nearest free spot above or below, if there is one.
            if (overlapsAny(i) || ry[i] < MARGIN || ry[i] + rh[i] > sh - MARGIN) {
                int best = Integer.MIN_VALUE;
                for (int j = -1; j < i; j++) {
                    int top = j < 0 ? oy : ry[j], bottom = j < 0 ? oy + oh : ry[j] + rh[j];
                    if (j < 0 && !obs) continue;
                    for (int side = 0; side < 2; side++) {
                        ry[i] = side == 0 ? bottom + GAP : top - GAP - rh[i];
                        if (ry[i] < MARGIN || ry[i] + rh[i] > sh - MARGIN || overlapsAny(i)) continue;
                        if (best == Integer.MIN_VALUE || Math.abs(ry[i] - startY) < Math.abs(best - startY)) best = ry[i];
                    }
                }
                ry[i] = best == Integer.MIN_VALUE ? startY + dy - startDy : best;
                dy = startDy + ry[i] - startY;
            }
            // 4. Sideways fallback: when the column is too tall for the window (the vertical push would leave the
            // screen, or it still overlaps), keep the widget's own row and step it sideways, towards the screen centre,
            // past every widget it overlaps.
            if (narrow && el.x != HudElementModule.CENTER && (ry[i] < MARGIN || ry[i] + rh[i] > sh - MARGIN || overlapsAny(i))) {
                ry[i] = startY;
                dy = startDy;
                boolean right = el.x < 0;
                // 4a. First try the mirrored column on the other side of the screen (CRITIQUE5: stepping sideways put
                // the potions beside the crosshair and Keystrokes under the editor dock at 854x480, while the other
                // edge was empty). The widget keeps its row there, pushed down or up only as far as it fits.
                int keepX = rx[i];
                rx[i] = right ? MARGIN : sw - MARGIN - rw[i];
                for (int round = 0; round < 4 && overlapsAny(i); round++) {
                    for (int j = 0; j < i; j++) {
                        if (!overlaps(i, j)) continue;
                        ry[i] += up ? (ry[j] - GAP) - (ry[i] + rh[i]) : (ry[j] + rh[j] + GAP) - ry[i];
                    }
                    if (overlapsObs(i)) ry[i] += up ? (oy - GAP) - (ry[i] + rh[i]) : (oy + oh + GAP) - ry[i];
                }
                if (ry[i] >= MARGIN && ry[i] + rh[i] <= sh - MARGIN && !overlapsAny(i)) {
                    dx += rx[i] - keepX;
                    dy += ry[i] - startY;
                    el.layoutDx = el.flowDx = dx;
                    el.layoutDy = el.flowDy = dy;
                    continue;
                }
                rx[i] = keepX;
                ry[i] = startY;
                for (int round = 0; round < 4 && overlapsAny(i); round++) {
                    for (int j = 0; j < i; j++) {
                        if (!overlaps(i, j)) continue;
                        int shift = right ? (rx[j] - GAP) - (rx[i] + rw[i]) : (rx[j] + rw[j] + GAP) - rx[i];
                        rx[i] += shift;
                        dx += shift;
                    }
                    if (overlapsObs(i)) {
                        int shift = right ? (ox - GAP) - (rx[i] + rw[i]) : (ox + ow + GAP) - rx[i];
                        rx[i] += shift;
                        dx += shift;
                    }
                }
                if (rx[i] < MARGIN) { dx += MARGIN - rx[i]; rx[i] = MARGIN; }
                else if (rx[i] + rw[i] > sw - MARGIN) { dx -= rx[i] + rw[i] - (sw - MARGIN); rx[i] = sw - MARGIN - rw[i]; }
            }
            el.layoutDx = el.flowDx = dx;
            el.layoutDy = el.flowDy = dy;
        }
        placed = n;
        joins(n);
    }

    /** Join Stacked Widgets (Client Settings): whether it is on. */
    private static boolean joinOn() {
        var mods = net.evadeclient.EvadeClient.modules;
        var cs = mods == null ? null : mods.get(net.evadeclient.module.client.ClientSettings.class);
        return cs != null && cs.joinHud.get();
    }

    /**
     * Join Stacked Widgets: text chips with a background in one column (same edge, same width and scale, same joinable
     * Background Style and opacity, at most {@link #JOIN_GAP} units apart) share one panel. Each one reaches half the
     * gap towards its neighbour; positions don't change. Off: every widget keeps its own box.
     */
    private static void joins(int n) {
        for (int i = 0; i < n; i++) { HudElementModule e = SHOWN.get(i); e.joinUp = e.joinDown = e.joinColumn = 0; }
        if (!joinOn()) return;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, java.util.Comparator.comparingInt(i -> ry[i]));
        boolean[] hasAbove = new boolean[n];
        int[] below = new int[n];
        java.util.Arrays.fill(below, -1);
        for (int a = 0; a < n; a++) {
            int i = order[a];
            if (!joinable(SHOWN.get(i))) continue;
            for (int b = a + 1; b < n; b++) {
                int j = order[b];
                int gap = ry[j] - (ry[i] + rh[i]);
                if (gap > JOIN_GAP) break;
                if (gap < 0 || hasAbove[j] || !joinable(SHOWN.get(j)) || !sameColumn(i, j)) continue;
                below[i] = j;
                hasAbove[j] = true;
                HudElementModule up = SHOWN.get(i), down = SHOWN.get(j);
                up.joinDown = gap / 2;
                down.joinUp = gap - gap / 2;
                break;
            }
        }
        for (int i = 0; i < n; i++) {
            if (hasAbove[i] || below[i] < 0) continue;
            int last = i;
            while (below[last] >= 0) last = below[last];
            SHOWN.get(i).joinColumn = ry[last] + rh[last] - ry[i];
        }
    }

    /** Units apart that still join (the push-apart gap is 4; stacks and snapping leave 2 to 6). */
    static final int JOIN_GAP = 8;

    private static boolean joinable(HudElementModule el) {
        return chip(el) && net.evadeclient.hud.HudDraw.joinable(el.backgroundStyle.get());
    }

    private static boolean sameColumn(int i, int j) {
        HudElementModule a = SHOWN.get(i), b = SHOWN.get(j);
        return rx[i] == rx[j] && rw[i] == rw[j] && a.scale.getFloat() == b.scale.getFloat()
                && a.backgroundStyle.get().equals(b.backgroundStyle.get()) && a.opacity.getFloat() == b.opacity.getFloat();
    }

    /**
     * The y (GUI px) at or below {@code y} where a {@code w} x {@code h} badge at x in GUI px clears every widget of the
     * last layout pass (the replay REC badge sits under the Watermark instead of on it).
     */
    public static int clearBelow(int x, int y, int w, int h) {
        float k = Hud.scale();
        for (int round = 0; round < 4; round++) {
            boolean moved = false;
            for (int i = 0; i < placed && i < SHOWN.size(); i++) {
                int x1 = Math.round(rx[i] * k), y1 = Math.round(ry[i] * k), x2 = Math.round((rx[i] + rw[i]) * k), y2 = Math.round((ry[i] + rh[i]) * k);
                if (x < x2 && x1 < x + w && y < y2 && y1 < y + h) { y = y2 + 3; moved = true; }
            }
            if (!moved) break;
        }
        return y;
    }

    /** Clear the offsets after the HUD has drawn (other code that draws widgets sees raw positions). */
    public static void clear(List<HudElementModule> widgets) {
        for (HudElementModule el : widgets) el.layoutDx = el.layoutDy = 0; // the cached flowDx/flowDy stay for the next frame
    }

    private static boolean overlapsAny(int i) {
        for (int j = 0; j < i; j++) if (overlaps(i, j)) return true;
        return overlapsObs(i);
    }

    private static boolean overlapsObs(int i) {
        return obs && rx[i] < ox + ow + GAP && ox < rx[i] + rw[i] + GAP && ry[i] < oy + oh + GAP && oy < ry[i] + rh[i] + GAP;
    }

    private static boolean overlaps(int i, int j) {
        return rx[i] < rx[j] + rw[j] + GAP && rx[j] < rx[i] + rw[i] + GAP && ry[i] < ry[j] + rh[j] + GAP && ry[j] < ry[i] + rh[i] + GAP;
    }

    /** 1. Text chips stacked in one edge-anchored column share the widest natural width. */
    private static void columns(int n, int sw) {
        for (int i = 0; i < n; i++) SHOWN.get(i).layoutMinWidth = 0;
        boolean[] done = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (done[i] || !chip(SHOWN.get(i))) continue;
            HudElementModule a = SHOWN.get(i);
            boolean right = a.x < 0;
            int edge = right ? rx[i] + rw[i] : rx[i];
            List<Integer> group = new ArrayList<>();
            group.add(i);
            done[i] = true;
            boolean grew = true;
            while (grew) {
                grew = false;
                for (int j = 0; j < n; j++) {
                    if (done[j] || !chip(SHOWN.get(j)) || (SHOWN.get(j).x < 0) != right) continue;
                    if (Math.abs((right ? rx[j] + rw[j] : rx[j]) - edge) > 2) continue;
                    if (SHOWN.get(j).scale.getFloat() != a.scale.getFloat()) continue;
                    for (int g : group) {
                        int gap = Math.max(ry[j] - (ry[g] + rh[g]), ry[g] - (ry[j] + rh[j]));
                        if (gap >= -1 && gap <= 6) { group.add(j); done[j] = true; grew = true; break; }
                    }
                }
            }
            if (group.size() < 2) continue;
            int max = 0;
            for (int g : group) max = Math.max(max, SHOWN.get(g).naturalWidth);
            for (int g : group) {
                HudElementModule el = SHOWN.get(g);
                el.layoutMinWidth = max;
                // Use the shared width for this frame's geometry too, keeping the anchored edge.
                int w = Math.round(max * el.scale.getFloat());
                if (right) rx[g] = rx[g] + rw[g] - w;
                rw[g] = w;
            }
        }
    }

    private static boolean chip(HudElementModule el) {
        return el instanceof TextHudModule && el.background.get() && el.x != HudElementModule.CENTER;
    }
}
