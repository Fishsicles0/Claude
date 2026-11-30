package net.evadeclient.gui.kit;

import net.evadeclient.gui.Motion;
import net.evadeclient.render.ui.Glass;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.Tokens.Elevation;
import net.minecraft.client.gui.DrawContext;
import org.joml.Matrix3x2f;

/**
 * The kit's drawing layer: surfaces at an elevation, fills, gradients, rings, glows and the slanted Evade motif.
 * Each call draws through {@link UiShape} (exact SDF shapes, dithered gradients, Gaussian shadows, additive glows)
 * when it is {@link UiShape#available() available}, and otherwise through {@link Theme}'s texture shapes, which look
 * close (the Classic theme, a driver where the shader failed, a forced fallback). Coordinates are GUI pixels (floats
 * allowed); colours are ARGB and honour {@link Theme#fade}.
 */
public final class Paint {
    /** The least tint alpha of a Lite glass panel that holds text (WINDOW, CARD, DOCK, SHEET). */
    public static final float LITE_FLOOR = 0.985f;
    private Paint() {}

    // ------------------------------------------------------------------ cursor key light (CRITIQUE wow #2)

    private static boolean keyOn;
    private static float keyX, keyY;

    /** Set by {@link Kit#begin} / {@link Kit#end}: surfaces drawn in between are lit by the cursor at (x, y). */
    static void keyLight(boolean on, float x, float y) { keyOn = on; keyX = x; keyY = y; }

    /** Whether the cursor key light is on right now (a kit frame, Full motion, glass on, not High Contrast). */
    static boolean keyLit() { return keyOn && net.evadeclient.gui.Motion.decorative() && !Tokens.highContrast && Glass.on(); }

    /** Whether the shader path is drawing (otherwise the texture fallback). */
    public static boolean gpu() { return UiShape.available(); }

    /** A plain rounded fill. */
    public static void rect(DrawContext ctx, float x1, float y1, float x2, float y2, float r, int color) {
        if (gpu()) { UiShape.shape(x1, y1, x2, y2).radius(r).fill(color).draw(ctx); return; }
        Theme.round(ctx, Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), color, Math.round(r));
    }

    /** A pill (fully rounded ends). */
    public static void pill(DrawContext ctx, float x1, float y1, float x2, float y2, int color) {
        rect(ctx, x1, y1, x2, y2, Math.min(x2 - x1, y2 - y1) / 2f, color);
    }

    /** A circle of diameter {@code d} centred on (cx, cy). */
    public static void circle(DrawContext ctx, float cx, float cy, float d, int color) {
        if (gpu()) { UiShape.shape(cx - d / 2, cy - d / 2, cx + d / 2, cy + d / 2).radius(d / 2).fill(color).draw(ctx); return; }
        Theme.disc(ctx, Math.round(cx - d / 2), Math.round(cy - d / 2), Math.round(d), color);
    }

    /** A border ring inside the rect: {@code devicePx} device pixels wide (1 = hairline at any scale). */
    public static void ring(DrawContext ctx, float x1, float y1, float x2, float y2, float r, int color, float devicePx) {
        if (gpu()) { UiShape.shape(x1, y1, x2, y2).radius(r).border(color, devicePx).draw(ctx); return; }
        int ix1 = Math.round(x1), iy1 = Math.round(y1), ix2 = Math.round(x2), iy2 = Math.round(y2), ir = Math.round(r);
        if (devicePx <= 1.01f) Theme.hairline(ctx, ix1, iy1, ix2, iy2, color, ir);
        else Theme.stroke(ctx, ix1, iy1, ix2, iy2, color, ir);
    }

    /** A dithered vertical gradient (top to bottom). Falls back to vanilla's undithered gradient. */
    public static void vgradient(DrawContext ctx, float x1, float y1, float x2, float y2, float r, int top, int bottom) {
        if (gpu()) { UiShape.shape(x1, y1, x2, y2).radius(r).vertical(top, bottom).draw(ctx); return; }
        if (r > 0) { Theme.round(ctx, Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), Theme.lerpColor(top, bottom, 0.5f), Math.round(r)); return; }
        ctx.fillGradient(Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), Theme.fa(top), Theme.fa(bottom));
    }

    /** A dithered horizontal gradient (left to right). */
    public static void hgradient(DrawContext ctx, float x1, float y1, float x2, float y2, float r, int left, int right) {
        if (gpu()) { UiShape.shape(x1, y1, x2, y2).radius(r).horizontal(left, right).draw(ctx); return; }
        Theme.round(ctx, Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), Theme.lerpColor(left, right, 0.5f), Math.round(r));
    }

    /** A dithered radial gradient: {@code centre} at (cx, cy) to {@code edge} at radius {@code rad}, clipped to the rect. */
    public static void radial(DrawContext ctx, float x1, float y1, float x2, float y2, float r, int centre, int edge, float cx, float cy, float rad) {
        if (gpu()) { UiShape.shape(x1, y1, x2, y2).radius(r).radial(centre, edge, cx - x1, cy - y1, rad).draw(ctx); return; }
        // No soft radial without the shader: a faint flat wash of the mid colour.
        rect(ctx, x1, y1, x2, y2, r, Theme.lerpColor(centre, edge, 0.75f));
    }

    /** A 1 px line fading out at both ends (section dividers). */
    public static void fadeLine(DrawContext ctx, float x1, float y, float x2, int color) {
        if (gpu()) { UiShape.shape(x1, y, x2, y + 1).mirror(color, color & 0xFFFFFF, true, 0.4f).draw(ctx); return; }
        Theme.fadeLine(ctx, Math.round(x1), Math.round(y), Math.round(x2), color);
    }

    /**
     * A surface at elevation {@code e}: the ambient and contact shadows, the fill, an all-round hairline and the
     * specular top rim. {@code lift} (0..1, hover) raises it a little: brighter rim, longer shadow. {@code rimX} is the
     * rim's brightest point in GUI px from the left edge (cursor-follow light), or NaN for the middle.
     */
    public static void surface(DrawContext ctx, float x1, float y1, float x2, float y2, float r, Elevation e, float lift, float rimX) {
        int fill = e.fill();
        boolean translucent = (fill >>> 24) < 0xF8;
        if (gpu()) {
            // Shadows are knocked out of the body (it covers that area anyway): the shader then skips every pixel
            // under the panel, and translucent glass is never darkened by its own shadow.
            if (e.ambientAlpha() > 0)
                UiShape.shape(x1, y1, x2, y2).radius(r).fill(Theme.alpha(0xFF000000, e.ambientAlpha() * (0.85f + 0.3f * lift)))
                        .asShadow(e.ambientSigma() * (1f + 0.25f * lift), e.ambientY() * (1f + 0.3f * lift), true).draw(ctx);
            if (e.contactAlpha() > 0)
                UiShape.shape(x1, y1, x2, y2).radius(r).fill(Theme.alpha(0xFF000000, e.contactAlpha()))
                        .asShadow(e.contactSigma(), e.contactY(), true).draw(ctx);
            float rim = e.rim() * (1f + 0.6f * lift);
            boolean lit = (e == Tokens.E1 || e.name().equals("e2") || e.name().equals("e3")) && keyLit();
            if (lit && Float.isNaN(rimX)) {
                // The key light: the rim peaks at the cursor x and brightens as the cursor nears (0.06 -> 0.16), and on
                // a fast GPU a faint white sheen follows the cursor across the fill.
                float near = proximity(x1, y1, x2, y2, keyX, keyY, 80f);
                if (near > 0) { rimX = Math.max(0, Math.min(x2 - x1, keyX - x1)); rim = Math.max(rim, 0.06f + 0.10f * near); }
            }
            UiShape.Shape s = UiShape.shape(x1, y1, x2, y2).radius(r).fill(fill)
                    .border(Theme.alpha(0xFFFFFFFF, e.border()), 1).rim(Math.min(0.24f, rim)).shade(e.shade());
            if (!Float.isNaN(rimX)) s.rimAt(rimX);
            if (lit && Glass.mode() == Glass.Mode.FULL && proximity(x1, y1, x2, y2, keyX, keyY, 0f) > 0)
                s.sheen(keyX - x1, keyY - y1, 110f, 0.04f);
            if (translucent && e == Tokens.E1) s.grain(Tokens.reduceTransparency ? 0 : 0.015f);
            s.draw(ctx);
            return;
        }
        int ix1 = Math.round(x1), iy1 = Math.round(y1), ix2 = Math.round(x2), iy2 = Math.round(y2), ir = Math.min(8, Math.round(r));
        if (e.ambientAlpha() > 0)
            Theme.shadow(ctx, e.ambientSigma() >= 20 ? Theme.SH_WINDOW : Theme.SH_CARD, ix1, iy1, ix2, iy2, Theme.alpha(0xFF000000, e.ambientAlpha()));
        Theme.round(ctx, ix1, iy1, ix2, iy2, fill, ir);
        if (e.border() > 0) Theme.hairline(ctx, ix1, iy1, ix2, iy2, Theme.alpha(0xFFFFFFFF, Math.max(0.08f, e.border() * 1.6f)), ir);
        if (e.shade() < 0 && iy2 - iy1 > 3) Theme.fill(ctx, ix1 + ir, iy1, ix2 - ir, iy1 + 1, Theme.alpha(0xFF000000, 0.25f));
    }

    /** A sunken well (inputs, tracks): darker fill, a faint hairline and an inner shade along the top edge. */
    public static void sunken(DrawContext ctx, float x1, float y1, float x2, float y2, float r) {
        surface(ctx, x1, y1, x2, y2, r, Tokens.SUNKEN, 0, Float.NaN);
    }

    /**
     * The keyboard focus ring: 2 device px of accent ({@link Tokens#FOCUS_RING}) 2 device px outside the rect, with
     * a soft additive glow when the kit's glow budget allows.
     */
    public static void focusRing(Kit k, float x1, float y1, float x2, float y2, float r, int color) {
        // Two-tone (CRITIQUE fix 2): a light inner ring, 2 dpx of n950 at 0.92, 2 dpx outside the control, wrapped in
        // a soft accent glow (3 dpx, red 500 at 0.45). It reads as "here" on any surface and never as an error
        // (solid danger borders) or a selection (accent fills). {@code color} is kept for callers; the ring is light.
        DrawContext ctx = k.ctx;
        float dp = 1f / Theme.deviceScale(ctx);
        float o = 2f * dp + 2f * dp;
        int inner = Theme.alpha(Tokens.N950, 0.92f);
        if (gpu()) {
            if (k.glow()) UiShape.glow(ctx, x1 - o, y1 - o, x2 + o, y2 + o, r + o, 2f * dp + 1f, Theme.alpha(Tokens.A500, 0.45f));
            else UiShape.shape(x1 - o - 2 * dp, y1 - o - 2 * dp, x2 + o + 2 * dp, y2 + o + 2 * dp).radius(r + o + 2 * dp)
                    .border(Theme.alpha(Tokens.A500, 0.55f), 2).draw(ctx);
            UiShape.shape(x1 - o, y1 - o, x2 + o, y2 + o).radius(r + o).border(inner, 2).draw(ctx);
            return;
        }
        Theme.stroke(ctx, Math.round(x1 - 1), Math.round(y1 - 1), Math.round(x2 + 1), Math.round(y2 + 1), inner, Math.round(r + 1));
    }

    /**
     * Typing focus on a text input: one neutral light ring (n950 at 0.7, 1.5 dpx, 1 dpx outside the field) and no accent
     * glow. A field you type in is not a selection, so it carries no red.
     */
    public static void inputFocus(Kit k, float x1, float y1, float x2, float y2, float r) {
        DrawContext ctx = k.ctx;
        float dp = 1f / Theme.deviceScale(ctx);
        int c = Theme.alpha(Tokens.N950, 0.7f);
        if (gpu()) {
            UiShape.shape(x1 - dp, y1 - dp, x2 + dp, y2 + dp).radius(r + dp).border(c, 1.5f).draw(ctx);
            return;
        }
        Theme.stroke(ctx, Math.round(x1 - 1), Math.round(y1 - 1), Math.round(x2 + 1), Math.round(y2 + 1), c, Math.round(r + 1));
    }

    /** 1 inside the rect, falling to 0 at {@code reach} GUI px outside it. */
    static float proximity(float x1, float y1, float x2, float y2, float x, float y, float reach) {
        float dx = Math.max(Math.max(x1 - x, x - x2), 0), dy = Math.max(Math.max(y1 - y, y - y2), 0);
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (reach <= 0) return d <= 0 ? 1f : 0f;
        return Math.max(0f, 1f - d / reach);
    }

    // ------------------------------------------------------------------ ignite (CRITIQUE wow #5)

    /** One running ignite: when it started, the row it sweeps, and where its embers start. */
    private record Ignition(long start, int[] row, float ox, float oy, int seed) {}

    /** Start the "ignite" on {@code row} (x1, y1, x2, y2): a module was switched on, or a cosmetic worn. */
    public static void igniteStart(Kit k, String id, int[] row, float emberX, float emberY) {
        if (Motion.level() == Motion.Level.OFF || row == null) return;
        k.remember(id + "#ignite", new Ignition(System.currentTimeMillis(), row, emberX, emberY, id.hashCode()));
    }

    /**
     * Draws a running ignite: a 12-degree slanted light band (the Evade motif) crossing the row left to right in 260 ms
     * with 8 embers rising from the switch; under Reduced motion a 120 ms rim flash instead. Nothing once it is over.
     */
    public static void ignite(Kit k, String id) {
        Ignition ig = k.mem(id + "#ignite", null);
        if (ig == null) return;
        DrawContext ctx = k.ctx;
        long age = System.currentTimeMillis() - ig.start();
        int[] r = ig.row();
        boolean full = Motion.level() == Motion.Level.FULL;
        long life = full ? 420 : 120;
        if (age > life || !gpu()) { k.remember(id + "#ignite", null); return; }
        if (!full) { // Reduced: a short accent rim flash
            float env = 1f - age / (float) life;
            UiShape.shape(r[0], r[1], r[2], r[3]).radius(Tokens.R_SM).border(Theme.alpha(Tokens.A400, 0.55f * env), 1.5f).draw(ctx);
            return;
        }
        float p = Math.min(1f, age / 260f);
        if (p < 1f) {
            float ease = Motion.standard(p), env = (float) Math.sin(Math.PI * p);
            float bw = 36f, bx = r[0] - bw + (r[2] - r[0] + bw * 2) * ease;
            ctx.enableScissor(r[0], r[1], r[2], r[3]);
            try {
                float t = (float) Math.tan(Math.toRadians(Tokens.SLANT_DEG));
                var m = ctx.getMatrices();
                float cy = (r[1] + r[3]) / 2f;
                m.pushMatrix();
                try {
                    m.translate(0, cy);
                    m.mul(new Matrix3x2f(1, 0, -t, 1, 0, 0));
                    UiShape.shape(bx, r[1] - cy - 4, bx + bw, r[3] - cy + 4)
                            .mirror(Theme.alpha(0xFFFFFFFF, 0.10f * env), 0x00FFFFFF, true, 0.0f).draw(ctx);
                    UiShape.shape(bx + bw * 0.42f, r[1] - cy - 4, bx + bw * 0.58f, r[3] - cy + 4)
                            .mirror(Theme.alpha(Tokens.A400, 0.30f * env), Tokens.A400 & 0xFFFFFF, true, 0.0f).asGlow(1.5f, false).draw(ctx);
                } finally {
                    m.popMatrix();
                }
            } finally {
                ctx.disableScissor();
            }
        }
        // Embers: 8 sparks from the switch, rising and fading over 420 ms.
        float tt = age / 1000f, life01 = age / (float) life;
        java.util.Random rnd = new java.util.Random(ig.seed());
        for (int i = 0; i < 8; i++) {
            float ang = (float) (-Math.PI / 2 + (rnd.nextFloat() - 0.5f) * 2.2f);
            float sp = 26f + rnd.nextFloat() * 34f;
            float drag = (float) (1 - Math.exp(-3.2 * tt)) / 3.2f; // integrates v * exp(-3.2 t)
            float ex = ig.ox() + (float) Math.cos(ang) * sp * drag, ey = ig.oy() + (float) Math.sin(ang) * sp * drag + 9f * tt * tt;
            float d = 1.2f + rnd.nextFloat() * 1.3f;
            float a = (1f - life01) * (0.6f + 0.4f * rnd.nextFloat());
            UiShape.shape(ex - d / 2, ey - d / 2, ex + d / 2, ey + d / 2).radius(d / 2)
                    .fill(Theme.alpha(Theme.lerpColor(Tokens.A300, 0xFFFFFFFF, 0.35f), a)).asGlow(0.9f, false).draw(ctx);
        }
    }

    // ------------------------------------------------------------------ Evade Glass

    /** Full glass shapes allowed per frame (CRITIQUE 5.4: at most 12 per screen); past it they draw as Lite. */
    public static final int MAX_FULL_GLASS = 12;

    /** Evade Glass at (x1, y1)-(x2, y2) lit by the kit's cursor. See {@link #glass(DrawContext, float, float, float, float, float, GlassStyle, float, float, float, float, float)}. */
    public static Glass.Mode glass(Kit k, float x1, float y1, float x2, float y2, float r, GlassStyle s, float lift) {
        return glass(k.ctx, x1, y1, x2, y2, r, s, lift, k.mx, k.my, 0, 0);
    }

    /**
     * Evade Glass: its drop shadows, then the glass slab (Full: refracted, frosted, tinted backdrop; Lite: the tint
     * over what is drawn) with its lip lighting, a 1 dpx hairline and grain. {@code lift} (0..1, hover) deepens the
     * bend and brightens the specular; (mx, my) is the cursor (the specular leans toward it); (mdx, mdy) morphs it
     * with a copy of itself that far away (0, 0: no morph). Off (Reduce Transparency, High Contrast, Classic, the HUD,
     * or the setting) draws the solid surface the style stands for. Returns the level drawn.
     */
    public static Glass.Mode glass(DrawContext ctx, float x1, float y1, float x2, float y2, float r, GlassStyle s, float lift,
                                   float mx, float my, float mdx, float mdy) {
        Glass.Mode mode = Glass.mode();
        boolean morph = (mdx != 0 || mdy != 0) && Glass.morph();
        // Evade Glass only where it looks good (the owner, 2026-11-30): the title cards and buttons, the emote wheel and
        // the floating docks. Windows and dialogs (WINDOW, SHEET) are solid panels, as in 2.9.
        if (mode == Glass.Mode.OFF || !gpu() || s == GlassStyle.WINDOW || s == GlassStyle.SHEET) {
            Elevation e = s.solid();
            surface(ctx, x1, y1, x2, y2, r, e, lift, Float.NaN);
            return Glass.Mode.OFF;
        }
        boolean full = mode == Glass.Mode.FULL && s.slot >= 0 && Glass.fullLastFrameSoFar() < MAX_FULL_GLASS && Glass.claimSlot(s.slot);
        float w = x2 - x1, h = y2 - y1;
        float k = 0;
        if (morph) {
            // A true merge: both ends are live drops, smooth-unioned over 10 px. While they are apart each one thins
            // a little (the liquid is shared between them), so the joint necks and the drop snaps round on landing.
            boolean horizontal = Math.abs(mdx) >= Math.abs(mdy);
            float size = horizontal ? w : h, dist = horizontal ? Math.abs(mdx) : Math.abs(mdy);
            // The blend widens with the gap between the two drops, so they stay joined by a neck that thins as
            // they part, never two beads.
            k = MORPH_K + 1.2f * Math.max(0f, dist - size);
            float squeeze = morphSqueeze(dist / Math.max(1f, size));
            if (horizontal) { float d = h * squeeze / 2f; y1 += d; y2 -= d; }
            else { float d = w * squeeze / 2f; x1 += d; x2 -= d; }
            r = Math.min(r, Math.min(x2 - x1, y2 - y1) / 2f);
            w = x2 - x1; h = y2 - y1;
        }
        int tint = s.tintColor();
        // Tinted by default; Lite (no backdrop reads) must be dense enough that text keeps its contrast over white.
        // Lite has no frost, so a panel that holds text gets a firm floor (CRITIQUE5: stripes and lettering read through
        // Lite and through SHEET drawn as Lite); over white it then reads as tinted obsidian, not mid-grey.
        float a = full || s == GlassStyle.CHIP ? s.tint : Math.max(Math.max(s.tint, Glass.liteAlpha(tint)), LITE_FLOOR);
        float lip = s.lipFor(w, h);
        // The slab first, then its shadows (knocked out of its body, so the order doesn't show): the backdrop is
        // captured before the first glass draw, so a slab never refracts its own shadow into its rim.
        UiShape.Shape g = UiShape.shape(x1, y1, x2, y2).radius(r).fill(Theme.alpha(tint, a))
                // Lite's top sheen at half strength: over white a full one read as a grey stripe (CRITIQUE6).
                .glass(full ? s.slot : -1, lip, Math.min(1.5f * lip, s.refraction * (1f + 0.35f * lift)), (full ? 1f : 0.5f) * s.specular * (1f + 0.3f * lift),
                        // Lite has no edge vignette: over a light backdrop its inner shadow read as dark bands.
                        full ? s.innerShadow : 0f, Theme.alpha(0xFFFFFFFF, (full ? 1f : 0.4f) * s.glow * (1f + 0.8f * lift)), Glass.maxBackdropLum())
                .cursor(mx - x1, my - y1, net.evadeclient.gui.Motion.decorative() ? proximity(x1, y1, x2, y2, mx, my, 60f) : 0f)
                .border(Theme.alpha(0xFFFFFFFF, Tokens.highContrast ? 0.22f : 0.09f + 0.05f * lift), 1);
        if (morph) g.morph(mdx, mdy, k);
        if (full) g.grain(0.010f);
        g.draw(ctx);
        // Lite's ambient shadow is tighter and lighter: a dense slab over a light backdrop doesn't need a wide grey halo.
        float amb = full ? 1f : 0.5f, sig = full ? 1f : 0.6f;
        if (s.ambientAlpha > 0)
            UiShape.shape(x1, y1, x2, y2).radius(r).fill(Theme.alpha(0xFF000000, amb * s.ambientAlpha * (0.85f + 0.3f * lift)))
                    .morph(morph ? mdx : 0, morph ? mdy : 0, k)
                    .asShadow(sig * s.ambientSigma * (1f + 0.25f * lift), s.ambientY * (1f + 0.3f * lift), true).draw(ctx);
        if (s.contactAlpha > 0)
            UiShape.shape(x1, y1, x2, y2).radius(r).fill(Theme.alpha(0xFF000000, s.contactAlpha))
                    .morph(morph ? mdx : 0, morph ? mdy : 0, k)
                    .asShadow(s == GlassStyle.CHIP ? 0.8f : 1.5f, s == GlassStyle.CHIP ? 0.6f : 1.5f, true).draw(ctx);
        return full ? Glass.Mode.FULL : Glass.Mode.LITE;
    }

    /** How much a morphing drop thins across its motion while its two ends are {@code sep} sizes apart (0..0.12). */
    public static float morphSqueeze(float sep) { return 0.12f * Math.min(1f, sep); }

    /** The smooth-union radius of a morphing indicator, GUI px. */
    public static final float MORPH_K = 10f;

    /**
     * An Evade Glass wheel wedge (the emote wheel): an exact annular sector of the wheel centred on (cx, cy) from
     * {@code rIn} to {@code rOut}, around direction {@code deg} (0 = up, clockwise), {@code span} degrees wide, with
     * corners rounded {@code corner}. Its silhouette is the same as {@link #sector}'s: the material only works inside
     * it (a lip of at most 8 px or 20% of the thickness). {@code tint} (ARGB, alpha = Full tint strength) overrides the
     * style's tint (a hovered wedge warms toward the accent). Returns false (nothing drawn) with glass off.
     */
    public static boolean glassSector(DrawContext ctx, float cx, float cy, float rIn, float rOut, float deg, float span, float corner,
                                      GlassStyle s, int tint, float lift, float mx, float my) {
        Glass.Mode mode = Glass.mode();
        if (mode == Glass.Mode.OFF || !gpu()) return false;
        boolean full = mode == Glass.Mode.FULL && s.slot >= 0 && Glass.fullLastFrameSoFar() < MAX_FULL_GLASS && Glass.claimSlot(s.slot);
        float a = full ? (tint >>> 24) / 255f : Math.max((tint >>> 24) / 255f, Glass.liteAlpha(tint | 0xFF000000));
        float lip = Math.min(8f, (rOut - rIn) * 0.20f);
        UiShape.Shape g = UiShape.shape(0, 0, 1, 1).sector(cx, cy, rIn, rOut, deg, span, corner);
        float ox = g.x1(), oy = g.y1();
        g.fill(Theme.alpha(tint | 0xFF000000, a))
                .glass(full ? s.slot : -1, lip, Math.min(1.5f * lip, s.refraction * (1f + 0.5f * lift)), s.specular * (1f + 0.4f * lift),
                        s.innerShadow, Theme.alpha(0xFFFFFFFF, s.glow * (1f + 1.2f * lift)), Glass.maxBackdropLum())
                .cursor(mx - ox, my - oy, net.evadeclient.gui.Motion.decorative() ? 0.4f + 0.6f * lift : 0f)
                .border(Theme.alpha(0xFFFFFFFF, 0.10f + 0.08f * lift), 1);
        if (full) g.grain(0.010f);
        g.draw(ctx);
        UiShape.shape(0, 0, 1, 1).sector(cx, cy, rIn, rOut, deg, span, corner).fill(Theme.alpha(0xFF000000, 0.18f))
                .asShadow(6f, 3f, true).draw(ctx);
        return true;
    }

    /** A solid wheel wedge with exactly the geometry of {@link #glassSector} (glass off, shader on). */
    public static void sector(DrawContext ctx, float cx, float cy, float rIn, float rOut, float deg, float span, float corner, int color) {
        if (!gpu()) return;
        UiShape.shape(0, 0, 1, 1).sector(cx, cy, rIn, rOut, deg, span, corner).fill(color).draw(ctx);
    }

    /**
     * A glass selection droplet (sidebar highlight, segmented thumb, toggle knob): CHIP glass, morphing between its
     * trailing position (x1, y1)-(x2, y2) shifted by (mdx, mdy) and its leading one while it glides. With glass off
     * it is the given solid fallback; returns whether glass drew it.
     */
    public static boolean droplet(Kit k, float x1, float y1, float x2, float y2, float r, float mdx, float mdy, float lift) {
        if (!Glass.on() || !gpu()) return false;
        glass(k.ctx, x1, y1, x2, y2, r, GlassStyle.CHIP, lift, k.mx, k.my, mdx, mdy);
        return true;
    }

    /** An additive glow around the rect (light: brightens what is under it). Counts against the kit's glow budget;
     *  nothing without the shader. */
    public static void glow(Kit k, float x1, float y1, float x2, float y2, float r, float sigma, int color) {
        if (!gpu() || (color >>> 24) == 0 || !k.glow()) return;
        UiShape.glow(k.ctx, x1, y1, x2, y2, r, sigma, color);
    }

    /**
     * The Evade slant: a bar from (x1, y1) to (x2, y2) sheared 12 degrees forward (the top leans right), with
     * anti-aliased slanted ends. Tab indicators, selected edge lights, progress heads.
     */
    public static void slant(DrawContext ctx, float x1, float y1, float x2, float y2, int color) {
        slant(ctx, x1, y1, x2, y2, color, 0f);
    }

    /** {@link #slant} morphing with a copy of itself {@code mdx} GUI px along (a gliding, stretching indicator). */
    public static void slant(DrawContext ctx, float x1, float y1, float x2, float y2, int color, float mdx) {
        if (!gpu()) { Theme.fill(ctx, Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), color); return; }
        var m = ctx.getMatrices();
        m.pushMatrix();
        try {
            float cy = (y1 + y2) / 2f, t = (float) Math.tan(Math.toRadians(Tokens.SLANT_DEG));
            m.translate(0, cy);
            m.mul(new Matrix3x2f(1, 0, -t, 1, 0, 0));
            UiShape.shape(x1, y1 - cy, x2, y2 - cy).radius(0.5f).fill(color).morph(mdx, 0, Math.max(2f, (y2 - y1) * 3f)).draw(ctx);
        } finally {
            m.popMatrix();
        }
    }

    /**
     * The selected-item edge light: a 2 px accent bar on the left edge of a card or row, centred vertically and at
     * most {@code 22} px tall, with the Evade slant. Kept short so the slant stays inside the item on tall cards
     * (a full-height slanted bar leans out of them).
     */
    public static void edgeLight(DrawContext ctx, float x, float y1, float y2, int color) {
        float h = Math.min(22f, y2 - y1 - 12f);
        if (h <= 2f) return;
        float cy = (y1 + y2) / 2f;
        slant(ctx, x + 3, cy - h / 2f, x + 5, cy + h / 2f, color);
    }

    /** A dashed rounded outline (empty slots: a key chip with no key, an empty recent colour). */
    public static void dashed(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        int dash = 3, gap = 2;
        for (int x = x1 + 2; x < x2 - 2; x += dash + gap) {
            Theme.fill(ctx, x, y1, Math.min(x + dash, x2 - 2), y1 + 1, color);
            Theme.fill(ctx, x, y2 - 1, Math.min(x + dash, x2 - 2), y2, color);
        }
        for (int y = y1 + 2; y < y2 - 2; y += dash + gap) {
            Theme.fill(ctx, x1, y, x1 + 1, Math.min(y + dash, y2 - 2), color);
            Theme.fill(ctx, x2 - 1, y, x2, Math.min(y + dash, y2 - 2), color);
        }
    }

    /** A full-screen scrim: n0 from 0.55 at the top to 0.78 at the bottom with a faint accent tint, dithered. */
    public static void scrim(DrawContext ctx, int w, int h, float strength) {
        int top = Theme.alpha(Tokens.N0, 0.55f * strength), bottom = Theme.alpha(Theme.lerpColor(Tokens.N0, Tokens.A900, 0.10f), 0.78f * strength);
        vgradient(ctx, 0, 0, w, h, 0, top, bottom);
    }

    /**
     * Hover tilt: a pseudo-rotation of at most 1.2 degrees toward the cursor for the card at (x1, y1)-(x2, y2), as a
     * scale and shear about its centre. {@code h} is the hover spring (0..1). Push before drawing the card, then
     * {@link #endTilt}. No tilt below Full motion; always pair the calls.
     */
    public static void beginTilt(Kit k, float x1, float y1, float x2, float y2, float h) {
        var m = k.ctx.getMatrices();
        m.pushMatrix();
        if (h <= 0.001f || !net.evadeclient.gui.Motion.decorative()) return;
        float cx = (x1 + x2) / 2f, cy = (y1 + y2) / 2f;
        float px = Math.max(-1, Math.min(1, (k.mx - cx) / Math.max(1f, (x2 - x1) / 2f)));
        float py = Math.max(-1, Math.min(1, (k.my - cy) / Math.max(1f, (y2 - y1) / 2f)));
        float sc = 1f + 0.012f * h;
        m.translate(cx, cy);
        m.mul(new Matrix3x2f(sc, 0.006f * px * h, 0.010f * py * h, sc, 0, 0));
        m.translate(-cx, -cy);
    }

    public static void endTilt(Kit k) { k.ctx.getMatrices().popMatrix(); }
}
