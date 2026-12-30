package net.evadeclient.gui.menu;

import net.evadeclient.util.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.config.MenuState;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Dropdown;
import net.evadeclient.gui.kit.EmptyState;
import net.evadeclient.gui.kit.KeyChip;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.ListRow;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.SearchField;
import net.evadeclient.gui.kit.Tabs;
import net.evadeclient.gui.kit.Toggle;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A module list page (every mod, one category, favourites, search results). Header: the search field (Ctrl+F; typing
 * anywhere starts a search) and the profile picker, then the category tabs with the filter (All, On, Off, Favourites,
 * Recently changed), the sort and the view switch. The All tab is grouped by category under sticky section headers,
 * with your favourites first.
 *
 * <p>Cards (default): two columns, each card with the mod's icon, name, description, gear and switch. List: one
 * column of the same rows. Compact: two columns of slim rows. Click toggles a mod, right-click (or the gear) opens
 * its settings; arrow keys move the keyboard focus through the list. A switched-on mod shows it on its switch and its
 * icon, and nowhere else.
 */
public final class ModsPage {
    private static final int K_HEADER = 0, K_MOD = 1, K_SET = 2;

    private record Item(int kind, Module mod, String title, String count, int x, int y, int w, int h, Setting<?> setting) {
        Item(int kind, Module mod, String title, String count, int x, int y, int w, int h) { this(kind, mod, title, count, x, y, w, h, null); }
        /** The kit id of the row (its focus id). */
        String rowId() { return kind == K_SET ? "sr:" + mod.getName() + "/" + setting.getName() : "row:" + mod.getName(); }
    }
    /** Search results: at most this many settings are listed. */
    public static final int MAX_SETTING_HITS = 8;
    /** Each section header's modules, so the header can say how many are on right now ("3/12 on"). */
    private final Map<String, List<Module>> sectionMods = new java.util.HashMap<>();

    private final MenuHost host;
    private final List<Item> items = new ArrayList<>();
    private int contentH;
    private final Map<String, int[]> rects = new HashMap<>();
    /** A card's wrapped description, kept until the card's width, the text or the size it is drawn at changes. */
    private record Wrap(int w, int q, String text, List<String> lines) {}
    private final Map<Module, Wrap> wraps = new HashMap<>();

    /** Secondary text: n700, or #404040 on the Classic theme's light panels (n700 is too faint there). */
    private static int muted() { return Theme.square ? 0xFF404040 : Tokens.N700; }
    private Module pendingFocus;
    private boolean pendingVisible;

    static final int HEADER_H = 24, CARD_H = 60, CARD_GAP = 8, COMPACT_H = 24, COMPACT_GAP = 4, ROW_GAP = 6, ROW_H = 40;

    public ModsPage(MenuHost host) { this.host = host; }

    private static ClientSettings cs() { return EvadeClient.modules.get(ClientSettings.class); }

    private static String style() { return cs().guiStyle.get(); }

    // ------------------------------------------------------------------ layout

    /** What the layout was last built for (see {@link #signature}). */
    private long laidOut;
    private String laidOutSearch;

    /** The number of columns the view has at width {@code w}. */
    private static int columns(int w) {
        String st = style();
        return st.equals("Cards") ? (w >= 480 ? 2 : 1) : st.equals("Compact") ? (w >= 380 ? 2 : 1) : 1;
    }

    /** Everything the layout depends on besides the search text, mixed into one number (it runs every frame). */
    private long signature(int x, int y0, int w) {
        long h = host.page().ordinal();
        h = h * 31 + host.filter().hashCode();
        h = h * 31 + style().hashCode();
        h = h * 31 + (host.sortAz() ? 1 : 0) + (host.compactLayout() ? 2 : 0) + (host.kit().smooth ? 4 : 0);
        h = ((h * 31 + x) * 31 + y0) * 31 + w;
        h = h * 31 + MenuState.pinVersion();
        if (host.filter().equals("On") || host.filter().equals("Off")) {
            List<Module> all = EvadeClient.modules.all();
            for (int i = 0; i < all.size(); i++) h = h * 31 + (all.get(i).isEnabled() ? 1 : 0);
        }
        return h;
    }

    /** Lay the list out: sections (favourites first, then categories in their curated order) and the rows or cards. */
    private void layout(int x, int y0, int w) {
        long sig = signature(x, y0, w);
        String search = host.search();
        if (sig == laidOut && search.equals(laidOutSearch)) return;
        laidOut = sig;
        laidOutSearch = search;
        items.clear();
        List<Module> mods = host.visibleModules();
        MenuPage p = host.page();
        boolean searching = !search.isBlank();
        boolean grouped = p == MenuPage.ALL && !host.filter().equals(RECENT);
        Map<String, List<Module>> sections = new LinkedHashMap<>();
        List<MenuSearch.SettingHit> setHits = List.of();
        boolean settingsFirst = false;
        if (searching) {
            // Search results: the best mods first (ranked, one list), and the settings that match as their own rows.
            boolean changedView = MenuSearch.changedQuery(search);
            setHits = new ArrayList<>(MenuSearch.settings(search, changedView ? 400 : MAX_SETTING_HITS));
            if (host.filtered()) setHits.removeIf(hh -> hh.mod().getCategory() != Category.CLIENT && !mods.contains(hh.mod()) && !passes(hh.mod()));
            if (!mods.isEmpty()) sections.put(MenuSearch.fuzzy(search) ? "Close matches" : changedView ? "Mods with changes" : "Mods", mods);
            settingsFirst = !setHits.isEmpty() && (mods.isEmpty() || setHits.get(0).score() > MenuSearch.topModuleScore(mods, search) * 3 / 2);
        } else if (grouped) {
            List<Module> favourites = new ArrayList<>(), rest = new ArrayList<>();
            for (Module m : mods) (MenuState.isPinned(m) ? favourites : rest).add(m);
            if (!favourites.isEmpty()) sections.put(FAVOURITES, favourites);
            for (Module m : rest) sections.computeIfAbsent(m.getCategory().displayName, c -> new ArrayList<>()).add(m);
        } else {
            sections.put("", mods);
        }
        boolean cards = style().equals("Cards"), compact = style().equals("Compact");
        int cols = columns(w);
        int gap = cards ? CARD_GAP : compact ? COMPACT_GAP : ROW_GAP;
        int h = cards ? CARD_H : compact ? COMPACT_H : ROW_H;
        int cw = (w - gap * (cols - 1)) / cols;
        int y = y0;
        boolean first = true;
        sectionMods.clear();
        sectionMods.putAll(sections);
        int setH = compact ? COMPACT_H + 6 : ROW_H;
        if (settingsFirst) { y = settingSection(setHits, x, y, w, setH); first = false; }
        for (var e : sections.entrySet()) {
            if (!e.getKey().isEmpty()) {
                if (!first) y += 10;
                items.add(new Item(K_HEADER, null, e.getKey(), String.valueOf(e.getValue().size()), x, y, w, HEADER_H - 2));
                y += HEADER_H - 2;
            }
            first = false;
            List<Module> list = e.getValue();
            for (int i = 0; i < list.size(); i++) {
                int col = i % cols;
                if (col == 0 && i > 0) y += h + gap;
                items.add(new Item(K_MOD, list.get(i), null, null, x + col * (cw + gap), y, cw, h));
            }
            if (!list.isEmpty()) y += h + gap;
        }
        if (!settingsFirst && !setHits.isEmpty()) { if (!first) y += 10; y = settingSection(setHits, x, y, w, setH); }
        contentH = y - y0;
    }

    /** The settings results: a header, then one row per setting. Returns the y below them. */
    private int settingSection(List<MenuSearch.SettingHit> hits, int x, int y, int w, int rh) {
        items.add(new Item(K_HEADER, null, MenuSearch.changedQuery(host.search()) ? "Changed settings" : "Settings", String.valueOf(hits.size()), x, y, w, HEADER_H - 2));
        y += HEADER_H - 2;
        for (MenuSearch.SettingHit hh : hits) {
            items.add(new Item(K_SET, hh.mod(), null, null, x, y, w, rh, hh.setting()));
            y += rh + ROW_GAP;
        }
        return y + 10 - ROW_GAP;
    }

    // ------------------------------------------------------------------ render

    public void render(Kit k) {
        int cx = host.cx(), cw = host.cw(), top = host.top(), cy = host.cy(), ch = host.ch();
        MenuScroll scroll = host.scroll();
        layout(cx, cy, cw);
        if (pendingFocus != null) {
            for (Item it : items) if (it.kind == K_MOD && it.mod == pendingFocus) {
                scroll.clamp(contentH, ch);
                // Back to where the list was; if the row isn't in view there, centre it.
                double to = pendingScroll;
                if (to < 0 || it.y - cy < to || it.y - cy + it.h > to + ch) to = it.y - cy - ch / 2.0 + it.h / 2.0;
                scroll.jump(to);
                k.focus("row:" + it.mod.getName(), pendingVisible);
            }
            pendingFocus = null;
        }
        scroll.clamp(contentH, ch);

        // The list first (clipped), so the header's controls register on top of rows scrolled under them.
        int si = scroll.px();
        String st = style();
        boolean cards = st.equals("Cards"), slim = st.equals("Compact");
        k.ctx.enableScissor(cx - 12, cy, cx + cw + 12, cy + ch);
        scroll.push(k.ctx);
        Item sticky = null;
        try {
            for (Item it : items) {
                int y = it.y - si;
                if (it.kind == K_HEADER && it.y - si <= cy) sticky = it;
                if (y + it.h < cy || y > cy + ch) continue;
                if (it.kind == K_HEADER) header(k, it.title, it.count, it.x, y);
                else if (it.kind == K_SET) settingRow(k, it.mod, it.setting, it.x, y, it.w, it.h);
                else if (cards) card(k, it.mod, it.x, y, it.w, it.h);
                else if (slim) compact(k, it.mod, it.x, y, it.w, it.h);
                else row(k, it.mod, it.x, y, it.w, it.h);
            }
        } finally {
            scroll.pop(k.ctx);
            k.ctx.disableScissor();
        }
        // Sticky section header: the current section's header stays at the top, pushed up by the next one.
        if (sticky != null && si > 0) {
            int sy = cy;
            for (Item it : items) if (it.kind == K_HEADER && it != sticky && it.y - si > cy && it.y - si < cy + HEADER_H) sy = it.y - si - HEADER_H;
            k.ctx.enableScissor(cx - 12, cy, cx + cw + 12, cy + ch);
            Paint.vgradient(k.ctx, cx - 12, sy, cx + cw + 12, sy + HEADER_H + 4, 0, Theme.alpha(Tokens.N100, 0.98f), Theme.alpha(Tokens.N100, 0f));
            header(k, sticky.title, sticky.count, cx, sy);
            k.ctx.disableScissor();
        }
        if (items.isEmpty()) empty(k, cx + cw / 2, cy + 30);
        scroll.chrome(k, "listbar", cx - 12, cy, cx + cw, cy + ch);
        // Clicks above and below the list never reach rows scrolled under the header or past the bottom.
        k.barrier("list#top", cx - 12, top, cx + cw + 20, cy, null);
        k.barrier("list#bottom", cx - 12, cy + ch, cx + cw + 20, cy + ch + 40, null);

        headerBar(k, cx, cw, top, cy);
    }

    /** The category tabs, left to right. */
    private static final MenuPage[] TABS = {MenuPage.ALL, MenuPage.PVP, MenuPage.HUD, MenuPage.VISUALS, MenuPage.MODS, MenuPage.SERVER, MenuPage.MISC};
    private static final List<String> TAB_LABELS = java.util.Arrays.stream(TABS).map(t -> t.label).toList();
    private static final List<String> SORTS = List.of("Featured", "A–Z"), VIEWS = List.of("Cards", "List", "Compact");
    private static final List<String> VIEW_ICONS = List.of("hub:grid", "hub:lines", "hub:table");
    private static final String MANAGE = "Manage profiles…";
    private static final int PROFILE_W = 150, FILTER_W = 128, SORT_W = 96, VIEW_W = 24;

    private void headerBar(Kit k, int cx, int cw, int top, int cy) {
        // Row 1: search, and the profile in use.
        int right = host.headerRight(), y = top + 4;
        profilePicker(k, right - PROFILE_W, y);
        int sw = Math.min(400, right - PROFILE_W - 12 - cx);
        SearchField.draw(k, net.evadeclient.gui.EvadeMenu.SEARCH, cx, y, sw, "Search mods and settings", "Ctrl F", true);
        rect("search", cx, y, cx + sw, y + SearchField.H);

        // Row 2: the categories, then the filter, the sort and the view.
        int fy = top + 40, x = cx + cw;
        x -= VIEWS.size() * VIEW_W + 4;
        viewSwitch(k, x, fy);
        if (!host.compactLayout()) {
            x -= SORT_W + 8;
            Dropdown.draw(k, "sort", x, fy, SORT_W, SORTS, host.sortAz() ? "A–Z" : "Featured", !host.filter().equals(RECENT), o -> host.sortAz(o.equals("A–Z")));
            k.tooltip("sort", "Sort", "Featured keeps Evade’s order; A–Z sorts by name", x, fy, x + SORT_W, fy + Dropdown.H);
        }
        x -= FILTER_W + 8;
        Dropdown.draw(k, "filter", x, fy, FILTER_W, FILTERS, host.filter(), true, host::filter);
        rect("filter", x, fy, x + FILTER_W, fy + Dropdown.H);
        boolean searching = !host.search().isBlank();
        MenuPage p = searching || host.page() == MenuPage.PINNED ? MenuPage.ALL : host.page();
        Tabs.draw(k, "cat", cx, fy, x - 16 - cx, TAB_LABELS, p.label, o -> { for (MenuPage t : TABS) if (t.label.equals(o)) host.go(t); });
        for (int i = 0; i < TABS.length; i++) {
            Kit.Hit h = k.hitForTest("cat#" + i);
            if (h != null) rect("nav:" + TABS[i].label, h.x1(), h.y1(), h.x2(), h.y2()); else rects.remove("nav:" + TABS[i].label);
        }
        Paint.fadeLine(k.ctx, cx - 8, cy - 7, cx + cw + 8, Theme.alpha(Tokens.LINE, 0.06f));
    }

    private List<String> profileOptions = List.of();
    private long profilesReadAt = Long.MIN_VALUE;

    /** The profile in use, with every other profile one click away and the Loadout Profiles page at the end. */
    private void profilePicker(Kit k, int x, int y) {
        var profiles = EvadeClient.profiles;
        String active = profiles.active();
        if (k.now - profilesReadAt > 1000 || profileOptions.isEmpty() || !profileOptions.contains(active)) {
            profilesReadAt = k.now;
            profileOptions = new ArrayList<>(profiles.list());
            if (!profileOptions.contains(active)) profileOptions.add(0, active);
            profileOptions.add(MANAGE);
        }
        Dropdown.draw(k, "profile", x, y, PROFILE_W, profileOptions, active, true, o -> {
            if (o.equals(MANAGE)) { host.go(MenuPage.PROFILES); return; }
            if (o.equals(profiles.active())) return;
            EvadeClient.config.save();
            boolean ok = profiles.switchTo(o);
            Notifications.push("Profile", ok ? net.evadeclient.util.Lang.fmt("Switched to {0}", o) : net.evadeclient.util.Lang.fmt("Couldn’t open {0}", o), ok);
        });
        k.tooltip("profile", "Loadout profile", "Your mods, settings and HUD layout, saved together", x, y, x + PROFILE_W, y + Dropdown.H);
    }

    /** Cards, list or compact, as three icons in a sunken track with a gliding neutral thumb. */
    private void viewSwitch(Kit k, int x, int y) {
        int w = VIEWS.size() * VIEW_W + 4, h = Dropdown.H, sel = Math.max(0, VIEWS.indexOf(style()));
        Paint.sunken(k.ctx, x, y, x + w, y + h, Tokens.R_SM);
        float tx = Theme.snap(k.ctx, k.anim("view#x", x + 2 + sel * VIEW_W, net.evadeclient.gui.Motion.SMOOTH));
        Paint.rect(k.ctx, tx, y + 2, tx + VIEW_W, y + h - 2, Tokens.R_XS + 1, Tokens.N350);
        for (int i = 0; i < VIEWS.size(); i++) {
            String v = VIEWS.get(i), id = "view:" + v;
            int vx = x + 2 + i * VIEW_W;
            int st = k.state(id, vx, y, vx + VIEW_W, y + h, true);
            float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
            Icons.draw(k.ctx, VIEW_ICONS.get(i), vx + (VIEW_W - 12) / 2, y + (h - 12) / 2, 12, i == sel ? Tokens.N950 : Theme.lerpColor(Tokens.N700, Tokens.N900, hov));
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, vx, y + 1, vx + VIEW_W, y + h - 1, Tokens.R_XS + 1, Tokens.FOCUS_RING);
            k.hit(id, vx, y, vx + VIEW_W, y + h, () -> { cs().guiStyle.set(v); EvadeClient.config.save(); });
            if (k.speaking(id)) k.describe(id, v + " view" + (i == sel ? ", selected" : ""));
            k.tooltip(id, v, null, vx, y, vx + VIEW_W, y + h);
            rect(id, vx, y, vx + VIEW_W, y + h);
        }
    }

    /** Remember where a control is, reusing its array (this runs every frame). */
    private void rect(String id, int x1, int y1, int x2, int y2) {
        int[] r = rects.computeIfAbsent(id, i -> new int[4]);
        r[0] = x1; r[1] = y1; r[2] = x2; r[3] = y2;
    }

    private void header(Kit k, String title, String count, int x, int y) {
        int ty = y + 8;
        List<Module> in = sectionMods.get(title);
        if (in != null && !in.isEmpty()) {
            int on = 0;
            for (Module m : in) if (m.isEnabled()) on++;
            count = onCount(on, in.size());
        }
        Role cr = host.compactLayout() ? Role.LABEL : Role.CAPS;
        float track = host.compactLayout() ? 0.4f : 0.9f;
        UiFont.caps(k.ctx, k.tr, title, x, ty, muted(), cr, track, k.smooth);
        int w = UiFont.capsWidth(k.tr, title, cr, track, k.smooth);
        // The count as a quiet chip after the title: how many of this group are switched on.
        if (Theme.square) { k.text(count, x + w + 7, ty, 0xFF404040, Role.SMALL); return; }
        int cw = k.width(count, Role.TINY) + 10, cx = x + w + 8, cy = ty + 4;
        Paint.rect(k.ctx, cx, cy - 7, cx + cw, cy + 7, Tokens.R_XS, Tokens.N250);
        k.textCentredY(count, cx + 5, cy, Tokens.N700, Role.TINY);
    }

    private final Map<Integer, String> onTexts = new HashMap<>();

    /** "3/12 on", built once per pair of numbers. */
    private String onCount(int on, int of) {
        return onTexts.computeIfAbsent(on * 1000 + of, x -> on + "/" + of + " " + net.evadeclient.util.Lang.trKey("on (count)", "on"));
    }

    private void empty(Kit k, int cx, int y) {
        String q = host.search().trim();
        String title, line;
        if (MenuSearch.changedQuery(q)) { title = "Nothing changed yet"; line = "Every setting is at Evade’s default."; }
        else if (!q.isEmpty()) { title = "No mods or settings match “" + q + "”"; line = host.filtered() ? "The filter hides some mods: try All." : "Try fewer words, or type @changed to see what you’ve changed."; }
        else if (host.filter().equals("On")) { title = "Nothing switched on here"; line = "Switch the filter back to All to see every mod."; }
        else if (host.filter().equals("Off")) { title = "Everything here is switched on"; line = "Switch the filter back to All to see every mod."; }
        else if (host.filter().equals(FAVOURITES) || host.page() == MenuPage.PINNED) { title = "No favourites yet"; line = "Click the star next to a mod’s name to keep it at the top."; }
        else if (host.filter().equals(RECENT)) { title = "Nothing changed lately"; line = "Mods you switch or adjust show up here, newest first."; }
        else { title = "Nothing here yet"; line = null; }
        EmptyState.draw(k, "empty", cx, y, q.isEmpty() ? "star" : "search", host.fit(title, Role.TITLE, host.cw() - 40), line,
                host.filtered() ? "Show all" : null, () -> host.filter("All"));
    }

    // ------------------------------------------------------------------ pieces

    /** The list filters, left to right. */
    static final List<String> FILTERS = List.of("All", "On", "Off", "Favourites", "Recently changed");
    public static final String FAVOURITES = "Favourites", RECENT = "Recently changed";

    /** Whether {@code mod} passes the current filter (search hits on settings follow it too). */
    private boolean passes(Module mod) {
        return switch (host.filter()) {
            case "On" -> mod.isEnabled();
            case "Off" -> !mod.isEnabled();
            case FAVOURITES -> MenuState.isPinned(mod);
            case RECENT -> host.recent().contains(mod);
            default -> true;
        };
    }

    private static String blurb(Module mod) {
        if (net.evadeclient.util.ServerRules.isDisabled(mod)) return "Disabled by this server";
        String addon = net.evadeclient.addon.EvadeAddons.ownerName(mod);
        return addon == null ? mod.getDescription() : net.evadeclient.util.Lang.tr("Addon") + ": " + addon + "  ·  " + net.evadeclient.util.Lang.tr(mod.getDescription());
    }

    private static boolean blocked(Module mod) { return net.evadeclient.util.ServerRules.isDisabled(mod); }

    /** The row/card body's click: left toggles, right opens the settings. */
    private Kit.ClickAction bodyClick(Module mod) {
        return (b, mx, my) -> {
            if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) toggle(mod);
            else if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) host.openModule(mod);
        };
    }

    private void toggle(Module mod) {
        mod.toggle();
        MenuState.markSeen(mod);
    }

    /** The favourite star after the name (gold when it is one, faint while the row is hovered). */
    private void star(Kit k, Module mod, int x, float cy, float hov) {
        if (MenuState.isNew(mod)) {
            // Added by an update and not looked at yet: a New badge until its page is opened or it is switched.
            int bw = Badge.draw(k, x, Math.round(cy - Badge.H / 2f), "New", Badge.Tone.ACCENT);
            x += bw + 6;
        }
        boolean pinned = MenuState.isPinned(mod);
        if (!pinned && hov < 0.02f) return;
        String id = "star:" + mod.getName();
        boolean over = k.hovered(id);
        int col = pinned ? Tokens.WARN : over ? Tokens.N900 : Theme.alpha(Tokens.N600, hov);
        Icons.draw(k.ctx, "star", x, Math.round(cy - 5), 10, col);
        k.hit(id, x - 2, Math.round(cy - 7), x + 12, Math.round(cy + 7), (b, mx, my) -> {
            if (b != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return;
            boolean on = MenuState.togglePin(mod);
            Notifications.push(mod.getName(), on ? "Added to favourites" : "Removed from favourites", on);
        }, false);
        k.tooltip(id, pinned ? "Remove from favourites" : "Add to favourites", null, x - 2, Math.round(cy - 7), x + 12, Math.round(cy + 7));
    }

    /** The icon tile: the mod's glyph on a raised square, in the accent while the mod is on. */
    private static void tile(Kit k, Module mod, int x, float cy, int size, float hov) {
        float t = k.anim("tile:" + mod.getName(), mod.isEnabled() ? 1f : 0f);
        Paint.rect(k.ctx, x, cy - size / 2f, x + size, cy + size / 2f, Tokens.R_SM, Theme.lerpColor(Tokens.N250, Tokens.N300, hov));
        int is = Math.round(size * 0.56f / 2f) * 2;
        ModuleIcons.draw(k.ctx, mod, x + (size - is) / 2, Math.round(cy - is / 2f), is, Theme.lerpColor(Theme.lerpColor(Tokens.N700, Tokens.N900, hov), Tokens.A400, t));
    }

    /** Key chip, gear and switch, right to left from {@code right}; returns the x left of them. */
    private int trailing(Kit k, Module mod, int right, float cy, boolean gear, boolean chip) {
        String n = mod.getName();
        right -= Toggle.MD_W;
        Toggle.draw(k, "tg:" + n, right, Math.round(cy - Toggle.MD_H / 2f), false, mod.isEnabled(), true, () -> toggle(mod));
        right -= Tokens.S3;
        right -= 22;
        if (gear) {
            Button.icon(k, "gear:" + n, right, Math.round(cy - 11), 22, "settings", "Settings and keybind", true, () -> host.openModule(mod));
        } else { // at rest on every row, on or off: one gear rule in every view (CRITIQUE6)
            Icons.draw(k.ctx, "settings", right + 5, Math.round(cy - 6), 12, Tokens.N600);
            k.hit("gear:" + n, right, Math.round(cy - 11), right + 22, Math.round(cy + 11), () -> host.openModule(mod));
        }
        right -= Tokens.S2;
        if (chip && mod.getKey() != Keys.NONE) {
            String key = KeyChip.label(net.evadeclient.util.Keybinds.comboName(mod.getKey(), mod.getBindMods()));
            int w = KeyChip.width(k, KeyChip.Mode.BOUND, key);
            right -= w;
            KeyChip.draw(k, "kc:" + n, right, Math.round(cy - KeyChip.H / 2f), KeyChip.Mode.BOUND, key,
                    mod.isHoldBind() ? "Hold to use · click to change" : "Toggle key · click to change", () -> host.openModule(mod));
            right -= Tokens.S3;
        }
        return right;
    }

    /** The name role: STRONG, one step up in the compact layout (small windows). */
    private Role nameRole() { return host.compactLayout() ? Role.TITLE : Role.STRONG; }

    /**
     * A name, with the words the search found in it drawn in the accent (as search results everywhere do), so you see
     * why a result is there. Without a search, or on the Classic theme, simply the name.
     */
    private void named(Kit k, String name, int x, float cy, int colour, Role r) {
        String q = host.search();
        if (q.isBlank() || Theme.square) { k.textCentredY(name, x, cy, colour, r); return; }
        List<int[]> spans = MenuSearch.spans(name, q);
        if (spans.isEmpty()) { k.textCentredY(name, x, cy, colour, r); return; }
        int at = 0;
        for (int[] sp : spans) {
            int a = Math.min(sp[0], name.length()), b = Math.min(sp[1], name.length());
            if (a > at) k.textCentredY(name.substring(at, a), x + k.width(name.substring(0, at), r), cy, colour, r);
            if (b > a) k.textCentredY(name.substring(a, b), x + k.width(name.substring(0, a), r), cy, Tokens.A400, r);
            at = Math.max(at, b);
        }
        if (at < name.length()) k.textCentredY(name.substring(at), x + k.width(name.substring(0, at), r), cy, colour, r);
    }

    /** Whether keyboard focus is on {@code mod}'s row or one of its controls. */
    private static boolean focusWithin(Kit k, Module mod) {
        String f = k.focused();
        return f != null && f.endsWith(":" + mod.getName()) && (f.startsWith("row:") || f.startsWith("gear:") || f.startsWith("tg:") || f.startsWith("kc:"));
    }

    private void row(Kit k, Module mod, int x, int y, int w, int h) {
        String id = "row:" + mod.getName();
        int st = k.state(id, x, y, x + w, y + h, true);
        boolean inside = k.mx >= x && k.mx < x + w && k.my >= y && k.my < y + h && k.my >= host.cy() && k.my < host.cy() + host.ch();
        float hov = k.anim(id + "#h", inside ? 1f : 0f);
        float press = (st & Kit.PRESSED) != 0 ? 0.5f / Theme.deviceScale(k.ctx) : 0f;
        Paint.surface(k.ctx, x, y + press, x + w, y + h + press, Tokens.R_MD,
                cardLevel(hov), hov, k.mx - x);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_MD, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, bodyClick(mod), true);
        if (k.speaking(id)) k.describe(id, (mod.isEnabled() ? "on" : "off") + (MenuState.isPinned(mod) ? ", favourite" : ""));
        rect(id, x, y, x + w, y + h);
        float cy = y + h / 2f + press;
        int tx = x + Tokens.S5;
        tile(k, mod, tx, cy, 24, hov);
        tx += 24 + 10;
        boolean showGear = hov > 0.02f || focusWithin(k, mod);
        int right = trailing(k, mod, x + w - Tokens.S5, cy, showGear, true);
        Role nr = nameRole();
        String full = blurb(mod);
        boolean desc = !host.compactLayout() && h >= 34;
        String name = host.fit(mod.getName(), nr, right - tx - 22);
        int nw = k.width(name, nr);
        float ny = desc ? cy - 6 : cy;
        named(k, name, tx, ny, Tokens.N950, nr);
        star(k, mod, tx + nw + 6, ny, hov);
        if (desc) {
            String d = host.fit(full, Role.SMALL, right - tx - 8);
            int dx = tx;
            if (blocked(mod)) { Icons.draw(k.ctx, "warn", tx, Math.round(cy + 7 - 5), 10, Tokens.WARN); dx += 13; }
            k.textCentredY(d, dx, cy + 7, blocked(mod) ? Tokens.WARN : muted(), Role.SMALL);
            if (!d.equals(full)) k.tooltip(id, mod.getName(), full, x, y, x + w, y + h);
        } else {
            k.tooltip(id, mod.getName(), full, x, y, x + w, y + h);
        }
    }

    /**
     * A setting found by the search: the mod's icon, the setting's name over where it lives ("Zoom › Adjust"), and on
     * the right its switch (switches work right here) or its value and a chevron. Click to go to it.
     */
    private void settingRow(Kit k, Module mod, Setting<?> st, int x, int y, int w, int h) {
        String key = mod.getName() + "/" + st.getName();
        String id = "sr:" + key;
        int s = k.state(id, x, y, x + w, y + h, true);
        boolean inside = k.mx >= x && k.mx < x + w && k.my >= y && k.my < y + h && k.my >= host.cy() && k.my < host.cy() + host.ch();
        float hov = k.anim(id + "#h", inside ? 1f : 0f);
        float press = (s & Kit.PRESSED) != 0 ? 0.5f / Theme.deviceScale(k.ctx) : 0f;
        Paint.surface(k.ctx, x, y + press, x + w, y + h + press, Tokens.R_MD,
                cardLevel(hov), hov, k.mx - x);
        if ((s & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_MD, Tokens.FOCUS_RING);
        // Click (or right-click) goes to it; middle-click puts a changed setting back to Evade's default, as on its page.
        k.hit(id, x, y, x + w, y + h, (b, mx, my) -> {
            if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE && MenuSearch.changed(st)) { st.reset(); EvadeClient.config.save(); }
            else if (b == 0 || b == 1) host.openSetting(mod, st);
        }, true);
        rect(id, x, y, x + w, y + h);
        float cy = y + h / 2f + press;
        boolean client = mod.getCategory() == Category.CLIENT;
        int tx = x + Tokens.S5;
        if (client) {
            int is = 15;
            ModuleIcons.draw(k.ctx, "settings", tx + (24 - is) / 2, Math.round(cy - is / 2f), is, Theme.lerpColor(Tokens.N700, Tokens.N900, hov));
        } else tile(k, mod, tx, cy, 24, hov);
        tx += 24 + 10;
        // Right: a live switch for on/off settings (dimmed when the switch it depends on is off), else the value.
        int right = x + w - Tokens.S5;
        boolean live = st.isLive();
        if (st instanceof BooleanSetting bs) {
            right -= Toggle.MD_W;
            Toggle.draw(k, "stg:" + key, right, Math.round(cy - Toggle.MD_H / 2f), false, bs.get(), live, () -> { bs.toggle(); EvadeClient.config.save(); });
            right -= 10;
        } else {
            Icons.draw(k.ctx, "chevron_r", right - 8, Math.round(cy - 4), 8, Theme.lerpColor(Tokens.N600, Tokens.N900, hov));
            right -= 16;
            String shown = st.display();
            if (st instanceof net.evadeclient.setting.NumberSetting && st.getName().endsWith("%") && !shown.endsWith("%")) shown += "%";
            String v = st instanceof net.evadeclient.setting.ColorSetting ? null : host.fit(shown, Role.SMALL, 120);
            if (st instanceof net.evadeclient.setting.ColorSetting c) {
                Paint.rect(k.ctx, right - 14, cy - 7, right, cy + 7, Tokens.R_XS, c.get() | 0xFF000000);
                Paint.ring(k.ctx, right - 14, cy - 7, right, cy + 7, Tokens.R_XS, Theme.alpha(Tokens.LINE, 0.18f), 1);
                right -= 14 + 10;
            } else if (v != null && !v.isEmpty()) {
                int vw = k.width(v, Role.SMALL);
                k.textCentredY(v, right - vw, cy, Tokens.N800, Role.SMALL);
                right -= vw + 10;
            }
        }
        Role nr = nameRole();
        String name = host.fit(SettingsPage.sentence(st.getName()), nr, right - tx - 8);
        String where = (client ? "Settings" : mod.getName()) + (st.getGroup() != null ? "  ›  " + SettingsPage.sentence(st.getGroup()) : "");
        boolean two = !host.compactLayout() && h >= 34;
        if (two) {
            named(k, name, tx, cy - 6, Tokens.N950, nr);
            k.textCentredY(host.fit(where, Role.SMALL, right - tx - 8), tx, cy + 7, muted(), Role.SMALL);
        } else {
            named(k, name, tx, cy, Tokens.N950, nr);
        }
        String d = SettingsPage.labelsAsShown(mod, st.getDescription());
        String tip = d != null && !d.isEmpty() ? d : "Click to go to it";
        if (MenuSearch.changed(st)) tip += "  ·  Changed from Evade’s default (middle-click resets it)";
        k.tooltip(id, where, tip, x, y, x + w, y + h);
        // A changed setting carries the same accent dot as on its page.
        if (MenuSearch.changed(st)) Paint.circle(k.ctx, x + 8, cy, 4, Tokens.A500);
    }

    private void compact(Kit k, Module mod, int x, int y, int w, int h) {
        String id = "row:" + mod.getName();
        int st = k.state(id, x, y, x + w, y + h, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        Paint.surface(k.ctx, x, y, x + w, y + h, Tokens.R_SM, cardLevel(hov), hov, k.mx - x);
        float on = k.anim(id + "#on", mod.isEnabled() ? 1f : 0f);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, bodyClick(mod), true);
        if (k.speaking(id)) k.describe(id, (mod.isEnabled() ? "on" : "off") + (MenuState.isPinned(mod) ? ", favourite" : ""));
        rect(id, x, y, x + w, y + h);
        float cy = y + h / 2f;
        ModuleIcons.draw(k.ctx, mod, x + 8, Math.round(cy - 6), 12, Theme.lerpColor(Tokens.N700, Tokens.A400, on));
        int right = x + w - 6;
        right -= Toggle.MD_W;
        Toggle.draw(k, "tg:" + mod.getName(), right, Math.round(cy - Toggle.MD_H / 2f), false, mod.isEnabled(), true, () -> toggle(mod));
        right -= 24;
        // The gear on every row (quiet at rest, a button on hover or focus), as in List and Cards.
        if (hov > 0.02f || focusWithin(k, mod))
            Button.icon(k, "gear:" + mod.getName(), right, Math.round(cy - 10), 20, "settings", "Settings and keybind", true, () -> host.openModule(mod));
        else {
            Icons.draw(k.ctx, "settings", right + 4, Math.round(cy - 6), 12, Tokens.N600);
            k.hit("gear:" + mod.getName(), right, Math.round(cy - 10), right + 20, Math.round(cy + 10), () -> host.openModule(mod));
        }
        String name = host.fit(mod.getName(), Role.STRONG, right - (x + 26) - 18);
        named(k, name, x + 26, cy, blocked(mod) ? Tokens.WARN : Tokens.N950, Role.STRONG);
        star(k, mod, x + 26 + k.width(name, Role.STRONG) + 6, cy, hov);
        k.tooltip(id, mod.getName(), blurb(mod), x, y, x + w, y + h);
    }

    private static final Tokens.Elevation[] CARD_LEVELS = new Tokens.Elevation[17];
    private static Tokens.Elevation cardBase;

    /** The card level at hover {@code hov}: e2, its fill rising from n200 to n250 in 16 steps (kept, not rebuilt). */
    private static Tokens.Elevation cardLevel(float hov) {
        if (cardBase != Tokens.E2) { cardBase = Tokens.E2; java.util.Arrays.fill(CARD_LEVELS, null); }
        int i = Math.max(0, Math.min(16, Math.round(hov * 16)));
        Tokens.Elevation e = CARD_LEVELS[i];
        if (e == null) e = CARD_LEVELS[i] = Tokens.E2.noAmbient().withFill(Theme.lerpColor(Tokens.N200, Tokens.N250, i / 16f));
        return e;
    }

    private void card(Kit k, Module mod, int x, int y, int w, int h) {
        String id = "row:" + mod.getName();
        int st = k.state(id, x, y, x + w, y + h, true);
        boolean inside = k.mx >= x && k.mx < x + w && k.my >= y && k.my < y + h && k.my >= host.cy() && k.my < host.cy() + host.ch();
        float hov = k.anim(id + "#h", inside ? 1f : 0f);
        float press = (st & Kit.PRESSED) != 0 ? 0.5f / Theme.deviceScale(k.ctx) : 0f;
        Paint.surface(k.ctx, x, y + press, x + w, y + h + press, Tokens.R_MD, cardLevel(hov), hov, k.mx - x);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_MD, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, bodyClick(mod), true);
        if (k.speaking(id)) k.describe(id, (mod.isEnabled() ? "on" : "off") + (MenuState.isPinned(mod) ? ", favourite" : ""));
        rect(id, x, y, x + w, y + h);

        float cy = y + h / 2f + press;
        tile(k, mod, x + Tokens.S5, cy, 32, hov);
        int tx = x + Tokens.S5 + 32 + Tokens.S5;
        int right = trailing(k, mod, x + w - Tokens.S5, cy, hov > 0.02f || focusWithin(k, mod), false) - 4;

        String full = blurb(mod);
        List<String> lines = host.compactLayout() ? List.of() : wrapped(k, mod, full, right - tx);
        // The name and its one or two lines of description, centred on the card as one block.
        float ny = lines.isEmpty() ? cy : cy - lines.size() * 11 / 2f - 0.5f;
        String key = mod.getKey() == Keys.NONE ? null : KeyChip.label(net.evadeclient.util.Keybinds.comboName(mod.getKey(), mod.getBindMods()));
        int kw = key == null ? 0 : KeyChip.width(k, KeyChip.Mode.BOUND, key) + 6;
        Role nr = nameRole();
        String name = host.fit(mod.getName(), nr, right - tx - 18 - kw);
        int nw = k.width(name, nr);
        named(k, name, tx, ny, Tokens.N950, nr);
        star(k, mod, tx + nw + 6, ny, hov);
        if (key != null) {
            int kx = tx + nw + 6 + (MenuState.isPinned(mod) || hov > 0.02f ? 16 : 0);
            if (MenuState.isNew(mod)) kx += Badge.width(k, "New") + 6;
            if (kx + kw - 6 <= right)
                KeyChip.draw(k, "kc:" + mod.getName(), kx, Math.round(ny - KeyChip.H / 2f), KeyChip.Mode.BOUND, key,
                        mod.isHoldBind() ? "Hold to use · click to change" : "Toggle key · click to change", () -> host.openModule(mod));
        }
        int ly = Math.round(ny + 8);
        for (int i = 0; i < lines.size(); i++) k.text(lines.get(i), tx, ly + i * 11, blocked(mod) ? Tokens.WARN : muted(), Role.SMALL);
        if (lines.isEmpty() || lines.get(lines.size() - 1).endsWith("…")) k.tooltip(id, mod.getName(), full, x, y, x + w, y + h);
    }

    /** {@code full} on at most two lines {@code w} wide, measured again only when something about it changed. */
    private List<String> wrapped(Kit k, Module mod, String full, int w) {
        int q = UiFont.drawQ(k.ctx);
        Wrap c = wraps.get(mod);
        if (c == null || c.w != w || c.q != q || !c.text.equals(full)) {
            c = new Wrap(w, q, full, k.wrap(full, Role.SMALL, w, 2));
            wraps.put(mod, c);
        }
        return c.lines;
    }

    // ------------------------------------------------------------------ keyboard

    /** Up / Down (and Left / Right in grids) move the keyboard focus through the list, scrolling it into view. */
    /** The item straight below (or above) {@code at}: the nearest row that way, then the nearest column in it. */
    private static int vertical(List<Item> mods, int at, boolean down) {
        Item cur = mods.get(at);
        int best = -1;
        long bestScore = Long.MAX_VALUE;
        for (int i = 0; i < mods.size(); i++) {
            Item it = mods.get(i);
            int dy = it.y - cur.y;
            if (down ? dy <= 0 : dy >= 0) continue;
            long score = (long) Math.abs(dy) * 100000 + Math.abs(it.x - cur.x);
            if (score < bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    public boolean keyNav(int key) {
        Kit k = host.kit();
        String f = k.focused();
        if (f == null) return false;
        if (f.equals(net.evadeclient.gui.EvadeMenu.SEARCH) && key == InputConstants.KEY_DOWN) {
            for (Item it : items) if (it.kind != K_HEADER) {
                k.focus(it.rowId(), true);
                host.scroll().to(it.y - host.cy() - HEADER_H);
                return true;
            }
            return false;
        }
        int colon = f.indexOf(':');
        if (colon < 0) return false;
        String kind = f.substring(0, colon + 1);
        boolean setRow = kind.equals("sr:") || kind.equals("stg:");
        if (!setRow && !kind.equals("row:") && !kind.equals("gear:") && !kind.equals("tg:") && !kind.equals("kc:")) return false;
        String rowId = (setRow ? "sr:" : "row:") + f.substring(colon + 1);
        List<Item> mods = new ArrayList<>();
        int at = -1;
        for (Item it : items) if (it.kind != K_HEADER) { if (it.rowId().equals(rowId)) at = mods.size(); mods.add(it); }
        if (at < 0) return false;
        int cols = columns(host.cw());
        int to = switch (key) {
            case InputConstants.KEY_DOWN, InputConstants.KEY_UP -> vertical(mods, at, key == InputConstants.KEY_DOWN);
            case InputConstants.KEY_RIGHT -> cols > 1 ? at + 1 : -1;
            case InputConstants.KEY_LEFT -> cols > 1 ? at - 1 : -1;
            default -> Integer.MIN_VALUE;
        };
        if (to == Integer.MIN_VALUE) return false;
        if (to < 0 || to >= mods.size()) return true;
        Item it = mods.get(to);
        k.focus(it.rowId(), true);
        MenuScroll s = host.scroll();
        int vy = it.y - host.cy();
        if (vy < s.target + 4) s.to(vy - HEADER_H);
        else if (vy + it.h > s.target + host.ch() - 4) s.to(vy + it.h - host.ch() + 8);
        return true;
    }

    /** Back from a module page: focus its row again (shown when the way back was the keyboard). */
    public void returnFocus(Module mod, boolean visible, double scrollWas) {
        pendingFocus = mod;
        pendingVisible = visible;
        pendingScroll = scrollWas;
    }

    private double pendingScroll = -1;

    /** Test hook: where a control of this page was drawn last frame (design px), or null. */
    public int[] rectForTest(String id) { return rects.get(id); }
}
