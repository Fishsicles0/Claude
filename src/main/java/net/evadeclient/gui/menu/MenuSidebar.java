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
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The menu's sidebar: the Evade lockup, the six main places (Mods, HUD Editor, Wardrobe, Loadout Profiles, Waypoints,
 * Performance &amp; Settings) with one gliding highlight, the smaller screens the menu opens under Tools, and your
 * account chip at the bottom, which opens Friends and carries a small accent dot when something waits there.
 */
public final class MenuSidebar {
    /** A place in the sidebar: a page of the menu ({@code page}) or a screen it opens ({@code action}). */
    private record Nav(String id, String label, String icon, MenuPage page, Runnable action) {}

    private final MenuHost host;
    private final List<Nav> main, tools;
    private final Map<String, int[]> rects = new HashMap<>();

    static final int TOP = 56, HEADER = 20, TOOL_H = 24;

    public MenuSidebar(MenuHost host) {
        this.host = host;
        this.main = List.of(
                page("nav:Mods", "Mods", "all", MenuPage.ALL),
                screen("tool:edit", "HUD Editor", "hud", () -> ((net.evadeclient.gui.EvadeMenu) host).editHud()),
                screen("tool:wardrobe", "Wardrobe", "wardrobe", net.evadeclient.cosmetics.WardrobeScreen::openFromCurrent),
                page("nav:Profiles", "Loadout Profiles", "profiles", MenuPage.PROFILES),
                screen("tool:waypoints", "Waypoints", "waypoint", () -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.setScreen(new net.evadeclient.gui.WaypointManagerScreen(mc.screen));
                }),
                page("nav:Settings", "Performance & Settings", "settings", MenuPage.SETTINGS));
        this.tools = List.of(
                screen("tool:keys", "Keybinds", "keyboard", net.evadeclient.gui.KeybindsScreen::openFromCurrent),
                screen("tool:map", "World map", "map", net.evadeclient.gui.WorldMapScreen::openFromMenu),
                screen("tool:play", "Servers", "server", net.evadeclient.module.misc.QuickPlay::open),
                screen("tool:schem", "Schematics", "schematic", net.evadeclient.gui.SchematicBrowserScreen::openFromMenu),
                screen("tool:browse", "Get more mods", "plus", net.evadeclient.gui.ModBrowserScreen::open),
                screen("tool:shots", "Screenshots", "camera", net.evadeclient.gui.ScreenshotGalleryScreen::openFromCurrent));
    }

    private Nav page(String id, String label, String icon, MenuPage p) { return new Nav(id, label, icon, p, () -> host.go(p)); }

    private static Nav screen(String id, String label, String icon, Runnable open) { return new Nav(id, label, icon, null, open); }

    /** Whether {@code n} is where the menu is now: Mods covers every module list. */
    private boolean current(Nav n) {
        MenuPage p = host.page();
        return n.page != null && (n.page == MenuPage.ALL ? p.isList() : n.page == p && host.selected() == null);
    }

    public void wheel(double amount) { /* the sidebar fits at the design size */ }

    public void render(Kit k, int wx, int wy, int sw, int wh, boolean rail) {
        if (rail) { rail(k, wx, wy, sw, wh); return; }
        int x = wx + 12, w = sw - 24;
        net.evadeclient.util.Logo.lockup(k.ctx, wx + 20, wy + 20, 22);

        // On a module's page the list it came from stays marked, fainter: you always see where you are.
        boolean deep = host.selected() != null, any = false;
        float base = Theme.fade;
        if (deep) Theme.fade = base * 0.7f;
        try { Sidebar.highlight(k, "nav", x, w); } finally { Theme.fade = base; }
        int y = wy + TOP;
        for (Nav n : main) {
            boolean sel = current(n);
            any |= sel;
            Sidebar.item(k, "nav", n.id, x, y, w, n.icon, n.label, null, sel, false, n.action);
            if (n.page == null && k.speaking(n.id)) k.describe(n.id, n.label + ", opens a screen");
            rect(n.id, x, y, x + w, y + Sidebar.ITEM_H);
            y += Sidebar.ITEM_H + 2;
        }
        if (!any) k.remember("nav#selY", null);

        y += 10;
        Sidebar.header(k, "Tools", x + 10, y + 5);
        y += HEADER;
        for (Nav t : tools) {
            tool(k, t, x, y, w);
            y += TOOL_H;
        }
        footer(k, wx + 10, wy + wh - 44, sw - 20, host.page() == MenuPage.FRIENDS && !deep, false);
    }

    /** One tool: quieter and a little shorter than a main item, on the same icon column. */
    private void tool(Kit k, Nav t, int x, int y, int w) {
        int h = TOOL_H - 1;
        int st = k.state(t.id, x, y, x + w, y + h, true);
        float hov = k.anim(t.id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        if (hov > 0.01f) Paint.rect(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.N250, 0.75f * hov));
        Icons.draw(k.ctx, t.icon, x + 11, y + (h - 14) / 2, 14, Theme.lerpColor(Tokens.N700, Tokens.N950, hov));
        k.textCentredY(host.fit(t.label, Role.LABEL, w - 40), x + 34, y + h / 2f, Theme.lerpColor(Tokens.N700, Tokens.N950, hov), Role.LABEL);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(t.id, x, y, x + w, y + h, t.action);
        if (k.speaking(t.id)) k.describe(t.id, t.label + ", opens a screen");
        rect(t.id, x, y, x + w, y + h);
    }

    /**
     * The compact layout's icon rail (small windows): the Evade mark, the same places and tools as icon buttons, and
     * your head at the bottom. Names show as tooltips.
     */
    private void rail(Kit k, int wx, int wy, int sw, int wh) {
        net.evadeclient.util.Logo.mark(k.ctx, wx + (sw - 20) / 2, wy + 12, 20);
        boolean deep = host.selected() != null;
        int y = wy + 40, x = wx + 6, w = sw - 12;
        for (Nav n : main) {
            railButton(k, n.id, x, y, w, 25, n.icon, n.label, current(n) ? (deep ? 0.7f : 1f) : 0f, n.action);
            y += 26;
        }
        Paint.fadeLine(k.ctx, x + 4, y + 3, x + w - 4, Theme.alpha(Tokens.LINE, 0.07f));
        y += 8;
        for (Nav t : tools) {
            railButton(k, t.id, x, y, w, 21, t.icon, t.label, 0f, t.action);
            y += 22;
        }
        footer(k, wx + 6, wy + wh - 36, sw - 12, host.page() == MenuPage.FRIENDS && !deep, true);
    }

    private void railButton(Kit k, String id, int x, int y, int w, int h, String icon, String label, float sel, Runnable action) {
        int st = k.state(id, x, y, x + w, y + h, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f), on = k.anim(id + "#s", sel);
        if (on > 0.01f) {
            Paint.rect(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.N250, on));
            Paint.ring(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.LINE, 0.09f * on), 1);
        } else if (hov > 0.01f) {
            Paint.rect(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.N250, 0.75f * hov));
        }
        int is = Math.min(16, h - 6);
        Icons.draw(k.ctx, icon, x + (w - is) / 2, y + (h - is) / 2, is, Theme.lerpColor(Tokens.N700, Tokens.N950, Math.max(on, hov)));
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, action);
        k.tooltip(id, label, null, x, y, x + w, y + h);
        rect(id, x, y, x + w, y + h);
    }

    /** Remember where a control is, reusing its array (this runs every frame). */
    private void rect(String id, int x1, int y1, int x2, int y2) {
        int[] r = rects.computeIfAbsent(id, i -> new int[4]);
        r[0] = x1; r[1] = y1; r[2] = x2; r[3] = y2;
    }

    /** Your account chip: head, name and how many friends are online; opens Friends. */
    private void footer(Kit k, int x, int y, int w, boolean active, boolean rail) {
        Paint.fadeLine(k.ctx, x + 4, y - 7, x + w - 4, Theme.alpha(Tokens.LINE, 0.06f));
        String id = "nav:Account";
        int h = rail ? 30 : 38;
        int st = k.state(id, x, y, x + w, y + h, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        if (active) {
            Paint.rect(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Tokens.N250);
            Paint.ring(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.LINE, 0.09f), 1);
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
            rect(id, x, y, x + w, y + h);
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
        rect(id, x, y, x + w, y + h);
    }

    /** Test hook: where a sidebar control was drawn last frame (design px), or null. */
    public int[] rectForTest(String id) { return rects.get(id); }
}
