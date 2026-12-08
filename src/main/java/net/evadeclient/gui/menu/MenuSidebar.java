package net.evadeclient.gui.menu;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Sidebar;
import net.evadeclient.social.SocialChat;
import net.evadeclient.social.SocialClient;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The menu's sidebar: the Evade lockup, the page list in three groups (with neutral counts and the gliding accent
 * highlight), a TOOLS grid of icon tiles for the screens the menu opens (HUD editor, keybinds, map, ...), and your
 * account chip at the bottom, which opens Friends and carries a small accent dot when something waits there.
 */
public final class MenuSidebar {
    private record Nav(String label, MenuPage page, String icon) {}
    private record Group(String header, List<Nav> items) {}
    private record Tool(String id, String label, String icon, Runnable action) {}

    private static final List<Group> GROUPS = List.of(
            new Group(null, List.of(new Nav("All mods", MenuPage.ALL, "all"))),
            new Group("Gameplay", List.of(new Nav("Controls", MenuPage.MODS, "controls"),
                    new Nav("Server-facing", MenuPage.SERVER, "server"), new Nav("Misc", MenuPage.MISC, "misc"))),
            new Group("Interface", List.of(new Nav("HUD", MenuPage.HUD, "hud"), new Nav("Visuals", MenuPage.VISUALS, "visuals"))),
            new Group("General", List.of(new Nav("Profiles", MenuPage.PROFILES, "profiles"), new Nav("Settings", MenuPage.SETTINGS, "settings"))));

    private final MenuHost host;
    private final List<Tool> tools;
    private final Map<String, int[]> rects = new HashMap<>();
    private int[] counts;

    static final int TOP = 52, HEADER = 18, GROUP_GAP = 4, TILE_H = 30, TOOL_H = 24, TOOL_PAD = 35;

    public MenuSidebar(MenuHost host) {
        this.host = host;
        this.tools = List.of(
                // Paired so the two long names share a column, not a row: every label shows in full.
                new Tool("edit", "HUD layout", "edit", () -> ((net.evadeclient.gui.EvadeMenu) host).editHud()),
                new Tool("keys", "Keybinds", "keyboard", net.evadeclient.gui.KeybindsScreen::openFromCurrent),
                new Tool("map", "World map", "map", net.evadeclient.gui.WorldMapScreen::openFromMenu),
                new Tool("play", "Servers", "server", net.evadeclient.module.misc.QuickPlay::open),
                new Tool("schem", "Schematics", "schematic", net.evadeclient.gui.SchematicBrowserScreen::openFromMenu),
                new Tool("browse", "Mods", "plus", net.evadeclient.gui.ModBrowserScreen::open),
                new Tool("shots", "Screenshots", "camera", net.evadeclient.gui.ScreenshotGalleryScreen::openFromCurrent),
                new Tool("wardrobe", "Wardrobe", "wardrobe", net.evadeclient.cosmetics.WardrobeScreen::openFromCurrent));
    }

    /** Category counts (modules don't change while the game runs). */
    private String count(MenuPage p) {
        if (p.category == null || p == MenuPage.SETTINGS) return null;
        if (counts == null) {
            counts = new int[MenuPage.values().length];
            for (MenuPage q : MenuPage.values()) if (q.category != null) counts[q.ordinal()] = host.modulesFor(q, "").size();
        }
        return String.valueOf(counts[p.ordinal()]);
    }

    public void wheel(double amount) { /* the sidebar fits at the design size */ }

    public void render(Kit k, int wx, int wy, int sw, int wh, boolean rail) {
        rects.clear();
        if (rail) { rail(k, wx, wy, sw, wh); return; }
        int x = wx + 12, w = sw - 24;
        net.evadeclient.util.Logo.lockup(k.ctx, wx + 20, wy + 16, 22);
        UiFont.caps(k.ctx, k.tr, "Client", wx + 48, wy + 36, Tokens.N600, Role.CAPS_SM, 1.6f, k.smooth);

        MenuPage page = host.page();
        // On a module's page the list it came from stays marked, at 60%: you always see where you are.
        boolean deep = host.selected() != null;
        boolean any = false;
        float base = Theme.fade;
        if (deep) Theme.fade = base * 0.6f;
        try { Sidebar.highlight(k, "nav", x, w); } finally { Theme.fade = base; }
        int y = wy + TOP;
        for (Group g : GROUPS) {
            if (g.header != null) {
                y += GROUP_GAP;
                Sidebar.header(k, g.header.toUpperCase(java.util.Locale.ROOT), x + 10, y + 6);
                y += HEADER;
            }
            for (Nav n : g.items) {
                boolean sel = n.page == page || (n.page == MenuPage.ALL && page == MenuPage.PINNED);
                if (deep && page == MenuPage.SETTINGS) sel = false;
                any |= sel;
                String id = "nav:" + n.label;
                Sidebar.item(k, "nav", id, x, y, w, n.icon, n.label, count(n.page), sel, false, () -> host.go(n.page));
                rects.put(id, new int[]{x, y, x + w, y + Sidebar.ITEM_H});
                y += Sidebar.ITEM_H;
            }
        }
        if (!any) k.remember("nav#selY", null);

        // Tools: the screens the menu opens, as a two-column list with their names.
        y += GROUP_GAP;
        Sidebar.header(k, "TOOLS", x + 10, y + 6);
        y += HEADER;
        // Each column is as wide as its longest name (glyph 11 + 14 + 4, text, 6 right): nothing truncates. If the
        // two together don't fit, the list falls back to one column of full names.
        // On a small window the names step down to SMALL before anything is cut (CRITIQUE10: "HUD layo…" at 1280x720).
        int gap = 2;
        Role role = Role.LABEL;
        int[] cw2 = toolCols(k, role);
        if (cw2[0] + cw2[1] + gap > w) { role = Role.SMALL; cw2 = toolCols(k, role); }
        int lw = cw2[0], rw = cw2[1];
        if (lw + rw + gap <= w) {
            int extra = (w - lw - rw - gap) / 2;
            lw += extra; rw = w - lw - gap;
            for (int i = 0; i < tools.size(); i++) {
                Tool t = tools.get(i);
                boolean right = i % 2 == 1;
                toolRow(k, "tool:" + t.id, x + (right ? lw + gap : 0), y + (i / 2) * TOOL_H, right ? rw : lw, t, role);
            }
        } else {
            int rows = Math.max(1, (wy + wh - 48 - y) / TOOL_H);
            int cols = (tools.size() + rows - 1) / rows;
            int cw = (w - (cols - 1) * gap) / Math.max(1, cols);
            for (int i = 0; i < tools.size(); i++)
                toolRow(k, "tool:" + tools.get(i).id, x + (i / rows) * (cw + gap), y + (i % rows) * TOOL_H, cw, tools.get(i), role);
        }
        footer(k, wx + 10, wy + wh - 44, sw - 20, page == MenuPage.FRIENDS && !deep, false);
    }

    /** One labelled tool: a 16 px glyph and a LABEL caption, a soft fill on hover. */
    /** Each column as wide as its longest name at this size (glyph, gap, text, right pad). */
    private int[] toolCols(Kit k, Role role) {
        int lw = 0, rw = 0;
        for (int i = 0; i < tools.size(); i++) {
            int tw = k.width(shortLabel(tools.get(i)), role) + TOOL_PAD;
            if (i % 2 == 0) lw = Math.max(lw, tw); else rw = Math.max(rw, tw);
        }
        return new int[]{lw, rw};
    }

    /** The tool grid is two narrow columns: a language may give a tool a shorter caption there ("Tool: <name>"). */
    private static String shortLabel(Tool t) {
        String key = "Tool: " + t.label;
        return net.evadeclient.util.Lang.has(key) ? net.evadeclient.util.Lang.tr(key) : t.label;
    }

    private void toolRow(Kit k, String id, int x, int y, int w, Tool t, Role role) {
        int h = TOOL_H - 2;
        int st = k.state(id, x, y, x + w, y + h, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        if (hov > 0.01f) Paint.rect(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.N250, 0.75f * hov));
        // The same icon column and size as the page list above (CRITIQUE6: the tools sat 3 px left): centred on the page icons' centre line.
        Icons.draw(k.ctx, t.icon, x + 11, y + (h - 14) / 2, 14, Theme.lerpColor(Tokens.N700, Tokens.N950, hov));
        k.textCentredY(host.fit(shortLabel(t), role, w - 32), x + 29, y + h / 2f, Theme.lerpColor(Tokens.N800, Tokens.N950, hov), role);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, t.action);
        if (k.speaking(id)) k.describe(id, t.label + ", opens a screen");
        rects.put(id, new int[]{x, y, x + w, y + h});
    }

    /**
     * The compact layout's icon rail (small windows): the Evade mark, the pages as 32 px icon buttons with the accent
     * edge on the current one, the tools in two columns, and your head at the bottom. Names show as tooltips.
     */
    private void rail(Kit k, int wx, int wy, int sw, int wh) {
        net.evadeclient.util.Logo.mark(k.ctx, wx + (sw - 20) / 2, wy + 12, 20);
        MenuPage page = host.page();
        boolean deep = host.selected() != null;
        int y = wy + 38, x = wx + 6, w = sw - 12;
        for (Group g : GROUPS) {
            if (g.header != null) { Paint.fadeLine(k.ctx, x + 4, y + 2, x + w - 4, Theme.alpha(0xFFFFFFFF, 0.07f)); y += 5; }
            for (Nav n : g.items) {
                boolean sel = n.page == page || (n.page == MenuPage.ALL && page == MenuPage.PINNED);
                String id = "nav:" + n.label;
                railButton(k, id, x, y, w, 23, n.icon, n.label, sel ? (deep ? 0.6f : 1f) : 0f, () -> host.go(n.page));
                y += 24;
            }
        }
        y += 2;
        Paint.fadeLine(k.ctx, x + 4, y, x + w - 4, Theme.alpha(0xFFFFFFFF, 0.07f));
        y += 4;
        int tw = (w - 2) / 2;
        for (int i = 0; i < tools.size(); i++) {
            Tool t = tools.get(i);
            railButton(k, "tool:" + t.id, x + (i % 2) * (tw + 2), y + (i / 2) * 21, tw, 19, t.icon, t.label, 0f, t.action);
        }
        footer(k, wx + 6, wy + wh - 36, sw - 12, page == MenuPage.FRIENDS && !deep, true);
    }

    private void railButton(Kit k, String id, int x, int y, int w, int h, String icon, String label, float sel, Runnable action) {
        int st = k.state(id, x, y, x + w, y + h, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        if (sel > 0) {
            float base = Theme.fade;
            Theme.fade = base * sel;
            try {
                Paint.hgradient(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.lerpColor(Tokens.N200, Tokens.A900, 0.5f), Theme.alpha(Tokens.N200, 0.2f));
                Paint.slant(k.ctx, x + 2, y + 6, x + 4, y + h - 6, Tokens.A500);
            } finally {
                Theme.fade = base;
            }
        } else if (hov > 0.01f) {
            Paint.rect(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.N250, 0.75f * hov));
        }
        int is = Math.min(16, h - 6);
        Icons.draw(k.ctx, icon, x + (w - is) / 2, y + (h - is) / 2, is, sel > 0 ? Tokens.A400 : Theme.lerpColor(Tokens.N700, Tokens.N950, hov));
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, action);
        k.tooltip(id, label, null, x, y, x + w, y + h);
        rects.put(id, new int[]{x, y, x + w, y + h});
    }

    private void tile(Kit k, String id, int x, int y, int w, String icon, String label, Runnable action) {
        int st = k.state(id, x, y, x + w, y + TILE_H, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        float press = (st & Kit.PRESSED) != 0 ? 0.5f / Theme.deviceScale(k.ctx) : 0f;
        Paint.surface(k.ctx, x, y + press, x + w, y + TILE_H + press, Tokens.R_SM,
                Tokens.E2.noAmbient().withFill(Theme.lerpColor(Theme.alpha(Tokens.N200, 0.55f), Tokens.N250, hov)), hov, k.mx - x);
        Icons.draw(k.ctx, icon, x + (w - 16) / 2, Math.round(y + press + (TILE_H - 16) / 2f), 16, Theme.lerpColor(Tokens.N700, Tokens.N950, hov));
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + TILE_H, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + TILE_H, action);
        k.tooltip(id, label, null, x, y, x + w, y + TILE_H);
        rects.put(id, new int[]{x, y, x + w, y + TILE_H});
    }

    /** Your account chip: head, name and how many friends are online; opens Friends. */
    private void footer(Kit k, int x, int y, int w, boolean active, boolean rail) {
        Paint.fadeLine(k.ctx, x + 4, y - 7, x + w - 4, Theme.alpha(0xFFFFFFFF, 0.06f));
        String id = "nav:Account";
        int h = rail ? 30 : 38;
        int st = k.state(id, x, y, x + w, y + h, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        if (active) {
            Paint.hgradient(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.lerpColor(Tokens.N200, Tokens.A900, 0.45f), Theme.alpha(Tokens.N200, 0f));
            Paint.slant(k.ctx, x + 3, y + 9, x + 5, y + h - 9, Tokens.A500);
        } else if (hov > 0.01f) {
            Paint.rect(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.N250, 0.7f * hov));
        }
        Minecraft mc = Minecraft.getInstance();
        var session = mc.getUser();
        String user = session == null || session.getName() == null || session.getName().isEmpty() ? "Player" : session.getName();
        java.util.UUID uuid = session == null ? null : session.getProfileId();
        boolean on = FriendsPage.friendsOn();
        var s = SocialClient.state();
        int waiting = on ? s.incoming().size() + s.invites().size() + SocialChat.totalUnread() : 0;
        if (rail) {
            Heads.draw(k.ctx, uuid, user, x + (w - 20) / 2, y + 5, 20, on && s.loaded() ? Tokens.OK : 0);
            if (waiting > 0) Paint.circle(k.ctx, x + w - 5, y + 5, 6, Tokens.A500);
            k.hit(id, x, y, x + w, y + h, () -> host.go(MenuPage.FRIENDS));
            k.tooltip(id, user, "Friends and party", x, y, x + w, y + h);
            rects.put(id, new int[]{x, y, x + w, y + h});
            return;
        }
        Heads.draw(k.ctx, uuid, user, x + 10, y + 9, 20, on && s.loaded() ? Tokens.OK : 0);
        int tx = x + 40, tw = w - 40 - (waiting > 0 ? 18 : 8);
        k.text(host.fit(user, Role.STRONG, tw), tx, y + 9, active ? Tokens.N950 : Theme.lerpColor(Tokens.N900, Tokens.N950, hov), Role.STRONG);
        String line = !on ? net.evadeclient.util.Lang.tr("Friends") + "  ·  Evade " + EvadeClient.VERSION
                : s.loaded() ? net.evadeclient.util.Lang.fmt(s.onlineFriends() == 1 ? "{0} friend online" : "{0} friends online", s.onlineFriends()) : "Connecting…";
        k.text(host.fit(line, Role.SMALL, tw), tx, y + 22, Tokens.N700, Role.SMALL);
        if (waiting > 0) Paint.circle(k.ctx, x + w - 12, y + h / 2f, 6, Tokens.A500);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, () -> host.go(MenuPage.FRIENDS));
        k.tooltip(id, waiting > 0 ? net.evadeclient.util.Lang.fmt(waiting == 1 ? "{0} thing waits in Friends" : "{0} things wait in Friends", waiting) : "Friends and party",
                "Evade " + EvadeClient.VERSION, x, y, x + w, y + h);
        rects.put(id, new int[]{x, y, x + w, y + h});
    }

    /** Test hook: where a sidebar control was drawn last frame (design px), or null. */
    public int[] rectForTest(String id) { return rects.get(id); }
}
