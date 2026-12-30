package net.evadeclient.installer;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Image;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.List;

import static net.evadeclient.installer.LauncherView.DIM;
import static net.evadeclient.installer.LauncherView.FAINT;
import static net.evadeclient.installer.LauncherView.H;
import static net.evadeclient.installer.LauncherView.OK;
import static net.evadeclient.installer.LauncherView.TEXT;
import static net.evadeclient.installer.LauncherView.ellipsizeEnd;
import static net.evadeclient.installer.LauncherView.wrapLines;

/**
 * The Versions page: a tile per Minecraft version Evade is built for ({@link GameVersions}), each in Evade's own art
 * (a lit gradient with the version number, never Mojang's update artwork), and a details panel for the one picked:
 * what it is, what's in it, which instance it plays, and a Play button. Play opens that version's instance, or makes
 * one ("Evade 26.3") with the selected instance's settings the first time. Click ids: {@code ver:<id>} picks a tile,
 * {@code ver-play:<id>} plays it.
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

    /** The game picture behind each version's card (Evade's own shots, never Mojang's update artwork). */
    private static String picture(GameVersions.Version ver) {
        return ver == GameVersions.LATEST ? "bg-world" : "bg-hud";
    }

    void paint(Graphics2D g) {
        v.pageTitle(g, "Versions", "Pick the Minecraft you want to play. Each version gets its own Evade build and mods made for it.");
        int top = 100, panelW = Math.min(360, Math.max(310, v.CW / 3));
        int gx = v.CX, gw = v.CW - panelW - 20;
        GameVersions.Version f = focused();
        int n = GameVersions.ALL.size(), gap = 16;
        int cols = gw >= 560 ? (n > 4 ? 3 : Math.min(n, 2)) : (n > 4 ? 2 : 1), rows = (n + cols - 1) / cols;
        int notesH = rows > 3 ? -gap : 132; // four rows of versions need the room the notes take
        int tw = (gw - gap * (cols - 1)) / cols;
        int th = (H - 24 - top - notesH - gap - gap * (rows - 1)) / rows;
        int i = 0;
        for (GameVersions.Version ver : GameVersions.ALL) {
            tile(g, ver, gx + (i % cols) * (tw + gap), top + (i / cols) * (th + gap), tw, th, ver == f);
            i++;
        }
        int ny = top + rows * th + (rows - 1) * gap + gap;
        if (notesH > 0) notes(g, gx, ny, gw, H - 24 - ny);
        details(g, f, gx + gw + 20, top, panelW, H - top - 24);
    }

    /** How versions work: three short points side by side, each with an icon. */
    private void notes(Graphics2D g, int x, int y, int w, int h) {
        v.card(g, x, y, w, h, false);
        String[][] items = {
                {"layers", "Kept apart", "Each version has its own instance, so mods never mix."},
                {"download", "Set up for you", "First play brings your settings, servers and HUD."},
                {"check", "Mods made for it", "Performance mods and shaders are checked per version."}};
        int pad = 20, cw = (w - pad * 2) / items.length;
        y += Math.max(0, (h - 104) / 2) - 4;
        h = Math.min(h, 112);
        for (int k = 0; k < items.length; k++) {
            int cx = x + pad + k * cw;
            if (k > 0) {
                g.setColor(LauncherView.HAIRLINE);
                g.fillRect(cx - 10, y + 22, 1, h - 44);
            }
            int ix = cx + (k > 0 ? 8 : 0);
            g.setColor(Obsidian.alpha(Obsidian.RED900, .55f));
            g.fill(Obsidian.rr(ix, y + 22, 34, 34, 10));
            LauncherView.icon(g, items[k][0], ix + 17, y + 39, 17, Obsidian.RED300);
            int tx = ix + 46, tw = cw - 46 - 18;
            g.setFont(v.interSemi.deriveFont(13.5f));
            g.setColor(TEXT);
            g.drawString(ellipsizeEnd(g, items[k][1], tw), tx, y + 36);
            g.setFont(v.inter.deriveFont(12f));
            g.setColor(DIM);
            int ly = y + 55;
            for (String l : wrapLines(g, items[k][2], tw, 3)) {
                if (ly > y + h - 12) break;
                g.drawString(l, tx, ly);
                ly += 17;
            }
        }
    }

    /** An outlined pill with spaced capitals (the same look as the Home page's "CLIENT 3.5.1"). */
    private int pill(Graphics2D g, String text, int x, int y, boolean accent) {
        g.setFont(v.interSemi.deriveFont(10f));
        int pw = (int) (g.getFontMetrics().stringWidth(text) + text.length() * 1.3f) + 24;
        g.setColor(accent ? Obsidian.alpha(Obsidian.RED900, .7f) : Obsidian.white(.07f));
        g.fill(Obsidian.rr(x, y, pw, 24, 12));
        Obsidian.border(g, x, y, pw, 24, 12, accent ? Obsidian.alpha(Obsidian.RED500, .55f) : Obsidian.white(.16f));
        g.setColor(accent ? Obsidian.RED300 : Obsidian.N900);
        v.spaced(g, text, x + 12, y + 16, 1.3f);
        return pw;
    }

    /**
     * A version's card: a dimmed game picture with the version in large type, its tag, one line about it and which
     * instance it plays. The picked one is lit red (border and a warm glow); the others stay quiet.
     */
    private void tile(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h, boolean on) {
        String id = "ver:" + ver.id();
        float t = v.anim(id, id.equals(v.hovered));
        float s = v.anim("ver-on:" + ver.id(), on);
        int lift = Math.round(-2 * t);
        int mode = ThemedGraphics.island(g); // photo cards keep the dark look in every theme
        y += lift;
        int r = Obsidian.R_LG, top = y;
        Image img = v.heroImages.get(picture(ver));
        if ((t == 0 || t == 1) && (s == 0 || s == 1)) Obsidian.layer(g, java.util.Arrays.asList("version", img, t, s), x, y, w, h, Math.max(48, h * .32), b -> photo(b, img, x, top, w, h, r, t, s));
        else photo(g, img, x, y, w, h, r, t, s);

        int pad = h < 170 ? 18 : 22, ix = x + pad, iw = w - pad * 2;
        boolean small = h < 170; // many versions: no room for the tag above the number (the details panel shows it)
        if (!small) pill(g, ver.tag(), ix, y + 20, false);
        // a tick on the picked card
        if (s > 0.01f) {
            int cx = x + w - (small ? 14 : 22) - 12, cy = y + (small ? 26 : 32);
            g.setColor(Obsidian.alpha(Obsidian.RED500, s));
            g.fill(new Ellipse2D.Double(cx - 12, cy - 12, 24, 24));
            LauncherView.icon(g, "check", cx, cy, 13, Obsidian.alpha(Color.WHITE, s));
        }
        // bottom block: label, the version big, the line, where it plays
        Launcher.Instance inst = instanceFor(ver);
        int by = y + h - (small ? 18 : 22);
        g.setFont(v.inter.deriveFont(12.5f));
        String where = inst != null ? "Plays in " + inst.name : small ? "Set up on first play" : "Set up the first time you play";
        g.setColor(inst != null ? OK : FAINT);
        g.fill(new Ellipse2D.Double(ix + 1, by - 9, 7, 7));
        g.setColor(DIM);
        g.drawString(ellipsizeEnd(g, where, iw - 16), ix + 15, by);
        by -= 28;
        g.setFont(v.inter.deriveFont(13.5f));
        g.setColor(Obsidian.N900);
        g.drawString(ellipsizeEnd(g, ver.blurb(), iw), ix, by);
        by -= 24;
        g.setFont(v.display(small ? 34f : Math.min(58f, Math.max(40f, w / 6.5f))));
        g.setColor(TEXT);
        g.drawString(ver.id(), ix - 2, by);
        by -= g.getFontMetrics().getAscent() - 4;
        g.setFont(v.interSemi.deriveFont(10.5f));
        g.setColor(FAINT);
        v.spaced(g, "MINECRAFT", ix, by, 1.6f);
        ThemedGraphics.mode(g, mode);
        v.hit(id, new Rectangle(x, y - lift, w, h));
        v.game.name(id, ver.label() + (on ? ", shown" : ""));
    }

    /** A version card's picture, dimmed, with the picked one's red light. */
    private static void photo(Graphics2D g, Image img, int x, int y, int w, int h, int r, float t, float s) {
        Shape box = Obsidian.rr(x, y, w, h, r);
        Obsidian.shadow(g, x, y, w, h, r, 4, 14, .45f);
        if (s > 0.01f) Obsidian.glow(g, x + w / 2.0, y + h, w * 0.55, h * 0.30, Obsidian.RED500, .22f * s);
        g.setColor(LauncherView.CARD);
        g.fill(box);
        Shape was = g.getClip();
        g.clip(box);
        if (img != null) LauncherView.cover(g, img, x, y, w, h, 0.5);
        Color ink = Obsidian.N50;
        g.setColor(Obsidian.alpha(ink, 0.55f - 0.12f * t - 0.08f * s));
        g.fill(box);
        g.setPaint(Obsidian.linear(0, y + h * 0.25, 0, y + h, new float[]{0f, .55f, 1f},
                Obsidian.alpha(ink, 0), Obsidian.alpha(ink, .82f), Obsidian.alpha(ink, .96f)));
        g.fill(box);
        // the picked card: a warm red wash rising from the bottom
        if (s > 0.01f) {
            g.setPaint(Obsidian.linear(0, y + h * 0.4, 0, y + h, Obsidian.alpha(Obsidian.RED900, 0), Obsidian.alpha(Obsidian.RED900, .30f * s)));
            g.fill(box);
        }
        g.setPaint(Obsidian.linear(0, y, 0, y + 70, Obsidian.white(.05f), Obsidian.white(0)));
        g.fill(box);
        g.setClip(was);
        Obsidian.border(g, x, y, w, h, r, LauncherView.mix(Obsidian.white(.08f + .06f * t), Obsidian.alpha(Obsidian.RED500, .95f), s));
        if (s > 0.01f) {
            g.setStroke(new BasicStroke(2f));
            g.setColor(Obsidian.alpha(Obsidian.RED500, .9f * s));
            g.draw(Obsidian.rr(x + 0.5, y + 0.5, w - 1, h - 1, r));
            g.setStroke(new BasicStroke(1f));
        }
    }

    private void details(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h) {
        v.card(g, x, y, w, h, false);
        int ix = x + 24, iw = w - 48;
        int ty = y + 26;
        int pw = pill(g, ver.tag(), ix, ty, ver == GameVersions.LATEST);
        g.setFont(v.inter.deriveFont(12f));
        g.setColor(FAINT);
        g.drawString(ellipsizeEnd(g, "Out " + ver.since(), iw - pw - 12), ix + pw + 12, ty + 16);
        ty += 24 + 46;
        g.setFont(v.display(30f));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, ver.label(), iw), ix - 1, ty);
        g.setFont(v.inter.deriveFont(13f));
        g.setColor(DIM);
        ty += 28;
        for (String l : wrapLines(g, ver.about(), iw, 4)) { g.drawString(l, ix, ty); ty += 19; }
        ty += 6;

        InstallerCore.Release r = v.release != null && v.release.minecraft().equals(ver.id()) ? v.release : null;
        Launcher.Instance inst = instanceFor(ver);
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Evade", r != null ? "Client " + r.evadeVersion() : "Latest build"});
        rows.add(new String[]{"Loader", r != null ? (ver.full() ? "Fabric " : "Legacy Fabric ") + r.loaderVersion() : ver.full() ? "Fabric" : "Legacy Fabric"});
        rows.add(new String[]{"Java", ver.java() + ", comes with Minecraft"});
        if (ver.full()) rows.add(new String[]{"Performance", r != null && !r.performance().isEmpty() ? perfNames(r) : "Sodium, Lithium and more"});
        rows.add(new String[]{"Instance", inst != null ? inst.name : "New: “Evade " + ver.id() + "”"});
        int buttonTop = y + h - 24 - 64;
        g.setColor(LauncherView.HAIRLINE);
        g.fillRect(ix, ty + 4, iw, 1);
        for (String[] row : rows) {
            if (ty + 38 > buttonTop - 12) break;
            g.setFont(v.inter.deriveFont(12.5f));
            g.setColor(FAINT);
            g.drawString(row[0], ix, ty + 28);
            g.setFont(v.interSemi.deriveFont(12.5f));
            g.setColor(TEXT);
            String val = ellipsizeEnd(g, row[1], iw - 100);
            g.drawString(val, ix + iw - g.getFontMetrics().stringWidth(val), ty + 28);
            g.setColor(LauncherView.HAIRLINE);
            g.fillRect(ix, ty + 42, iw, 1);
            ty += 38;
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
