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
 * What every wait has in common: one flat progress bar (the start-up splash, the first install, an instance update and
 * the launcher's own update), and the words for sizes and times beside it.
 */
final class LoadingArt {
    private LoadingArt() {}

    /**
     * A progress bar: a quiet track with a solid red fill of {@code f} (0..1), or, when {@code f} is negative (how far
     * along isn't known), a red part travelling along it. {@code ms} is the animation clock.
     */
    static void bar(Graphics2D g, double x, double y, double w, double h, double f, long ms, boolean motion) {
        Shape track = Obsidian.rr(x, y, w, h, h / 2);
        g.setColor(Obsidian.white(.12f));
        g.fill(track);
        g.setColor(Obsidian.RED600);
        if (f >= 0) {
            if (f > 0) g.fill(Obsidian.rr(x, y, Math.max(h, w * Math.min(1, f)), h, h / 2));
            return;
        }
        double t = motion ? (ms % 1400) / 1400.0 : .35, e = t * t * (3 - 2 * t), part = w * .28;
        Shape clip = g.getClip();
        g.clip(track);
        g.fill(Obsidian.rr(x - part + (w + part) * e, y, part, h, h / 2));
        g.setClip(clip);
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
    static Shape slab(double w, double h) { return Obsidian.rr(0, 0, w, h, Obsidian.R_LG); }
}
