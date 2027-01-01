package net.evadeclient.installer;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.TexturePaint;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

import static net.evadeclient.installer.LauncherView.DIM;
import static net.evadeclient.installer.LauncherView.FAINT;
import static net.evadeclient.installer.LauncherView.H;
import static net.evadeclient.installer.LauncherView.OK;
import static net.evadeclient.installer.LauncherView.TEXT;
import static net.evadeclient.installer.LauncherView.ellipsizeEnd;
import static net.evadeclient.installer.LauncherView.wrapLines;

/**
 * The Versions page: a card per Minecraft version Evade is built for ({@link GameVersions}), each with its own picture
 * of something that version added (src/main/resources/evade/versions, shot in the game with the gametest's SceneConsole),
 * and a details panel for the one picked: what it is, what's in it, which instance it plays, and a Play button. Three
 * versions lead with large cards ({@link GameVersions#LEADS}); the rest are small ones underneath. Play opens that
 * version's instance, or makes one ("Evade 26.3") with the selected instance's settings the first time. Click ids:
 * {@code ver:<id>} picks a card, {@code ver-play:<id>} plays it.
 */
final class VersionsPage {
    private final LauncherView v;
    /** The tile picked (its details are shown); null: the selected instance's version. */
    String focus;

    VersionsPage(LauncherView v) { this.v = v; }

    private GameVersions.Version focused() {
        GameVersions.Version f = GameVersions.of(focus);
        if (f != null) return f;
        Launcher.Instance sel = v.selected();
        return GameVersions.orDefault(sel != null ? sel.mc : null);
    }

    /** The instance Play would use for {@code ver} (the selected one when it's on it, else the first), or null. */
    private Launcher.Instance instanceFor(GameVersions.Version ver) {
        Launcher.Instance sel = v.selected();
        if (sel != null && ver.id().equals(sel.mc)) return sel;
        for (Launcher.Instance i : v.instances) if (ver.id().equals(i.mc)) return i;
        return null;
    }

    boolean click(String id) {
        if (id.startsWith("ver-play:")) {
            v.actions.playVersion(id.substring(9));
            return true;
        }
        if (id.startsWith("ver:")) {
            focus = id.substring(4);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ pictures

    /** Each version's picture at half and quarter size for the cards (all kept), and the picked one's at full size too. */
    private final Map<String, BufferedImage[]> small = new ConcurrentHashMap<>();
    private volatile String largeId;
    private volatile BufferedImage large;
    private boolean loading;

    /** Loads the cards' pictures the first time the page opens, off the UI thread. */
    private void loadPictures() {
        if (loading) return;
        loading = true;
        offThread(() -> {
            for (GameVersions.Version ver : GameVersions.ALL) {
                BufferedImage img = picture(ver);
                if (img == null) continue;
                BufferedImage half = half(img);
                small.put(ver.id(), new BufferedImage[]{half(half), half});
            }
        });
    }

    /** The picked version's picture at full size, or null until it's read. */
    private BufferedImage largePicture(GameVersions.Version ver) {
        if (!ver.id().equals(largeId)) {
            largeId = ver.id();
            large = null;
            offThread(() -> {
                BufferedImage img = picture(ver);
                if (ver.id().equals(largeId)) large = img;
            });
        }
        return large;
    }

    /** The smallest copy that still has a pixel for every one on screen: shrinking a big picture a lot makes it grainy. */
    private BufferedImage copyFor(Graphics2D g, GameVersions.Version ver, double w, double h, BufferedImage full) {
        BufferedImage[] copies = small.get(ver.id());
        double need = Math.max(w, h * 16 / 9) * g.getTransform().getScaleX();
        if (copies != null) for (BufferedImage c : copies) if (c.getWidth() >= need) return c;
        return full != null ? full : copies != null ? copies[copies.length - 1] : null;
    }

    /** Fills {@code shape} with the picture, scaled to cover the box. A fill has smooth edges; a clip's corners are jagged. */
    private static void fill(Graphics2D g, Shape shape, BufferedImage img, double x, double y, double w, double h) {
        double k = Math.max(w / img.getWidth(), h / img.getHeight()), dw = img.getWidth() * k, dh = img.getHeight() * k;
        g.setPaint(new TexturePaint(img, new Rectangle2D.Double(x - (dw - w) / 2, y - (dh - h) / 2, dw, dh)));
        g.fill(shape);
    }

    /** The part of a rounded box inside a rectangle. */
    private static Shape part(Shape box, double x, double y, double w, double h) {
        Area a = new Area(box);
        a.intersect(new Area(new Rectangle2D.Double(x, y, w, h)));
        return a;
    }

    private void offThread(Runnable work) {
        if (GraphicsEnvironment.isHeadless()) { work.run(); return; } // page pictures (Screenshots): one frame, so read first
        Thread t = new Thread(() -> { work.run(); SwingUtilities.invokeLater(v::repaint); }, "version-pictures");
        t.setDaemon(true);
        t.start();
    }

    /** A version's picture (Evade's own shot of something that version added, never Mojang's update artwork), or null. */
    private static BufferedImage picture(GameVersions.Version ver) {
        try (InputStream in = VersionsPage.class.getResourceAsStream("/evade/versions/" + ver.id() + ".jpg")) {
            BufferedImage read = in == null ? null : ImageIO.read(in);
            return read == null ? null : scaled(read, read.getWidth(), read.getHeight());
        } catch (IOException e) {
            return null;
        }
    }

    private static BufferedImage half(BufferedImage img) { return scaled(img, img.getWidth() / 2, img.getHeight() / 2); }

    private static BufferedImage scaled(BufferedImage img, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    // ------------------------------------------------------------------ the page

    void paint(Graphics2D g) {
        loadPictures();
        v.pageTitle(g, "Versions", "Pick the Minecraft you want to play. Each version gets its own Evade build and mods made for it.");
        int top = 100, bottom = H - 24, panelW = Math.min(360, Math.max(310, v.CW / 3));
        int gx = v.CX, gw = v.CW - panelW - 20;
        GameVersions.Version f = focused();
        int gap = 14, leads = GameVersions.LEADS.size(), cols = 3;
        int lw = (gw - gap * (leads - 1)) / leads, lh = 226;
        for (int i = 0; i < leads; i++) lead(g, GameVersions.LEADS.get(i), gx + i * (lw + gap), top, lw, lh, GameVersions.LEADS.get(i) == f);

        List<GameVersions.Version> more = GameVersions.ALL.stream().filter(ver -> !GameVersions.LEADS.contains(ver)).toList();
        int hy = top + lh + 32;
        g.setFont(v.interSemi.deriveFont(15f));
        g.setColor(TEXT);
        g.drawString("More versions", gx, hy);
        int hw = g.getFontMetrics().stringWidth("More versions");
        g.setFont(v.inter.deriveFont(12.5f));
        g.setColor(FAINT);
        g.drawString(ellipsizeEnd(g, "Use the one your server is on", gw - hw - 12), gx + hw + 12, hy);

        int my = hy + 14, rows = Math.max(1, (more.size() + cols - 1) / cols), mgap = 12;
        int tw = (gw - gap * (cols - 1)) / cols, th = (bottom - my - mgap * (rows - 1)) / rows;
        for (int i = 0; i < more.size(); i++)
            tile(g, more.get(i), gx + (i % cols) * (tw + gap), my + (i / cols) * (th + mgap), tw, th, more.get(i) == f);
        details(g, f, gx + gw + 20, top, panelW, bottom - top);
    }

    /** A large card: the version's picture on top, its number and what it's for underneath. */
    private void lead(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h, boolean on) {
        card(g, ver, x, y, w, h, on, true);
    }

    /** A small card: the number and the versions it covers, over the left of its picture. */
    private void tile(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h, boolean on) {
        card(g, ver, x, y, w, h, on, false);
    }

    private void card(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h, boolean on, boolean big) {
        String id = "ver:" + ver.id();
        float t = v.anim(id, id.equals(v.hovered));
        float s = v.anim("ver-on:" + ver.id(), on);
        int lift = Math.round(-2 * t), top = y + lift;
        int mode = ThemedGraphics.island(g); // photo cards keep the dark look in every theme
        int r = big ? Obsidian.R_LG : Obsidian.R_MD + 2;
        BufferedImage img = copyFor(g, ver, big ? w : w * .72, big ? h * .78 : h, null);
        if ((t == 0 || t == 1) && (s == 0 || s == 1))
            Obsidian.layer(g, java.util.Arrays.asList("version", ver.id(), img, t, s, big), x, top, w, h, 40, b -> photo(b, img, x, top, w, h, r, t, s, big));
        else photo(g, img, x, top, w, h, r, t, s, big);

        int pad = big ? 18 : 14, ix = x + pad, iw = w - pad * 2;
        if (s > 0.01f) { // a tick on the picked card
            int c = big ? 11 : 9, cx = x + w - pad - c + 4, cy = top + pad + c - 4;
            g.setColor(Obsidian.alpha(Obsidian.RED500, s));
            g.fill(new Ellipse2D.Double(cx - c, cy - c, c * 2, c * 2));
            LauncherView.icon(g, "check", cx, cy, big ? 12 : 10, Obsidian.alpha(Color.WHITE, s));
        }
        // the line under the number: where it plays once it's set up, else what it's for
        Launcher.Instance inst = instanceFor(ver);
        int by = top + h - (big ? 18 : 14), tx = ix;
        if (inst != null) {
            g.setColor(OK);
            g.fill(new Ellipse2D.Double(ix, by - 8, 7, 7));
            tx += 13;
        }
        g.setFont(v.inter.deriveFont(big ? 13f : 12f));
        g.setColor(Obsidian.N900);
        g.drawString(ellipsizeEnd(g, inst != null ? "Plays in " + inst.name : ver.blurb(), ix + iw - tx), tx, by);
        g.setFont(v.display(big ? 34f : 22f));
        g.setColor(TEXT);
        g.drawString(ver.id(), ix - 1, by - (big ? 24 : 20));
        ThemedGraphics.mode(g, mode);
        v.hit(id, new Rectangle(x, y, w, h));
        v.game.name(id, ver.label() + ", " + ver.blurb() + (on ? ", shown" : ""));
    }

    /** A card's picture, shaded only where its words are; the picked one has a red edge and light. */
    private static void photo(Graphics2D g, BufferedImage img, int x, int y, int w, int h, int r, float t, float s, boolean big) {
        Shape box = Obsidian.rr(x, y, w, h, r);
        Obsidian.shadow(g, x, y, w, h, r, 4, 14, .45f);
        if (s > 0.01f) Obsidian.glow(g, x + w / 2.0, y + h, w * 0.5, h * 0.25, Obsidian.RED500, .22f * s);
        Color ink = Obsidian.N50;
        g.setColor(LauncherView.CARD);
        g.fill(box);
        if (big) {
            if (img != null) fill(g, part(box, x, y, w, h * .78), img, x, y, w, h * .78);
            g.setPaint(Obsidian.linear(0, y + h * .30, 0, y + h * .77, new float[]{0f, .62f, 1f},
                    Obsidian.alpha(ink, 0), Obsidian.alpha(ink, .80f), ink));
            g.fill(box);
        } else { // the picture starts right of the number and fades in
            double px = x + w * .28;
            if (img != null) fill(g, box, img, px, y, x + w - px, h);
            g.setPaint(Obsidian.linear((float) px, 0, x + w, 0, new float[]{0f, .22f, .62f},
                    ink, Obsidian.alpha(ink, .74f), Obsidian.alpha(ink, 0)));
            g.fill(box);
            g.setPaint(Obsidian.linear(0, y + h * .45, 0, y + h, Obsidian.alpha(ink, 0), Obsidian.alpha(ink, .74f)));
            g.fill(box);
        }
        Obsidian.border(g, x, y, w, h, r, LauncherView.mix(Obsidian.white(.10f + .12f * t), Obsidian.alpha(Obsidian.RED500, .95f), s));
        if (s > 0.01f) {
            g.setStroke(new BasicStroke(2f));
            g.setColor(Obsidian.alpha(Obsidian.RED500, .9f * s));
            g.draw(Obsidian.rr(x + 0.5, y + 0.5, w - 1, h - 1, r));
            g.setStroke(new BasicStroke(1f));
        }
    }

    private void details(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h) {
        v.card(g, x, y, w, h, false);
        int ix = x + 24, iw = w - 48, ph = 184;
        // the picture fills the panel's top, inside its edge
        BufferedImage img = copyFor(g, ver, w, ph, largePicture(ver));
        if (img != null) fill(g, part(Obsidian.rr(x + 1, y + 1, w - 2, h - 2, Obsidian.R_MD + 1), x, y, w, ph), img, x, y, w, ph);

        int ty = y + ph + 40;
        g.setFont(v.display(28f));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, ver.label(), iw), ix - 1, ty);
        ty += 22;
        g.setFont(v.interSemi.deriveFont(12.5f));
        g.setColor(FAINT);
        g.drawString(ellipsizeEnd(g, ver.update() + ", " + ver.since(), iw), ix, ty);
        ty += 26;
        g.setFont(v.inter.deriveFont(13f));
        g.setColor(DIM);
        for (String l : wrapLines(g, ver.about(), iw, 7)) { g.drawString(l, ix, ty); ty += 18; }

        InstallerCore.Release r = v.release != null && v.release.minecraft().equals(ver.id()) ? v.release : null;
        Launcher.Instance inst = instanceFor(ver);
        List<String[]> rows = new ArrayList<>(); // most useful first: the last ones are left out when there's no room
        rows.add(new String[]{"Instance", inst != null ? inst.name : "New: “Evade " + ver.id() + "”"});
        rows.add(new String[]{"Evade", r != null ? "Client " + r.evadeVersion() : "Latest build"});
        if (ver.full()) rows.add(new String[]{"Performance", r != null && !r.performance().isEmpty() ? perfNames(r) : "Sodium and more"});
        rows.add(new String[]{"Loader", r != null ? (ver.full() ? "Fabric " : "Legacy Fabric ") + r.loaderVersion() : ver.full() ? "Fabric" : "Legacy Fabric"});
        rows.add(new String[]{"Java", ver.java() + ", comes with Minecraft"});
        int buttonTop = y + h - 24 - 64, rowH = 34;
        for (String[] row : rows) {
            if (ty + rowH > buttonTop - 10) break;
            g.setColor(LauncherView.HAIRLINE);
            g.fillRect(ix, ty, iw, 1);
            g.setFont(v.inter.deriveFont(12.5f));
            g.setColor(FAINT);
            g.drawString(row[0], ix, ty + 22);
            g.setFont(v.interSemi.deriveFont(12.5f));
            g.setColor(TEXT);
            String val = ellipsizeEnd(g, row[1], iw - 100);
            g.drawString(val, ix + iw - g.getFontMetrics().stringWidth(val), ty + 22);
            ty += rowH;
        }
        String pid = "ver-play:" + ver.id();
        v.launchButton(g, pid, ix, buttonTop, iw, 64, "PLAY " + ver.id(), inst != null ? "OPENS " + inst.name.toUpperCase(java.util.Locale.ROOT) : "SETS UP FIRST", true);
        v.game.name(pid, "Play " + ver.label());
    }

    private static String perfNames(InstallerCore.Release r) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (InstallerCore.ModFile f : r.performance()) {
            if (n == 3) { sb.append(" +").append(r.performance().size() - 3); break; }
            if (n > 0) sb.append(", ");
            sb.append(f.name());
            n++;
        }
        return sb.toString();
    }
}
