package net.evadeclient.util;

import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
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
        String title, text;
        Level level;
        List<Action> actions = List.of();
        final long life;
        /** Set for a mod turned on or off with its key: pressing it again updates this toast in place. */
        String toggleKey;
        long start, paused;
        int count = 1;
        float y = Float.NaN, alpha = 1f;

        Toast(String title, String text, Level level, long start, long life) {
            this.title = title; this.text = text; this.level = level; this.start = start; this.life = life;
        }

        long age(long now) { return now - start - paused; }
    }

    private static final List<Toast> toasts = new ArrayList<>();
    private static final long MERGE_MS = 3000, TOGGLE_LIFE = 1800;
    /** Longest a toast may stay up (server notifications ask for their own time). */
    public static final long MAX_LIFE = 15_000;
    private static final int W = 260, MAX_W = 280, H = 44, H2 = 58, GAP = 6, VISIBLE = 3, KEEP = 8;
    /** Within this many GUI px of the cursor a toast fades to {@link #NEAR_ALPHA} and its timer pauses. */
    private static final float NEAR = 24f, NEAR_ALPHA = 0.25f;
    private static long lastFrame;
    /** A screen whose own chrome sits in the top-right corner (the Evade menu's close button) sets the GUI y the toasts
     *  start below while it is open, and puts it back to -1 when it closes. */
    public static int screenTopInset = -1;
    /** The right edge (GUI px) of the open screen's window, or -1: toasts then sit inside it, 16 px from that edge, so
     *  they never straddle the window's border. Set together with {@link #screenTopInset}. */
    public static int screenRightInset = -1;
    /** The bottom edge (GUI px) of the open screen's window, or -1. When set, toasts dock at the bottom of the
     *  window, 16 px in, stacking upward (newest at the bottom), so they never cover a title, tab or the header's
     *  controls. Set by panels together with {@link #screenRightInset}; back to -1 when they close. */
    public static int screenBottomInset = -1;
    /** Action chips drawn last frame, in GUI px (render thread). */
    private static final List<float[]> CHIPS = new ArrayList<>();
    private static final List<Runnable> CHIP_ACTIONS = new ArrayList<>();
    private static final List<Toast> CHIP_TOASTS = new ArrayList<>();
    /** Whole toasts drawn last frame, in GUI px: a click on one (in a menu) dismisses it. */
    private static final List<float[]> CARDS = new ArrayList<>();
    private static final List<Toast> CARD_TOASTS = new ArrayList<>();

    /** Tests: the toasts drawn last frame, {x1, y1, x2, y2} in GUI px. */
    /** The last text that did not fit its card, or null. */
    public static volatile String shortenedForTest;
    public static List<float[]> cardsForTest() { return new ArrayList<>(CARDS); }

    /** Tests only: when non-zero, the clock toasts age by (to film an entrance frame by frame). */
    public static long clockForTests;

    private static long now() { return clockForTests != 0 ? clockForTests : System.currentTimeMillis(); }

    private Notifications() {}

    /**
     * The everyday toast. {@code good} marks good news (green); otherwise the wording decides: a failure ("Couldn't
     * install...") is an error, a refusal or a heads-up ("Disabled by this server", "Join a world first") a warning,
     * and anything else neutral info. It stays up as long as it takes to read.
     */
    public static void push(String title, String text, boolean good) {
        String ti = title == null ? "" : Lang.tr(title), te = text == null ? "" : Lang.tr(text);
        Level lv = good ? Level.SUCCESS : classify(ti, te);
        push(ti, te, lv, readTime(ti, te, lv));
    }

    /** The level a not-good toast gets from its wording (see {@link #push(String, String, boolean)}). */
    public static Level classify(String title, String text) {
        String s = (title + " " + text).toLowerCase(java.util.Locale.ROOT).replace('\u2019', '\'');
        for (String w : new String[]{"couldn't", "failed", "error", "rejected", "not redeemed", "crash"})
            if (s.contains(w)) return Level.ERROR;
        for (String w : new String[]{"can't", "by this server", "only works", "join a world", " first", "expired", "already",
                "is full", "the most", "shares ", "key clash", "turn on ", "haven't", "isn't", "not a valid", "stopped",
                "doesn't look", "kept for", "use a plain", "nobody got", "turned off after"})
            if (s.contains(w)) return Level.WARN;
        return Level.INFO;
    }

    /** How long a toast stays up: 1.8 s plus about a quarter second per word, 2.5 to 9 s; problems at least 4 s. */
    public static long readTime(String title, String text, Level level) {
        String all = (title + " " + text).trim();
        int words = all.isEmpty() ? 0 : all.split("\\s+").length;
        long ms = Math.max(2500, Math.min(9000, 1800 + 260L * words));
        return level == Level.ERROR || level == Level.WARN ? Math.max(4000, ms) : ms;
    }

    /** A mod turned on or off with its key ("Zoom / On"): pressing it again updates the same toast instead of stacking. */
    public static void toggle(String name, boolean on) {
        String n = name == null ? "" : name;
        long now = now();
        synchronized (toasts) {
            for (Toast t : toasts) {
                if (n.equals(t.toggleKey) && t.age(now) < t.life) {
                    t.text = on ? "On" : "Off";
                    t.level = on ? Level.SUCCESS : Level.INFO;
                    t.start = now - Math.min(t.age(now), Motion.duration(Motion.DUR_BASE)); // no second entrance
                    t.paused = 0;
                    return;
                }
            }
            Toast t = new Toast(n, on ? "On" : "Off", on ? Level.SUCCESS : Level.INFO, now, TOGGLE_LIFE);
            t.toggleKey = n;
            toasts.add(t);
            while (toasts.size() > KEEP) toasts.removeFirst();
        }
    }

    /** A soft chime for a toast that asks for an answer (an invite, a friend request), unless sounds are off. */
    public static void chime() {
        var mods = net.evadeclient.EvadeClient.modules;
        var cs = mods == null ? null : mods.get(net.evadeclient.module.client.ClientSettings.class);
        if (cs != null && !cs.toastSounds.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.35f)));
    }

    /** A toast with inline action chips (at most two, e.g. "Join" and "Dismiss"); they work while a screen is open. */
    public static void push(String title, String text, Level level, long lifeMs, List<Action> actions) {
        push(title, text, level, lifeMs);
        synchronized (toasts) {
            if (!toasts.isEmpty() && actions != null) toasts.getLast().actions = List.copyOf(actions.subList(0, Math.min(2, actions.size())));
        }
        if (actions != null && !actions.isEmpty()) chime();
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
                synchronized (toasts) { if (!toasts.remove(t)) continue; } // gone since it was drawn: not a hit
                CHIP_ACTIONS.get(i).run();
                return true;
            }
        }
        for (int i = CARDS.size() - 1; i >= 0; i--) {
            float[] r = CARDS.get(i);
            if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) {
                Toast t = CARD_TOASTS.get(i);
                synchronized (toasts) { if (!toasts.remove(t)) continue; } // gone since it was drawn: not a hit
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
        long now = now();
        synchronized (toasts) {
            for (Toast t : toasts) {
                if (t.toggleKey == null && t.title.equals(ti) && t.text.equals(te) && t.level == lv && now - t.start < MERGE_MS + t.paused) {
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

    /** Closes the toasts with this title and body (an answered request). Returns how many it closed. */
    public static int dismiss(String title, String text) {
        synchronized (toasts) {
            int before = toasts.size();
            toasts.removeIf(t -> t.title.equals(title) && t.text.equals(text));
            return before - toasts.size();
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

    /** No toast drawn this frame (render thread): last frame's card and chip areas must not catch clicks any more. */
    private static void forgetHits() {
        CARDS.clear();
        CARD_TOASTS.clear();
        CHIPS.clear();
        CHIP_ACTIONS.clear();
        CHIP_TOASTS.clear();
    }

    /** Draws the live toasts in HUD units (see {@link net.evadeclient.hud.Hud#scale()}). */
    public static void render(GuiGraphics ctx) {
        // Toasts snap to a whole or quarter device scale (crispScale), so their text may use the quarter atlases.
        UiFont.quarterAnywhere = true;
        try {
            renderToasts(ctx);
        } finally {
            UiFont.quarterAnywhere = false;
            measureCtx = null;
        }
    }

    private static void renderToasts(GuiGraphics ctx) {
        long now = now();
        long frameDt = lastFrame == 0 ? 0 : Math.max(0, Math.min(100, now - lastFrame));
        lastFrame = now;
        List<Toast> live;
        synchronized (toasts) {
            toasts.removeIf(t -> t.age(now) > t.life);
            if (toasts.isEmpty()) { forgetHits(); return; }
            live = new ArrayList<>(toasts);
        }
        // The built-in clip recorder films the finished frame: keep toasts out of it unless the player opted in
        // ("Show Overlays In Clips"). Clips shows its own state in the window title meanwhile. Toasts still expire
        // on time above, so none pops up stale once recording stops.
        if (net.evadeclient.module.misc.Clips.hideOverlays()) { forgetHits(); return; }
        // A replay render films the same frame: the "Render done" of the one before would be in the next video.
        if (net.evadeclient.replay.ReplayRender.rendering()) { forgetHits(); return; }
        Minecraft mc = Minecraft.getInstance();
        Font tr = mc.font;
        Tokens.refresh();
        boolean smooth = !Theme.square;
        float k = crispScale(net.evadeclient.hud.Hud.scale(), Theme.gs());
        int sw = Math.round(ctx.guiWidth() / k), sh = Math.round(ctx.guiHeight() / k);
        boolean menu = mc.screen != null;
        // In game a toast stays on its own side of the crosshair, however small the window is.
        int maxW = Math.max(120, Math.min(MAX_W, menu ? sw - 16 : sw / 2 - net.evadeclient.hud.HudFlow.MARGIN - 20));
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
        double mx = mc.mouseHandler.xpos() * ctx.guiWidth() / Math.max(1, mc.getWindow().getScreenWidth()) / k;
        double my = mc.mouseHandler.ypos() * ctx.guiHeight() / Math.max(1, mc.getWindow().getScreenHeight()) / k;
        var m = ctx.pose();
        m.pushMatrix();
        m.scale(k, k);
        float fade = Theme.fade;
        try {
            measureRole = UiFont.floorRole(Role.SMALL, Theme.deviceScale(ctx));
            measureCtx = ctx;
            int shown = Math.min(VISIBLE, live.size());
            int[] ws = new int[live.size()], hs = new int[live.size()];
            int stackH = 0;
            for (int i = live.size() - shown; i < live.size(); i++) {
                Toast t = live.get(i);
                String title = t.count > 1 ? t.title + "  \u00D7" + t.count : t.title;
                ws[i] = cardWidth(tr, smooth, t, title, maxW);
                hs[i] = lines(tr, smooth, t.text, textWidth(tr, smooth, t, ws[i])).size() > 1 ? H2 : H;
                stackH += hs[i] + GAP;
            }
            // The title screens keep their copyright and version line along the bottom: the lane stops above it.
            boolean titleScreen = mc.screen instanceof net.evadeclient.gui.EvadeTitleScreen || mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen;
            if (bottomLane) top = sh - (titleScreen ? 40 : 16) - stackH + GAP - (live.size() > shown ? 20 : 0);
            // Too narrow for a toast beside the title's buttons: it goes over the logo instead of covering one of them.
            if (titleScreen && bottomLane) for (int i = live.size() - shown; i < live.size(); i++)
                if (laneRight - ws[i] < (sw + TITLE_COLUMN) / 2) top = sh < 300 ? 8 : 44;
            // Docked to the bottom of the open panel: the stack ends 16 px above the window's bottom edge.
            if (menu && screenBottomInset >= 0) top = Math.round(screenBottomInset / k) - 16 - stackH + GAP - (live.size() > shown ? 20 : 0);
            CARDS.clear();
            CARD_TOASTS.clear();
            float y = top;
            for (int i = live.size() - shown; i < live.size(); i++) { // newest at the bottom of the stack
                Toast t = live.get(i);
                long age = t.age(now);
                int w = ws[i], h = hs[i];
                // Entrance and exit: the card stays solid and slides. In game it glides in from beyond the screen's
                // right edge and back out; in a menu (inside the window) it moves a short way. Only the first and last
                // few frames fade, so it never shows as a washed-out, see-through card with ghostly text.
                int dIn = Motion.duration(Motion.DUR_SLOW), dOut = Motion.duration(Motion.DUR_QUICK);
                float pin = dIn == 0 ? 1 : Motion.clamp01(age / (float) dIn);
                float pout = dOut == 0 ? (age < t.life ? 0 : 1) : Motion.clamp01(1 - (t.life - age) / (float) dOut);
                float in = Motion.standard(pin);
                float out = pout * pout * pout;                        // ease-in cubic: leaves quickly
                float travel = menu ? 16 : w + (sw - laneRight) + 4;
                float slide = Motion.decorative() ? (1 - in) * travel + out * travel : 0;
                float aIn = Motion.decorative() ? Motion.clamp01(age / (float) Math.max(1, Motion.duration(menu ? 70 : 60)))
                        : dIn == 0 ? 1 : Motion.clamp01(age / (float) dIn);
                float aOut = Motion.decorative() ? Motion.clamp01((t.life - age) / (float) Math.max(1, Motion.duration(menu ? 70 : 60)))
                        : dOut == 0 ? (age < t.life ? 1 : 0) : 1 - pout;
                float vis = Math.min(aIn, aOut);
                // Reflow: each toast glides to its slot (an exponential ease is frame-rate independent, ~200 ms).
                if (Float.isNaN(t.y)) t.y = y;
                else t.y += (y - t.y) * (Motion.level() == Motion.Level.OFF ? 1f : 1f - (float) Math.exp(-frameDt / 60.0));
                float x = laneRight - w + slide;
                float ty = t.y;
                // Proximity fade: near the cursor a toast turns see-through and waits, so it never hides what the
                // player is reaching for.
                double ddx = Math.max(Math.max(x - mx, 0), mx - (x + w)), ddy = Math.max(Math.max(ty - my, 0), my - (ty + h));
                boolean near = menu && Math.hypot(ddx, ddy) < NEAR;
                if (near) t.paused += frameDt;
                float nearTarget = near ? NEAR_ALPHA : 1f;
                t.alpha += (nearTarget - t.alpha) * (Motion.level() == Motion.Level.OFF ? 1f : 1f - (float) Math.exp(-frameDt / 70.0));
                Theme.fade = fade * vis * t.alpha;
                m.pushMatrix();
                m.translate(Theme.snap(ctx, x), Theme.snap(ctx, ty));
                try {
                    String title = t.count > 1 ? t.title + "  \u00D7" + t.count : t.title;
                    drawToast(ctx, tr, smooth, t, title, w, h, now);
                    if (menu) {
                        float sx0 = Theme.snap(ctx, x) * k, sy0 = Theme.snap(ctx, ty) * k;
                        CARDS.add(new float[]{sx0, sy0, sx0 + w * k, sy0 + h * k});
                        CARD_TOASTS.add(t);
                    }
                    if (menu && !t.actions.isEmpty()) { // record the chips' screen rects for clicks
                        int cx = w - 10;
                        for (int a = t.actions.size() - 1; a >= 0; a--) {
                            Action act = t.actions.get(a);
                            int cw = chipWidth(tr, smooth, act.label());
                            cx -= cw;
                            float sx = (Theme.snap(ctx, x) + cx) * k, sy = (Theme.snap(ctx, ty) + (h - CHIP_H) / 2f) * k;
                            CHIPS.add(new float[]{sx, sy, sx + cw * k, sy + CHIP_H * k});
                            CHIP_ACTIONS.add(act.run());
                            CHIP_TOASTS.add(t);
                            cx -= 6;
                        }
                    }
                } finally {
                    m.popMatrix();
                }
                y += (h + GAP) * (1 - out);
            }
            if (live.size() > shown) {
                Theme.fade = fade;
                String more = "+" + (live.size() - shown) + " more";
                int cw = UiFont.width(measureCtx, tr, more, Role.TINY, smooth) + 12;
                float cx = laneRight - cw, cy = y;
                Paint.pill(ctx, cx, cy, cx + cw, cy + 14, Theme.alpha(Tokens.N300, 0.94f));
                UiFont.draw(ctx, tr, more, Math.round(cx + 6), Math.round(UiFont.centredY(Role.TINY, cy + 7, smooth)), Tokens.N800, Role.TINY, smooth);
            }
        } finally {
            Theme.fade = fade;
            m.popMatrix();
        }
    }

    /**
     * The toast scale nearest {@code hudScale} whose device scale ({@code k * gs}) is a whole or quarter step, so the
     * text uses an atlas made for exactly that size. Between steps (HUD Size 95% at GUI 3 = 1.9 device px) the font
     * fell back to the 1x atlas blown up 1.9x with nearest sampling: blocky letters with uneven stems. Toasts end up
     * at most 1/8 device px per GUI px off the HUD Size, which no one can see.
     */
    static float crispScale(float hudScale, int gs) {
        if (!(hudScale > 0) || !Float.isFinite(hudScale) || gs < 1) return hudScale;
        float device = hudScale * gs;
        float q = Math.max(4, Math.min(UiFont.MAX_G * 4, Math.round(device * 4f)));
        // Quarter atlases exist from 1.25x to 3.75x; past that, whole steps.
        if (q > 15) q = Math.round(q / 4f) * 4f;
        return q / 4f / gs;
    }

    /** One toast drawn at (x, y), {@code w} wide, without the queue (the kit gallery and screenshots). */
    public static void preview(GuiGraphics ctx, int x, int y, int w, Level level, String title, String body, int count) {
        Tokens.refresh();
        Toast t = new Toast(title, body, level, System.currentTimeMillis() - 700, 2200);
        t.count = count;
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(x, y);
        try {
            Font tr = Minecraft.getInstance().font;
            measureRole = UiFont.floorRole(Role.SMALL, Theme.deviceScale(ctx));
            measureCtx = ctx;
            int h = lines(tr, !Theme.square, t.text, textWidth(tr, !Theme.square, t, w)).size() > 1 ? H2 : H;
            drawToast(ctx, tr, !Theme.square, t, count > 1 ? title + "  \u00D7" + count : title, w, h, System.currentTimeMillis());
        } finally {
            measureCtx = null;
            m.popMatrix();
        }
    }

    /** The width of the title screen's column of buttons, with a little air. */
    private static final int TITLE_COLUMN = 264;

    /** The body role this frame (the legibility floor steps it up at a small device scale): measure with what is drawn. */
    private static Role measureRole = Role.SMALL;
    /**
     * The context toasts are drawn into this frame, so text is measured with the atlas it is drawn with (toasts may
     * use the quarter atlases, whose advances differ from the plain font's: measured without it, a long line ran past
     * the card's edge). Null outside drawing.
     */
    private static GuiGraphics measureCtx;

    private static int cardWidth(Font tr, boolean smooth, Toast t, String title, int maxW) {
        int chips = 0;
        for (Action a : t.actions) chips += chipWidth(tr, smooth, a.label()) + 6;
        return Math.min(maxW, Math.max(W, 56 + Math.max(UiFont.width(measureCtx, tr, title, Role.STRONG, smooth), UiFont.width(measureCtx, tr, t.text, measureRole, smooth)) + 14 + chips));
    }

    private static int textWidth(Font tr, boolean smooth, Toast t, int w) {
        int chips = 0;
        for (Action a : t.actions) chips += chipWidth(tr, smooth, a.label()) + 6;
        return w - (8 + 28 + 10) - 10 - chips;
    }

    /** {@code s} broken into at most two lines of {@code width} px; the second ends in an ellipsis if it still runs over. */
    private static List<String> lines(Font tr, boolean smooth, String s, int width) {
        if (s.isEmpty() || UiFont.width(measureCtx, tr, s, measureRole, smooth) <= width) return List.of(s);
        String[] words = s.split(" ");
        StringBuilder first = new StringBuilder();
        int i = 0;
        for (; i < words.length; i++) {
            String next = first.isEmpty() ? words[i] : first + " " + words[i];
            if (UiFont.width(measureCtx, tr, next, measureRole, smooth) > width && !first.isEmpty()) break;
            first.setLength(0);
            first.append(next);
        }
        if (i >= words.length) return List.of(fit(tr, first.toString(), measureRole, smooth, width));
        String rest = String.join(" ", java.util.Arrays.copyOfRange(words, i, words.length));
        return List.of(fit(tr, first.toString(), measureRole, smooth, width), fit(tr, rest, measureRole, smooth, width));
    }

    private static void drawToast(GuiGraphics ctx, Font tr, boolean smooth, Toast t, String title, int w, int H, long now) {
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
        measureRole = bodyRole;
        List<String> body = t.text.isEmpty() ? List.of() : lines(tr, smooth, t.text, maxText);
        float titleY = body.isEmpty() ? H / 2f : body.size() == 1 ? H / 2f - 6 : 13;
        UiFont.draw(ctx, tr, fit(tr, title, titleRole, smooth, maxText), tx, Math.round(UiFont.centredY(titleRole, titleY, smooth)), Tokens.N950, titleRole, smooth);
        for (int i = 0; i < body.size(); i++) {
            float bodyY = body.size() == 1 ? H / 2f + 7 : 28 + i * 12;
            UiFont.draw(ctx, tr, body.get(i), tx, Math.round(UiFont.centredY(bodyRole, bodyY, smooth)), Tokens.N800, bodyRole, smooth);
        }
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

    private static int chipWidth(Font tr, boolean smooth, String label) {
        return UiFont.width(measureCtx, tr, label, Role.LABEL, smooth) + 16;
    }

    /** {@code s} cut to {@code width} pixels, ending in an ellipsis when it had to be shortened. */
    private static String fit(Font tr, String s, Role r, boolean smooth, int width) {
        if (UiFont.width(measureCtx, tr, s, r, smooth) <= width) return s;
        shortenedForTest = s;
        String e = "…";
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (UiFont.width(measureCtx, tr, s.substring(0, mid).stripTrailing() + e, r, smooth) <= width) lo = mid; else hi = mid - 1;
        }
        return s.substring(0, lo).stripTrailing() + e;
    }
}
