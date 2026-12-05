package net.evadeclient.installer;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/**
 * Evade's loading art, drawn in light with no pictures: the start-up splash, the launcher's own update and the
 * instance update/launch screen all use it, so every wait looks like the same thing.
 * <ul>
 *   <li>{@link #core}: the reactor. A ring of 60 slanted ticks with a light wave running round it, a progress arc
 *   with an emissive head (or, with no known progress, an arc that chases itself round), and the Evade mark in the
 *   middle, breathing slightly, with a sheen crossing it every few seconds.</li>
 *   <li>{@link #streaks}: the Evade motif in motion. Speed lines leaning 12° (the slant of the E) stream in from the
 *   right and fade out to the left, with a few embers drifting up.</li>
 * </ul>
 * Everything is a pure function of the time passed in, so the screenshot renderer gets a still frame and reduced
 * motion gets a calm one (pass {@code motion = false}).
 */
final class LoadingArt {
    private LoadingArt() {}

    private static final Color RED = Obsidian.RED600, HOT = Obsidian.RED500, PALE = Obsidian.RED200;

    /**
     * The reactor centred on {@code cx, cy}, {@code size} across (the outer tick ring). {@code progress} is 0..1, or
     * negative when how far along isn't known. {@code ms} is the animation clock.
     */
    static void core(Graphics2D g0, double cx, double cy, double size, double progress, long ms, boolean motion, Image mark) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            double t = motion ? ms / 1000.0 : 0.35;
            double r = size / 2;
            float pulse = (float) (0.5 + 0.5 * Math.sin(t * 2.1));

            // the glow behind it all, breathing
            Obsidian.glow(g, cx, cy, r * 1.55, r * 1.55, RED, 0.16f + 0.06f * pulse);
            Obsidian.glow(g, cx, cy, r * 0.75, r * 0.75, HOT, 0.10f + 0.05f * pulse);

            // the tick ring: 60 slanted ticks, a bright wave sweeping round once every 2.4 s
            int n = 60;
            double rOut = r, rIn = r * 0.86;
            double sweep = (t / 2.4) % 1.0;
            g.setStroke(new BasicStroke((float) Math.max(1.2, size / 140), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i < n; i++) {
                double f = i / (double) n;
                double a = f * Math.PI * 2 - Math.PI / 2;
                double d = (f - sweep) % 1.0;
                if (d < 0) d += 1;
                // the wave: bright at its head, a tail fading behind it
                double wave = Math.pow(1 - d, 6);
                boolean lit = progress >= 0 && f <= progress;
                float alpha = (float) (lit ? 0.42 + 0.5 * wave : 0.09 + 0.55 * wave);
                Color c = lit ? Obsidian.mix(RED, PALE, (float) wave * 0.7f) : Obsidian.mix(Obsidian.N700, PALE, (float) wave);
                g.setColor(Obsidian.alpha(c, alpha));
                double lean = 0.07; // the ticks lean like the E
                double x0 = cx + Math.cos(a) * rIn, y0 = cy + Math.sin(a) * rIn;
                double x1 = cx + Math.cos(a + lean) * rOut, y1 = cy + Math.sin(a + lean) * rOut;
                g.draw(new Line2D.Double(x0, y0, x1, y1));
            }

            // the progress ring: a sunken track and the red arc with a white-hot head
            double rr = r * 0.74;
            float thick = (float) Math.max(3, size * 0.035);
            Ellipse2D track = new Ellipse2D.Double(cx - rr, cy - rr, rr * 2, rr * 2);
            g.setStroke(new BasicStroke(thick, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Obsidian.white(0.07f));
            g.draw(track);
            double startDeg, extentDeg;
            if (progress >= 0) {
                startDeg = 90;
                extentDeg = -360 * Math.max(0.012, Math.min(1, progress));
            } else {
                // indeterminate: an arc that grows and shrinks while it travels (one lap every 1.4 s)
                double cyc = (t / 1.4) % 1.0;
                double grow = 0.5 - 0.5 * Math.cos(cyc * Math.PI * 2);
                startDeg = 90 - t * 300;
                extentDeg = -(40 + 220 * grow);
            }
            Arc2D arc = new Arc2D.Double(cx - rr, cy - rr, rr * 2, rr * 2, startDeg, extentDeg, Arc2D.OPEN);
            // soft bloom under the arc, then the arc
            g.setStroke(new BasicStroke(thick * 3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Obsidian.alpha(RED, 0.16f));
            g.draw(arc);
            g.setStroke(new BasicStroke(thick, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setPaint(Obsidian.linear(cx - rr, cy + rr, cx + rr, cy - rr, Obsidian.RED700, HOT));
            g.draw(arc);
            double head = Math.toRadians(startDeg + extentDeg);
            double hx = cx + Math.cos(head) * rr, hy = cy - Math.sin(head) * rr;
            Obsidian.glow(g, hx, hy, thick * 4.5, thick * 4.5, HOT, 0.75f);
            g.setColor(Obsidian.RED100);
            g.fill(new Ellipse2D.Double(hx - thick * 0.55, hy - thick * 0.55, thick * 1.1, thick * 1.1));

            // the inner disc: glass-dark, with a faint top light
            double rd = rr - thick * 2.2;
            Ellipse2D disc = new Ellipse2D.Double(cx - rd, cy - rd, rd * 2, rd * 2);
            g.setPaint(Obsidian.linear(cx, cy - rd, cx, cy + rd, new float[]{0f, 1f}, new Color(0x16181F), new Color(0x0A0B0F)));
            g.fill(disc);
            g.setStroke(new BasicStroke(1f));
            g.setColor(Obsidian.white(0.07f));
            g.draw(disc);

            // the mark, breathing, with a sheen sweeping across it every 3.2 s
            if (mark != null) {
                double ms0 = rd * 1.18 * (1 + 0.025 * pulse);
                markWithSheen(g, mark, cx - ms0 / 2, cy - ms0 / 2, ms0, motion ? (t % 3.2) / 1.1 : -1);
            }
        } finally {
            g.dispose();
        }
    }

    /** The mark at {@code x, y}, {@code s} square, and a diagonal light crossing it while {@code sheen} is in 0..1. */
    private static void markWithSheen(Graphics2D g, Image mark, double x, double y, double s, double sheen) {
        double k = Obsidian.scale(g);
        int px = Math.max(8, (int) Math.ceil(s * k));
        BufferedImage buf = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D b = buf.createGraphics();
        b.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        b.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        b.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        b.drawImage(mark, 0, 0, px, px, null);
        if (sheen >= 0 && sheen <= 1) {
            b.setComposite(AlphaComposite.SrcAtop);
            double sx = -px * 0.6 + px * 2.2 * sheen;
            b.setPaint(Obsidian.linear(sx, 0, sx + px * 0.45, px * 0.2, new float[]{0f, .5f, 1f},
                    Obsidian.white(0), Obsidian.white(0.75f), Obsidian.white(0)));
            b.fillRect(0, 0, px, px);
        }
        b.dispose();
        AffineTransform was = g.getTransform();
        g.translate(x, y);
        g.scale(s / px, s / px);
        g.drawImage(buf, 0, 0, null);
        g.setTransform(was);
    }

    /**
     * Speed lines streaming right to left across {@code x, y, w, h}, brightest at {@code focusX} (where they pass behind
     * the reactor), and embers drifting up. Clipped to the box; {@code alpha} scales it all.
     */
    static void streaks(Graphics2D g0, double x, double y, double w, double h, double focusX, long ms, boolean motion, float alpha) {
        if (w < 40 || h < 40 || alpha <= 0) return;
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.clip(new java.awt.geom.Rectangle2D.Double(x, y, w, h));
            double t = motion ? ms / 1000.0 : 0.9;
            // 14 lanes; each carries one streak, at its own speed, length and phase (fixed, so it never flickers)
            int lanes = 14;
            for (int i = 0; i < lanes; i++) {
                double seed = hash(i);
                double ly = y + h * (0.08 + 0.84 * ((i + 0.5) / lanes)) + (seed - 0.5) * h * 0.04;
                double speed = 0.18 + 0.32 * hash(i + 31);          // widths per second
                double len = w * (0.16 + 0.34 * hash(i + 77));
                double th = 1.2 + 4.5 * Math.pow(hash(i + 13), 2);
                double phase = (t * speed + hash(i + 5)) % 1.0;
                double head = x + w + len - (w + len * 2) * phase;   // moves right to left
                double tail = head + len;
                // brightest as it passes the focus; fades at both ends of the box
                double mid = (head + tail) / 2;
                double near = Math.exp(-Math.pow((mid - focusX) / (w * 0.32), 2));
                double edge = Math.min(1, Math.min((mid - x) / (w * 0.15), (x + w - mid) / (w * 0.15)));
                float a = (float) (alpha * Math.max(0, edge) * (0.18 + 0.62 * near) * (0.55 + 0.45 * hash(i + 99)));
                if (a <= 0.01) continue;
                double lean = th * Obsidian.SLANT * 2;
                Path2D p = new Path2D.Double();
                p.moveTo(head, ly + th / 2);
                p.lineTo(head + lean, ly - th / 2);
                p.lineTo(tail + lean, ly - th / 2);
                p.lineTo(tail, ly + th / 2);
                p.closePath();
                g.setPaint(Obsidian.linear(head, 0, tail, 0, new float[]{0f, .25f, 1f},
                        Obsidian.alpha(PALE, a), Obsidian.alpha(HOT, a * 0.85f), Obsidian.alpha(Obsidian.RED800, 0)));
                g.fill(p);
            }
            // embers: rising slowly, swaying, fading in and out
            for (int i = 0; i < 18; i++) {
                double life = 3.5 + 3 * hash(i + 200);
                double ph = (t / life + hash(i + 300)) % 1.0;
                double ex = x + w * hash(i + 400) + Math.sin(t * 0.9 + i) * 10;
                double ey = y + h * (1.05 - 1.1 * ph);
                float ea = (float) (alpha * Math.sin(ph * Math.PI) * (0.35 + 0.5 * hash(i + 500)));
                double er = 1 + 1.6 * hash(i + 600);
                Obsidian.glow(g, ex, ey, er * 5, er * 5, HOT, ea * 0.5f);
                g.setColor(Obsidian.alpha(Obsidian.RED300, ea));
                g.fill(new Ellipse2D.Double(ex - er / 2, ey - er / 2, er, er));
            }
        } finally {
            g.dispose();
        }
    }

    /** A fixed pseudo-random 0..1 for {@code i} (the same every frame). */
    static double hash(int i) {
        long z = (i + 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (z >>> 11) * 0x1.0p-53;
    }

    /** A three-dot "working" ellipsis that fills one dot at a time (for status lines). */
    static String dots(long ms, boolean motion) {
        if (!motion) return "…";
        int k = (int) ((ms / 420) % 4);
        return k == 0 ? "" : ".".repeat(k);
    }

    /** {@code bytes} as "8.4 MB" / "512 KB". */
    static String size(long bytes) {
        if (bytes < 1024 * 1024) return Math.max(0, bytes / 1024) + " KB";
        double mb = bytes / 1048576.0;
        return mb < 100 ? String.format(java.util.Locale.ROOT, "%.1f MB", mb) : Math.round(mb) + " MB";
    }

    /** Seconds as "about 12 s left" / "about 2 min left"; null when it isn't worth saying. */
    static String eta(double secs) {
        if (!(secs > 0) || secs > 3600) return null;
        if (secs < 3) return "almost done";
        if (secs < 60) return "about " + (int) Math.ceil(secs / 5) * 5 + " s left";
        return "about " + (int) Math.ceil(secs / 60) + " min left";
    }

    /** The shape of the rounded slab the splash draws on (kept here so the window shape and the paint agree). */
    static Shape slab(double w, double h) { return Obsidian.rr(0, 0, w, h, Obsidian.R_XL); }
}
