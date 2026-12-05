package net.evadeclient.installer;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.io.InputStream;

/**
 * The start-up splash: from the moment Evade is opened until its window is ready (finding Java, the first-start copy
 * of Java, finishing a launcher update, starting Clips), a small slab shows Evade's reactor turning over its speed
 * lines, the wordmark and what's happening. Without it, a slow start was a few seconds of nothing.
 * <p>
 * It appears only if starting takes longer than {@link #DELAY_MS}, so a quick start (or a second start that only
 * brings the open window forward) never flashes it. It fades out as the launcher window appears. Never shown with
 * {@code --minimized} (the tray start with Windows) or without a display.
 */
final class BootSplash {
    private BootSplash() {}

    static final int DELAY_MS = 220;
    private static final int W = 420, H = 300;

    private static JWindow window;
    private static Canvas canvas;
    private static Timer tick, delay;
    private static volatile String title = "Starting Evade", detail = "";
    private static volatile boolean closed;
    private static long shownAt;

    /** Shows the splash (after {@link #DELAY_MS}) with this status. Safe from any thread; does nothing headless. */
    static void show(String status, String sub) {
        if (GraphicsEnvironment.isHeadless() || closed) return;
        status(status, sub);
        SwingUtilities.invokeLater(() -> {
            if (closed || delay != null) return;
            delay = new Timer(DELAY_MS, e -> open());
            delay.setRepeats(false);
            delay.start();
        });
    }

    /** Changes what the splash says ("Setting up Evade's own Java", …). */
    static void status(String status, String sub) {
        title = status == null ? "" : status;
        detail = sub == null ? "" : sub;
        Canvas c = canvas;
        if (c != null) c.repaint();
    }

    /** Fades the splash out (the launcher window is up). Safe from any thread, and to call more than once. */
    static void close() {
        closed = true;
        SwingUtilities.invokeLater(() -> {
            if (delay != null) delay.stop();
            if (window == null) return;
            JWindow w = window;
            boolean fade = !LauncherTheme.reduceMotion() && translucent();
            if (!fade) { dispose(); return; }
            long from = System.currentTimeMillis();
            Timer t = new Timer(16, null);
            t.addActionListener(e -> {
                float k = Math.min(1f, (System.currentTimeMillis() - from) / 220f);
                try { w.setOpacity(1f - k); } catch (RuntimeException ex) { k = 1f; }
                if (k >= 1f) { t.stop(); dispose(); }
            });
            t.start();
        });
    }

    /** Closes the splash at once (this program is about to exit, or hand over to another copy). */
    static void closeNow() {
        closed = true;
        if (GraphicsEnvironment.isHeadless()) return;
        try { SwingUtilities.invokeAndWait(BootSplash::dispose); } catch (Exception ignored) { }
    }

    private static void dispose() {
        if (tick != null) tick.stop();
        if (window != null) window.dispose();
        window = null;
        canvas = null;
    }

    private static boolean translucent() {
        try {
            GraphicsDevice d = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
            return d.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
                    && d.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.TRANSLUCENT);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void open() {
        if (closed || window != null) return;
        try {
            JWindow w = new JWindow();
            w.setType(java.awt.Window.Type.UTILITY);
            Canvas c = new Canvas();
            boolean see = translucent();
            if (see) w.setBackground(new Color(0, 0, 0, 0));
            c.setOpaque(!see);
            w.setContentPane(c);
            w.setSize(W, H);
            if (!see) try { w.setShape(LoadingArt.slab(W, H)); } catch (RuntimeException ignored) { }
            w.setLocationRelativeTo(null);
            try { w.setIconImages(java.util.List.of(LauncherView.image("/evade/icon-128.png"))); } catch (RuntimeException ignored) { }
            if (see && !LauncherTheme.reduceMotion()) w.setOpacity(0f);
            w.setVisible(true);
            window = w;
            canvas = c;
            shownAt = System.currentTimeMillis();
            tick = new Timer(16, e -> {
                if (window == null) return;
                if (see && !closed && !LauncherTheme.reduceMotion()) {
                    float k = Math.min(1f, (System.currentTimeMillis() - shownAt) / 200f);
                    try { window.setOpacity(k); } catch (RuntimeException ignored) { }
                }
                if (!LauncherTheme.reduceMotion() || System.currentTimeMillis() - shownAt < 300) c.repaint();
            });
            tick.start();
        } catch (RuntimeException | Error e) {
            dispose();
        }
    }

    /** The splash's painting (also used by the screenshot renderer, at a fixed time). */
    static final class Canvas extends JComponent {
        private final long start = System.currentTimeMillis();
        private final Font semi = font("/evade/inter-semibold.ttf"), regular = font("/evade/inter-medium.ttf");
        private final Image mark = load("/evade/mark.png"), word = load("/evade/word.png");
        /** Fixed animation time for screenshots (negative: live). */
        long frozen = -1;

        @Override protected void paintComponent(Graphics g0) {
            // through the theme, so a chosen accent colour carries; dark like the hero in every theme
            Graphics2D g = (Graphics2D) LauncherTheme.wrap(g0).create();
            if (g instanceof ThemedGraphics) ThemedGraphics.island(g);
            paintAt(g, getWidth(), getHeight(), frozen >= 0 ? frozen : System.currentTimeMillis() - start, frozen < 0 && !LauncherTheme.reduceMotion());
            g.dispose();
        }

        void paintAt(Graphics2D g, int w, int h, long ms, boolean motion) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            Shape slab = LoadingArt.slab(w, h);
            g.setPaint(Obsidian.linear(0, 0, 0, h, new float[]{0f, 1f}, Obsidian.N150, Obsidian.N50));
            g.fill(slab);
            Shape clip = g.getClip();
            g.clip(slab);
            Obsidian.glow(g, w / 2.0, h * 0.4, w * 0.6, h * 0.55, Obsidian.RED600, 0.12f);
            LoadingArt.streaks(g, 0, 10, w, h - 70, w / 2.0, ms, motion, 0.85f);
            // a top light and a hairline round the slab
            g.setPaint(Obsidian.linear(0, 0, 0, 70, Obsidian.white(.05f), Obsidian.white(0)));
            g.fill(slab);
            g.setClip(clip);
            g.setColor(Obsidian.white(0.09f));
            g.draw(Obsidian.rr(0.5, 0.5, w - 1, h - 1, Obsidian.R_XL));

            double size = 138;
            LoadingArt.core(g, w / 2.0, 96, size, -1, ms, motion, mark);
            if (word != null) {
                int ww = 118, wh = (int) Math.round(ww * word.getHeight(null) / (double) Math.max(1, word.getWidth(null)));
                g.drawImage(word, (w - ww) / 2, 176, ww, wh, null);
            }
            String t = title + (title.isEmpty() ? "" : LoadingArt.dots(ms, motion));
            g.setFont(semi.deriveFont(14f));
            g.setColor(Obsidian.N900);
            centre(g, t, w, h - 64, title);
            g.setFont(regular.deriveFont(11.5f));
            g.setColor(Obsidian.N600);
            String d = detail.isEmpty() ? "Evade Launcher " + LauncherInfo.VERSION : detail;
            centre(g, d, w, h - 40, d);
            // a hairline progress shimmer along the bottom edge
            double sx = motion ? ((ms % 1500) / 1500.0) : 0.4;
            double bw = w * 0.36, bx = -bw + (w + bw) * (sx * sx * (3 - 2 * sx));
            g.clip(slab);
            g.setPaint(Obsidian.linear(bx, 0, bx + bw, 0, new float[]{0f, .5f, 1f},
                    Obsidian.alpha(Obsidian.RED500, 0), Obsidian.alpha(Obsidian.RED400, .9f), Obsidian.alpha(Obsidian.RED500, 0)));
            g.fill(new java.awt.geom.Rectangle2D.Double(bx, h - 3, bw, 3));
            g.setClip(clip);
        }

        /** Centres {@code s}; the trailing dots don't move it ({@code base} is measured instead). */
        private static void centre(Graphics2D g, String s, int w, int y, String base) {
            int bw = g.getFontMetrics().stringWidth(base);
            g.drawString(s, (w - bw) / 2, y);
        }

        private static Font font(String path) {
            try (InputStream in = BootSplash.class.getResourceAsStream(path)) {
                if (in != null) return Font.createFont(Font.TRUETYPE_FONT, in);
            } catch (Exception ignored) { }
            return new Font(Font.SANS_SERIF, Font.PLAIN, 12);
        }

        private static Image load(String path) {
            try (InputStream in = BootSplash.class.getResourceAsStream(path)) {
                return in == null ? null : ImageIO.read(in);
            } catch (Exception e) {
                return null;
            }
        }
    }

    /** Renders the splash to an image (screenshots). */
    static BufferedImage render(String status, String sub, int scale) {
        status(status, sub);
        BufferedImage img = new BufferedImage(W * scale, H * scale, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.scale(scale, scale);
        Canvas c = new Canvas();
        c.paintAt(g, W, H, 2600, false);
        g.dispose();
        return img;
    }
}
