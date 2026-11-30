package net.evadeclient.util;

import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Evade's toasts (GUI 3.0, spec 6.12), e.g. "Zoom enabled" when you use a keybind. Each toast is a 260 x 44 e4 card
 * (up to 320 wide) with a status icon in a tinted circle, the title in STRONG n950, the body in SMALL n800 (never
 * red) and a time hairline in the status colour along the bottom. Always the smooth font (the pixel font in the
 * Classic theme). In game they stack at the middle of the right edge; while a menu is open they stack from the
 * top-right corner, below the screen's close button. At most three show, with a "+N more" chip; the same title and
 * body pushed again within 3 seconds merges into the showing toast with a ×N count and restarts its timer. Hovering
 * a toast (in a menu) pauses its timer. Safe to push from any thread.
 */
public final class Notifications {
    /** The toast's status: neutral info, good news, a warning, or an error. */
    public enum Level { INFO, SUCCESS, WARN, ERROR }

    /** An inline action chip on a toast ("Join", "Dismiss"). Clicking it runs {@code run} and closes the toast. */
    public record Action(String label, Runnable run) {}

    /** A vanilla system toast that can be shown as an Evade toast instead ({@code mixin/SystemToastMixin}). */
    public interface SystemToastRoute {
        void evade$route();
    }

    /** Whether game and mod system toasts are shown in Evade's style (Client Settings: Evade Toasts). */
    public static boolean routeSystemToasts() {
        var mods = net.evadeclient.EvadeClient.modules;
        var cs = mods == null ? null : mods.get(net.evadeclient.module.client.ClientSettings.class);
        return cs == null || cs.evadeToasts.get();
    }

    private static final class Toast {
        final String title, text;
        final Level level;
        List<Action> actions = List.of();
        final long life;
        long start, paused;
        int count = 1;
        float y = Float.NaN, alpha = 1f;

        Toast(String title, String text, Level level, long start, long life) {
            this.title = title; this.text = text; this.level = level; this.start = start; this.life = life;
        }

        long age(long now) { return now - start - paused; }
    }

    private static final List<Toast> toasts = new ArrayList<>();
    private static final long LIFE = 2200, MERGE_MS = 3000;
    /** Longest a toast may stay up (server notifications ask for their own time). */
    public static final long MAX_LIFE = 15_000;
    private static final int W = 260, MAX_W = 280, H = 44, GAP = 6, VISIBLE = 3, KEEP = 8;
    /** Within this many GUI px of the cursor a toast fades to {@link #NEAR_ALPHA} and its timer pauses. */
    private static final float NEAR = 24f, NEAR_ALPHA = 0.25f;
    private static long lastFrame;
    /** A screen whose own chrome sits in the top-right corner (the Evade menu's close button) sets the GUI y the toasts
     *  start below while it is open, and puts it back to -1 when it closes. */
    public static int screenTopInset = -1;
    /** The right edge (GUI px) of the open screen's window, or -1: toasts then sit inside it, 16 px from that edge, so
     *  they never straddle the window's border. Set together with {@link #screenTopInset}. */
    public static int screenRightInset = -1;
    /** Action chips drawn last frame, in GUI px (render thread). */
    private static final List<float[]> CHIPS = new ArrayList<>();
    private static final List<Runnable> CHIP_ACTIONS = new ArrayList<>();
    private static final List<Toast> CHIP_TOASTS = new ArrayList<>();

    private Notifications() {}

    public static void push(String title, String text, boolean good) {
        push(title, text, good ? Level.SUCCESS : Level.INFO, LIFE);
    }

    /** A toast with inline action chips (at most two, e.g. "Join" and "Dismiss"); they work while a screen is open. */
    public static void push(String title, String text, Level level, long lifeMs, List<Action> actions) {
        push(title, text, level, lifeMs);
        synchronized (toasts) {
            if (!toasts.isEmpty() && actions != null) toasts.getLast().actions = List.copyOf(actions.subList(0, Math.min(2, actions.size())));
        }
    }

    /**
     * A click on the open screen (GUI px): runs the action chip under it, if any, and closes that toast. Returns true
     * when it used the click. Hooked for every screen in {@code EvadeClient}.
     */
    public static boolean mouseClicked(double x, double y) {
        for (int i = CHIPS.size() - 1; i >= 0; i--) {
            float[] r = CHIPS.get(i);
            if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) {
                Toast t = CHIP_TOASTS.get(i);
                synchronized (toasts) { toasts.remove(t); }
                CHIP_ACTIONS.get(i).run();
                return true;
            }
        }
        return false;
    }

    /** A toast with its own level and time on screen ({@code lifeMs}, kept between 0.5 and 15 seconds). */
    public static void push(String title, String text, Level level, long lifeMs) {
        long life = Math.max(500, Math.min(MAX_LIFE, lifeMs));
        String ti = title == null ? "" : title, te = text == null ? "" : text;
        Level lv = level == null ? Level.INFO : level;
        long now = System.currentTimeMillis();
        synchronized (toasts) {
            for (Toast t : toasts) {
                if (t.title.equals(ti) && t.text.equals(te) && t.level == lv && now - t.start < MERGE_MS + t.paused) {
                    t.count++;
                    t.start = now; // restart its timer
                    t.paused = 0;
                    return;
                }
            }
            toasts.add(new Toast(ti, te, lv, now, life));
            while (toasts.size() > KEEP) toasts.removeFirst();
        }
    }

    /** The toasts showing now, as "title|body|count" (tests). */
    public static List<String> snapshot() {
        synchronized (toasts) {
            List<String> out = new ArrayList<>();
            for (Toast t : toasts) out.add(t.title + "|" + t.text + "|" + t.count);
            return out;
        }
    }

    /** Remove every toast (tests). */
    public static void clear() {
        synchronized (toasts) { toasts.clear(); }
    }

    /** Draws the live toasts in HUD units (see {@link net.evadeclient.hud.Hud#scale()}). */
    public static void render(DrawContext ctx) {
        long now = System.currentTimeMillis();
        long frameDt = lastFrame == 0 ? 0 : Math.min(100, now - lastFrame);
        lastFrame = now;
        List<Toast> live;
        synchronized (toasts) {
            toasts.removeIf(t -> t.age(now) > t.life);
            if (toasts.isEmpty()) return;
            live = new ArrayList<>(toasts);
        }
        // The built-in clip recorder films the finished frame: keep toasts out of it unless the player opted in
        // ("Show Overlays In Clips"). Clips shows its own state in the window title meanwhile. Toasts still expire
        // on time above, so none pops up stale once recording stops.
        if (net.evadeclient.module.misc.Clips.hideOverlays()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer tr = mc.textRenderer;
        Tokens.refresh();
        boolean smooth = !Theme.square;
        float k = net.evadeclient.hud.Hud.scale();
        int sw = Math.round(ctx.getScaledWindowWidth() / k), sh = Math.round(ctx.getScaledWindowHeight() / k);
        int maxW = Math.max(120, Math.min(MAX_W, sw - 16));
        boolean menu = mc.currentScreen != null;
        // Below a screen's header close button when one is open (Evade screens put it in the top-right corner).
        // The safe lane: in game, the middle of the right edge; on a screen that tells us where its header ends
        // (screenTopInset), below that header; on any other screen, the bottom-right corner (16 px insets), stacking
        // upward, so no toast ever lands on a screen's header, tabs or close button.
        boolean bottomLane = menu && screenTopInset < 0;
        int top = menu ? (screenTopInset >= 0 ? Math.round(screenTopInset / k) + 8 : 16) : sh / 2 - 40;
        // Inside the window: the stack's right edge is 16 px in from the window's right edge.
        int laneRight = menu && screenRightInset > 0 ? Math.round(screenRightInset / k) - 16 : sw - (menu ? 8 : net.evadeclient.hud.HudFlow.MARGIN); // in game: the HUD's own right margin
        CHIPS.clear();
        CHIP_ACTIONS.clear();
        CHIP_TOASTS.clear();
        double mx = mc.mouse.getX() * ctx.getScaledWindowWidth() / Math.max(1, mc.getWindow().getWidth()) / k;
        double my = mc.mouse.getY() * ctx.getScaledWindowHeight() / Math.max(1, mc.getWindow().getHeight()) / k;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(k, k);
        float fade = Theme.fade;
        try {
            int shown = Math.min(VISIBLE, live.size());
            if (bottomLane) top = sh - 16 - shown * (H + GAP) + GAP - (live.size() > shown ? 20 : 0);
            float y = top;
            for (int i = live.size() - shown; i < live.size(); i++) { // newest at the bottom of the stack
                Toast t = live.get(i);
                long age = t.age(now);
                int dIn = Motion.duration(Motion.DUR_BASE), dOut = Motion.duration(Math.round(Motion.DUR_BASE * 0.75f));
                float in = dIn == 0 ? 1 : Motion.standard(Math.min(1, age / (float) dIn));
                float out = dOut == 0 ? (age < t.life ? 1 : 0) : Motion.clamp01((t.life - age) / (float) dOut);
                String title = t.count > 1 ? t.title + "  ×" + t.count : t.title;
                int w = Math.min(maxW, Math.max(W, 56 + Math.max(UiFont.width(tr, title, Role.STRONG, smooth), UiFont.width(tr, t.text, Role.SMALL, smooth)) + 14));
                // Reflow: each toast glides to its slot (a spring would need per-toast state; an exponential ease is
                // frame-rate independent and settles in about 200 ms).
                if (Float.isNaN(t.y)) t.y = y;
                else t.y += (y - t.y) * (Motion.level() == Motion.Level.OFF ? 1f : 1f - (float) Math.exp(-frameDt / 60.0));
                float slide = Motion.decorative() ? (1 - in) * 24 : 0;
                float exitUp = Motion.decorative() ? (1 - out) * -8 : 0;
                float vis = Math.min(in, out);
                float x = laneRight - w + slide;
                float ty = t.y + exitUp;
                // Proximity fade: near the cursor a toast turns see-through and waits, so it never hides what the
                // player is reaching for.
                double ddx = Math.max(Math.max(x - mx, 0), mx - (x + w)), ddy = Math.max(Math.max(ty - my, 0), my - (ty + H));
                boolean near = menu && Math.hypot(ddx, ddy) < NEAR;
                if (near) t.paused += frameDt;
                float nearTarget = near ? NEAR_ALPHA : 1f;
                t.alpha += (nearTarget - t.alpha) * (Motion.level() == Motion.Level.OFF ? 1f : 1f - (float) Math.exp(-frameDt / 70.0));
                Theme.fade = fade * vis * t.alpha;
                m.pushMatrix();
                m.translate(Theme.snap(ctx, x), Theme.snap(ctx, ty));
                try {
                    drawToast(ctx, tr, smooth, t, title, w, now);
                    if (menu && !t.actions.isEmpty()) { // record the chips' screen rects for clicks
                        int cx = w - 10;
                        for (int a = t.actions.size() - 1; a >= 0; a--) {
                            Action act = t.actions.get(a);
                            int cw = chipWidth(tr, smooth, act.label());
                            cx -= cw;
                            float sx = (Theme.snap(ctx, x) + cx) * k, sy = (Theme.snap(ctx, ty) + (H - CHIP_H) / 2f) * k;
                            CHIPS.add(new float[]{sx, sy, sx + cw * k, sy + CHIP_H * k});
                            CHIP_ACTIONS.add(act.run());
                            CHIP_TOASTS.add(t);
                            cx -= 6;
                        }
                    }
                } finally {
                    m.popMatrix();
                }
                y += (H + GAP) * Math.max(0.0f, out);
            }
            if (live.size() > shown) {
                Theme.fade = fade;
                String more = "+" + (live.size() - shown) + " more";
                int cw = UiFont.width(tr, more, Role.TINY, smooth) + 12;
                float cx = laneRight - cw, cy = y;
                Paint.pill(ctx, cx, cy, cx + cw, cy + 14, Theme.alpha(Tokens.N300, 0.94f));
                UiFont.draw(ctx, tr, more, Math.round(cx + 6), Math.round(UiFont.centredY(Role.TINY, cy + 7, smooth)), Tokens.N800, Role.TINY, smooth);
            }
        } finally {
            Theme.fade = fade;
            m.popMatrix();
        }
    }

    /** One toast drawn at (x, y), {@code w} wide, without the queue (the kit gallery and screenshots). */
    public static void preview(DrawContext ctx, int x, int y, int w, Level level, String title, String body, int count) {
        Tokens.refresh();
        Toast t = new Toast(title, body, level, System.currentTimeMillis() - 700, 2200);
        t.count = count;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        try {
            drawToast(ctx, MinecraftClient.getInstance().textRenderer, !Theme.square, t, count > 1 ? title + "  \u00D7" + count : title, w,
                    System.currentTimeMillis());
        } finally {
            m.popMatrix();
        }
    }

    private static void drawToast(DrawContext ctx, TextRenderer tr, boolean smooth, Toast t, String title, int w, long now) {
        int status = switch (t.level) {
            case SUCCESS -> Tokens.OK;
            case WARN -> Tokens.WARN;
            case ERROR -> Tokens.DANGER;
            default -> Tokens.INFO;
        };
        String icon = switch (t.level) {
            case SUCCESS -> "check";
            case WARN -> "warn";
            case ERROR -> "error";
            default -> "info";
        };
        // Opaque (n300 at 97%) everywhere: what is under a toast never reads through it.
        Paint.surface(ctx, 0, 0, w, H, Tokens.R_MD, Tokens.E4.withFill(Theme.alpha(Tokens.N300, 0.97f)).noAmbient(), 0, Float.NaN);
        // Leading icon in a status-tinted circle.
        Paint.circle(ctx, 8 + 14, H / 2f, 28, Theme.alpha(status, 0.16f));
        Icons.draw(ctx, icon, 8 + 14 - 8, Math.round(H / 2f - 8), 16, status);
        int chips = 0;
        for (Action a : t.actions) chips += chipWidth(tr, smooth, a.label()) + 6;
        int tx = 8 + 28 + 10, maxText = w - tx - 10 - chips;
        // The legibility floor: at a small device scale the lines step up a role so thin stems never break up.
        float k = Theme.deviceScale(ctx);
        Role titleRole = UiFont.floorRole(Role.STRONG, k), bodyRole = UiFont.floorRole(Role.SMALL, k);
        boolean body = !t.text.isEmpty();
        float titleY = body ? H / 2f - 6 : H / 2f, bodyY = H / 2f + 7;
        UiFont.draw(ctx, tr, fit(tr, title, titleRole, smooth, maxText), tx, Math.round(UiFont.centredY(titleRole, titleY, smooth)), Tokens.N950, titleRole, smooth);
        if (body) UiFont.draw(ctx, tr, fit(tr, t.text, bodyRole, smooth, maxText), tx, Math.round(UiFont.centredY(bodyRole, bodyY, smooth)), Tokens.N800, bodyRole, smooth);
        // Action chips, right-aligned: the last one is the primary verb (accent text), the others ghost.
        int cx = w - 10;
        for (int a = t.actions.size() - 1; a >= 0; a--) {
            String label = t.actions.get(a).label();
            int cw = chipWidth(tr, smooth, label);
            cx -= cw;
            float cy = (H - CHIP_H) / 2f;
            boolean primary = a == t.actions.size() - 1;
            if (primary) Paint.rect(ctx, cx, cy, cx + cw, cy + CHIP_H, Tokens.R_SM, Tokens.N250);
            Paint.ring(ctx, cx, cy, cx + cw, cy + CHIP_H, Tokens.R_SM, Theme.alpha(0xFFFFFFFF, primary ? 0.10f : 0.06f), 1);
            UiFont.draw(ctx, tr, label, cx + 8, Math.round(UiFont.centredY(Role.LABEL, cy + CHIP_H / 2f, smooth)), primary ? Tokens.A400 : Tokens.N800, Role.LABEL, smooth);
            cx -= 6;
        }
        // Time hairline along the bottom, inside the rounded corners.
        float remaining = Math.max(0f, 1f - t.age(now) / (float) t.life);
        float hw = (w - 2 * Tokens.R_MD) * remaining;
        // A faint full-width track under it, so a part-run bar reads as time left rather than a bar cut short.
        Paint.rect(ctx, Tokens.R_MD, H - 2, w - Tokens.R_MD, H - 1, 0.5f, Theme.alpha(0xFFFFFFFF, 0.06f));
        if (hw > 0.5f) Paint.rect(ctx, Tokens.R_MD, H - 2, Tokens.R_MD + hw, H - 1, 0.5f, Theme.alpha(status, 0.6f));
    }

    private static final int CHIP_H = 20;

    private static int chipWidth(TextRenderer tr, boolean smooth, String label) {
        return UiFont.width(tr, label, Role.LABEL, smooth) + 16;
    }

    /** {@code s} cut to {@code width} pixels, ending in an ellipsis when it had to be shortened. */
    private static String fit(TextRenderer tr, String s, Role r, boolean smooth, int width) {
        if (UiFont.width(tr, s, r, smooth) <= width) return s;
        String e = "…";
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (UiFont.width(tr, s.substring(0, mid).stripTrailing() + e, r, smooth) <= width) lo = mid; else hi = mid - 1;
        }
        return s.substring(0, lo).stripTrailing() + e;
    }
}
