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

    private static final int ROW = 66, GROUP = 34;

    void paint(Graphics2D g) {
        v.pageTitle(g, "Versions", "Pick the Minecraft you want to play. Each version keeps its own mods, settings and worlds.");
        int top = 104, h = H - top - 24, listW = 380;
        GameVersions.Version f = focused();
        list(g, f, v.CX, top, listW, h);
        details(g, f, v.CX + listW + 24, top, v.CW - listW - 24, h);
    }

    /** Every version Evade is built for, newest first: the newest line on its own, the rest under Older. */
    private void list(Graphics2D g, GameVersions.Version f, int x, int y, int w, int h) {
        v.card(g, x, y, w, h, false);
        Rectangle area = new Rectangle(x + 1, y + 8, w - 2, h - 16);
        String newest = GameVersions.ALL.get(0).family();
        int content = 8;
        String group = null;
        for (GameVersions.Version ver : GameVersions.ALL) {
            String in = ver.family().equals(newest) ? "Newest" : "Older";
            if (!in.equals(group)) { content += GROUP; group = in; }
            content += ROW;
        }
        int ry = area.y - Math.round(v.scrollOf("versions"));
        Shape was = g.getClip();
        Rectangle clipWas = v.clip;
        g.clip(area);
        v.clip = area;
        group = null;
        for (GameVersions.Version ver : GameVersions.ALL) {
            String in = ver.family().equals(newest) ? "Newest" : "Older";
            if (!in.equals(group)) {
                v.label(g, in, x + 24, ry + 23);
                ry += GROUP;
                group = in;
            }
            row(g, ver, x + 10, ry, w - 20, ver == f);
            ry += ROW;
        }
        v.clip = clipWas;
        v.scrollArea(g, "versions", area, content);
        g.setClip(was);
    }

    private void row(Graphics2D g, GameVersions.Version ver, int x, int y, int w, boolean on) {
        String id = "ver:" + ver.id();
        float t = v.anim(id, id.equals(v.hovered)), s = v.anim("ver-on:" + ver.id(), on);
        if (t > 0.01f && s < 0.99f) {
            g.setColor(Obsidian.alpha(Obsidian.N250, .55f * t * (1 - s)));
            g.fill(Obsidian.rr(x, y, w, ROW - 4, Obsidian.R_SM));
        }
        Obsidian.selected(g, x, y, w, ROW - 4, Obsidian.R_SM, s);
        g.setFont(v.monoBold.deriveFont(17f));
        g.setColor(TEXT);
        g.drawString(ver.id(), x + 14, y + 27);
        g.setFont(v.inter.deriveFont(12.5f));
        g.setColor(DIM);
        g.drawString(ellipsizeEnd(g, ver.blurb(), w - 28), x + 14, y + 47);
        Launcher.Instance inst = instanceFor(ver);
        if (inst != null) {
            String where = ellipsizeEnd(g, inst.name, w - 160);
            g.drawString(where, x + w - 14 - g.getFontMetrics().stringWidth(where), y + 26);
        }
        v.hit(id, new Rectangle(x, y, w, ROW - 4));
        v.game.name(id, ver.label() + (on ? ", shown" : ""));
    }

    /** The picked version: what it is, what Evade puts in it, and Play. */
    private void details(Graphics2D g, GameVersions.Version ver, int x, int y, int w, int h) {
        v.card(g, x, y, w, h, false);
        int ix = x + 28, iw = w - 56;
        g.setFont(v.monoBold.deriveFont(48f));
        g.setColor(TEXT);
        g.drawString(ver.id(), ix - 2, y + 72);
        g.setFont(v.inter.deriveFont(12.5f));
        g.setColor(DIM);
        String out = "Minecraft Java Edition, released " + ver.since();
        g.drawString(ellipsizeEnd(g, out, iw), ix, y + 100);
        g.setFont(v.inter.deriveFont(14f));
        g.setColor(Obsidian.N900);
        int ty = y + 134;
        for (String l : wrapLines(g, ver.about(), Math.min(iw, 540), 4)) { g.drawString(l, ix, ty); ty += 22; }
        ty += 6;

        InstallerCore.Release r = v.release != null && v.release.minecraft().equals(ver.id()) ? v.release : null;
        Launcher.Instance inst = instanceFor(ver);
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Evade", r != null ? r.evadeVersion() : "Latest build"});
        rows.add(new String[]{"Mod loader", r != null ? (ver.full() ? "Fabric " : "Legacy Fabric ") + r.loaderVersion() : ver.full() ? "Fabric" : "Legacy Fabric"});
        rows.add(new String[]{"Java", ver.java() + ", comes with Minecraft"});
        if (ver.full()) rows.add(new String[]{"FPS mods", r != null && !r.performance().isEmpty() ? perfNames(r) : "Sodium, Lithium and more"});
        rows.add(new String[]{"Instance", inst != null ? inst.name : "Makes a new one called Evade " + ver.id()});
        int buttonTop = y + h - 24 - 56;
        for (String[] row : rows) {
            if (ty + 40 > buttonTop - 8) break;
            g.setColor(LauncherView.HAIRLINE);
            g.fillRect(ix, ty, iw, 1);
            g.setFont(v.inter.deriveFont(13f));
            g.setColor(DIM);
            g.drawString(row[0], ix, ty + 26);
            g.setColor(TEXT);
            g.drawString(ellipsizeEnd(g, row[1], iw - 130), ix + 130, ty + 26);
            ty += 42;
        }
        String pid = "ver-play:" + ver.id();
        v.launchButton(g, pid, ix, buttonTop, 260, 56, inst != null ? "Play " + ver.id() : "Install " + ver.id(), true);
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
