package net.evadeclient.installer;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

import static net.evadeclient.installer.LauncherView.DIM;
import static net.evadeclient.installer.LauncherView.FAINT;
import static net.evadeclient.installer.LauncherView.H;
import static net.evadeclient.installer.LauncherView.OK;
import static net.evadeclient.installer.LauncherView.TEXT;
import static net.evadeclient.installer.LauncherView.ellipsizeEnd;
import static net.evadeclient.installer.LauncherView.mix;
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

    /** Each version's colours: the light in the middle of its tile, and the dark at its edges. */
    private static Color[] palette(GameVersions.Version ver) {
        return ver == GameVersions.LATEST
                ? new Color[]{new Color(0x2FB36B), new Color(0x0D2A1C), new Color(0x46D486)}
                : new Color[]{new Color(0xE11D2E), new Color(0x2A0A10), new Color(0xFF4757)};
    }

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

    void paint(Graphics2D g) {
        v.pageTitle(g, "Versions", "Pick the Minecraft you want to play. Each version gets its own Evade build and mods made for it.");
        int top = 100, panelW = Math.min(380, Math.max(320, v.CW / 3));
        int gx = v.CX, gw = v.CW - panelW - 24;
        GameVersions.Version f = focused();
        int cols = gw >= 620 ? 2 : 1, gap = 20;
        int tw = (gw - gap * (cols - 1)) / cols, th = Math.min(300, (int) (tw * 0.78));
        int i = 0;
        for (GameVersions.Version ver : GameVersions.ALL) {
            int cx = gx + (i % cols) * (tw + gap), cy = top + (i / cols) * (th + 64);
            tile(g, ver, cx, cy, tw, th, ver == f);
            i++;
        }
        int ny = top + ((GameVersions.ALL.size() + cols - 1) / cols) * (th + 64) + 8;
        if (H - 24 - ny >= 150) notes(g, gx, ny, gw, Math.min(220, H - 24 - ny));
        details(g, f, gx + gw + 24, top, panelW, H - top - 24);
    }

    /** How versions work, in three lines, under the tiles. */
    private void notes(Graphics2D g, int x, int y, int w, int h) {
        v.card(g, x, y, w, h, false);
        int ix = x + 24, iw = w - 48, ty = y + 36;
        g.setFont(v.interBold.deriveFont(15f));
        g.setColor(TEXT);
        g.drawString("How versions work", ix, ty);
        String[] lines = {
                "Each version plays in its own instance, so mods made for one never end up in the other.",
                "The first time you play a version, Evade makes its instance and brings your settings, servers and HUD layout.",
                "Performance mods, shaders and voice chat come in the builds made for that version, checked before they install."};
        g.setFont(v.inter.deriveFont(13f));
        ty += 14;
        for (String l : lines) {
            List<String> wrapped = wrapLines(g, l, iw - 22, 2);
            if (ty + 20 * wrapped.size() > y + h - 12) break;
            g.setColor(OK);
            g.fillOval(ix + 2, ty + 9, 6, 6);
            g.setColor(DIM);
            for (String wl : wrapped) { ty += 20; g.drawString(wl, ix + 22, ty); }
            ty += 8;
        }
    }

    /** A version's art: a lit gradient, its chip, the version in large type and one line under it. */
    private void art(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h, float lit, boolean big) {
        Color[] c = palette(ver);
        double r = Obsidian.R_LG;
        Shape box = Obsidian.rr(x, y, w, h, r);
        g.setPaint(Obsidian.radial(x + w / 2.0, y + h * 0.42, w * 0.75, h * 0.85, new float[]{0f, 1f},
                mix(c[0], c[2], lit * 0.35f), c[1]));
        g.fill(box);
        // a soft sheen across the top and a darker floor, so the number sits in light
        g.setPaint(Obsidian.linear(0, y, 0, y + h, new float[]{0f, .45f, 1f},
                new Color(255, 255, 255, (int) (22 + 14 * lit)), new Color(255, 255, 255, 0), new Color(0, 0, 0, 70)));
        g.fill(box);
        blocks(g, x, y, w, h, c[2], lit);
        Obsidian.border(g, x, y, w, h, r, new Color(255, 255, 255, (int) (24 + 30 * lit)));
        // the chip
        g.setFont(v.interBold.deriveFont(big ? 11f : 11.5f));
        FontMetrics fm = g.getFontMetrics();
        int cw = fm.stringWidth(ver.tag()) + (int) (ver.tag().length() * 1.2f) + 20, chH = 24;
        g.setColor(ver == GameVersions.LATEST ? new Color(0x1E9E5A) : new Color(0xD3192A));
        g.fill(Obsidian.rr(x + 18, y + 18, cw, chH, 7));
        g.setColor(Color.WHITE);
        v.spaced(g, ver.tag(), x + 28, y + 18 + 17, 1.2f);
        // the version
        String num = big ? ver.id() : ver.family();
        float size = big ? Math.min(64f, w / 6.2f) : Math.min(84f, w / 4.6f);
        g.setFont(v.display(size));
        int ny = big ? y + 26 : y, nh = big ? h - 26 : (int) (h * 0.92); // big: below the chip
        g.setColor(new Color(0, 0, 0, 90));
        LauncherView.center(g, num, x, ny + 3, w, nh);
        g.setColor(Color.WHITE);
        LauncherView.center(g, num, x, ny, w, nh);
        if (!big) {
            g.setFont(v.inter.deriveFont(14f));
            g.setColor(new Color(255, 255, 255, 215));
            LauncherView.center(g, ellipsizeEnd(g, ver.blurb(), w - 40), x, y + h - 58, w, 30);
        }
    }

    /** A few pixel blocks drifting in the corners: a nod to the game without borrowing its art. */
    private static void blocks(Graphics2D g, int x, int y, int w, int h, Color c, float lit) {
        int s = Math.max(10, w / 22);
        int[][] at = {{1, 1}, {3, 2}, {2, 4}, {-2, 1}, {-4, 3}, {-1, -2}, {-3, -1}, {2, -2}};
        for (int k = 0; k < at.length; k++) {
            int bx = at[k][0] >= 0 ? x + at[k][0] * s : x + w + at[k][0] * s;
            int by = at[k][1] >= 0 ? y + 40 + at[k][1] * s : y + h + at[k][1] * s;
            g.setColor(Obsidian.alpha(k % 2 == 0 ? c : Color.WHITE, (k % 2 == 0 ? .16f : .06f) + .05f * lit));
            g.fillRect(bx, by, s - 2, s - 2);
        }
    }

    private void tile(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h, boolean on) {
        String id = "ver:" + ver.id();
        float t = v.anim(id, id.equals(v.hovered));
        int lift = Math.round(-3 * t);
        if (on) {
            g.setColor(Obsidian.alpha(palette(ver)[2], .9f));
            g.setStroke(new BasicStroke(2.5f));
            g.draw(Obsidian.rr(x - 4, y - 4 + lift, w + 8, h + 8, Obsidian.R_LG + 4));
            g.setStroke(new BasicStroke(1f));
        }
        Obsidian.glow(g, x + w / 2.0, y + h * 0.9, w * 0.5, h * 0.35, palette(ver)[0], .18f + .2f * t + (on ? .12f : 0));
        art(g, ver, x, y + lift, w, h, t, false);
        v.hit(id, new Rectangle(x, y, w, h));
        // under the tile: its name and a play arrow
        g.setFont(v.interBold.deriveFont(17f));
        g.setColor(TEXT);
        g.drawString(ver.label(), x + 2, y + h + 32);
        String pid = "ver-play:" + ver.id();
        float pt = v.anim(pid, pid.equals(v.hovered));
        int px = x + w - 30, py = y + h + 14;
        Path2D tri = new Path2D.Double();
        tri.moveTo(px + 6, py + 3);
        tri.lineTo(px + 22, py + 12);
        tri.lineTo(px + 6, py + 21);
        tri.closePath();
        g.setColor(mix(OK, mix(OK, Color.WHITE, .35f), pt));
        g.fill(tri);
        v.hit(pid, new Rectangle(px - 4, py - 4, 32, 32));
        v.game.name(pid, "Play " + ver.label());
        v.game.name(id, ver.label() + (on ? ", shown" : ""));
    }

    private void details(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h) {
        v.card(g, x, y, w, h, false);
        int ix = x + 22, iw = w - 44;
        int artH = Math.min(140, (int) (iw * 0.40));
        art(g, ver, ix, y + 22, iw, artH, .4f, true);
        int ty = y + 22 + artH + 40;
        g.setFont(v.interBold.deriveFont(21f));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, "Evade on " + ver.label(), iw), ix, ty);
        g.setFont(v.inter.deriveFont(13.5f));
        g.setColor(DIM);
        ty += 26;
        for (String l : wrapLines(g, ver.about(), iw, 4)) { g.drawString(l, ix, ty); ty += 20; }
        ty += 10;

        InstallerCore.Release r = v.release != null && v.release.minecraft().equals(ver.id()) ? v.release : null;
        Launcher.Instance inst = instanceFor(ver);
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Version", ver.id()});
        rows.add(new String[]{"Loader", r != null ? "Fabric " + r.loaderVersion() : "Fabric"});
        rows.add(new String[]{"Java", ver.java() + " (comes with Minecraft)"});
        rows.add(new String[]{"Performance", r != null && !r.performance().isEmpty() ? perfNames(r) : "Sodium, Lithium, FerriteCore and more, built for " + ver.id()});
        rows.add(new String[]{"Instance", inst != null ? inst.name : "New: “Evade " + ver.id() + "”"});
        int buttonTop = y + h - 22 - 52;
        for (String[] row : rows) {
            if (ty + 40 > buttonTop - 8) break;
            g.setFont(v.inter.deriveFont(13f));
            g.setColor(FAINT);
            g.drawString(row[0], ix, ty + 25);
            g.setFont(v.interSemi.deriveFont(13f));
            g.setColor(TEXT);
            int lw = 104;
            String val = ellipsizeEnd(g, row[1], iw - lw);
            g.drawString(val, ix + iw - g.getFontMetrics().stringWidth(val), ty + 25);
            g.setColor(LauncherView.HAIRLINE);
            g.fillRect(ix, ty + 39, iw, 1);
            ty += 40;
        }
        v.bigButton(g, "ver-play:" + ver.id(), ix, buttonTop, iw, 52, inst != null ? "Play " + ver.id() : "Set up and play " + ver.id(), true);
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
