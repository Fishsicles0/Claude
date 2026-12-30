package net.evadeclient.gui.kit;

import net.evadeclient.gui.Motion;
import net.evadeclient.render.ui.Glass;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;

/**
 * The on/off switch (spec 6.3): lg 36 x 18 or md 28 x 14. Off: an n400 track with a 1 dpx light inner border (3:1
 * against the row, CRITIQUE fix 5), an n900 knob and a small "O" glyph. On: an accent track with a light top rim, a
 * "|" glyph, a white knob and a soft glow under it. State is never colour-only. The knob slides on a snappy spring
 * and, with Evade Glass and Full motion, stretches like a drop of liquid while it moves (its trailing edge follows on
 * a slower spring, smooth-unioned with the leading one).
 * <p>Both sizes use the accent when on, as in 2.9: the owner preferred red switches to the neutral row switch that
 * reviews 3 and 4 asked for.
 */
public final class Toggle {
    private Toggle() {}

    public static final int LG_W = 36, LG_H = 18, MD_W = 28, MD_H = 14;

    /** The knob's trailing edge: slower than the leading one, so a moving knob stretches. */
    static final Motion.SpringToken TRAIL = new Motion.SpringToken(13f, 1f);

    /** A switch at (x, y). {@code large}: 36 x 18, else 28 x 14. Clicking (or Enter / Space) calls {@code onToggle}. */
    public static void draw(Kit k, String id, int x, int y, boolean large, boolean on, boolean enabled, Runnable onToggle) {
        if (k.speaking(id)) k.describe(id, (on ? "on" : "off") + (enabled ? "" : ", unavailable"));
        int w = large ? LG_W : MD_W, h = large ? LG_H : MD_H;
        int st = k.state(id, x, y, x + w, y + h, enabled);
        boolean dis = (st & Kit.DISABLED) != 0;
        float t = k.anim(id + "#t", on ? 1f : 0f);
        boolean morph = Glass.morph() && Paint.gpu();
        float trail = morph ? k.anim(id + "#tt", on ? 1f : 0f, TRAIL) : t;
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        float halo = k.anim(id + "#g", on ? 0.6f : 0f, Motion.SMOOTH);
        float f = Theme.fade;
        if (dis) Theme.fade = f * 0.4f;
        try {
            // Every switch is the accent when on, as in 2.9 (the owner preferred it to the neutral row switch).
            boolean muted = false;
            float r = h / 2f;
            float dp = 1f / Theme.deviceScale(k.ctx);
            // Track: n400 with a light inner border when off, accent when on (crossfaded).
            if (t < 0.999f) {
                Paint.surface(k.ctx, x, y, x + w, y + h, r,
                        Tokens.SUNKEN.withFill(Theme.lerpColor(Tokens.N400, Tokens.N500, 0.35f * hov)), 0, Float.NaN);
                Paint.ring(k.ctx, x, y, x + w, y + h, r, Theme.alpha(Tokens.LINE, 0.10f * (1f - t)), 1);
            }
            if (t > 0.001f) {
                if (Paint.gpu()) {
                    UiShape.shape(x, y, x + w, y + h).radius(r)
                            .fill(Theme.alpha(muted ? Theme.lerpColor(Tokens.N900, Tokens.N950, hov)
                                    : Theme.lerpColor(Tokens.A600, Tokens.A500, hov), t))
                            .rim((muted ? 0f : 0.22f) * t).draw(k.ctx);
                } else {
                    Paint.pill(k.ctx, x, y, x + w, y + h, Theme.alpha(muted ? Tokens.N900 : Tokens.A600, t));
                }
            }
            // State glyphs: "|" on the left of the on track, "O" on the right of the off track.
            float gs = h * 0.36f, gy = y + h / 2f;
            if (t > 0.05f) {
                float gx = x + h / 2f;
                Paint.rect(k.ctx, gx - Math.max(dp, 0.6f), gy - gs / 2f, gx + Math.max(dp, 0.6f), gy + gs / 2f, 0.5f,
                        Theme.alpha(muted ? Tokens.N200 : 0xFFFFFFFF, 0.85f * t));
            }
            if (t < 0.95f) {
                float gx = x + w - h / 2f;
                int mark = Theme.alpha(Tokens.N700, 1f - t);
                if (Paint.gpu()) {
                    Paint.ring(k.ctx, gx - gs / 2f, gy - gs / 2f, gx + gs / 2f, gy + gs / 2f, gs / 2f,
                            mark, Math.max(1.5f, 1.2f * Theme.deviceScale(k.ctx) / 2f));
                } else { // the Classic theme's frames are bevelled, and half of one would blend into the track
                    int o = Math.max(4, Math.round(gs)), ox = Math.round(gx - o / 2f), oy = Math.round(gy - o / 2f);
                    Paint.rect(k.ctx, ox, oy, ox + o, oy + 1, 0, mark);
                    Paint.rect(k.ctx, ox, oy + o - 1, ox + o, oy + o, 0, mark);
                    Paint.rect(k.ctx, ox, oy + 1, ox + 1, oy + o - 1, 0, mark);
                    Paint.rect(k.ctx, ox + o - 1, oy + 1, ox + o, oy + o - 1, 0, mark);
                }
            }
            // Knob (leading edge at t, trailing at the slower spring: the drop stretches while it travels).
            float pad = large ? 2f : 1.5f, d = h - 2 * pad;
            float kx = x + pad + (w - h) * t, ky = y + pad;
            float kxs = Theme.snap(k.ctx, kx);
            float mdx = morph ? Math.max(-0.45f * d, Math.min(0.45f * d, (trail - t) * (w - h))) : 0;
            if (halo > 0.01f && !dis && !muted) Paint.glow(k, kxs, ky, kxs + d, ky + d, d / 2, large ? 4 : 3, Theme.alpha(Tokens.A600, 0.5f * halo));
            int knob = Theme.lerpColor(Tokens.light ? 0xFFFFFFFF : Tokens.N900, muted ? Tokens.N100 : Theme.relLum(Tokens.A600) > 0.45f ? Tokens.ON_ACCENT : 0xFFFFFFFF, t);
            if (Paint.gpu()) {
                UiShape.shape(kxs, ky, kxs + d, ky + d).radius(d / 2).fill(Theme.alpha(0xFF000000, 0.35f))
                        .morph(mdx, 0, d * 0.8f).asShadow(0.8f, 0.6f, false).draw(k.ctx);
                UiShape.shape(kxs, ky, kxs + d, ky + d).radius(d / 2).fill(knob).morph(mdx, 0, d * 0.8f)
                        .rim(0.18f).draw(k.ctx);
            } else {
                Paint.circle(k.ctx, kxs + d / 2, ky + d / 2, d, knob);
            }
        } finally {
            Theme.fade = f;
        }
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, h / 2f, Tokens.FOCUS_RING);
        if (enabled) k.hit(id, x, y, x + w, y + h, onToggle);
    }
}
