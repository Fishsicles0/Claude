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
import net.evadeclient.gui.kit.Segmented;
import net.evadeclient.gui.kit.Surface;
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
import java.util.Locale;
import java.util.Map;

/**
 * A module list page (All mods, a category, Pinned, search results). Header: the page title with its count, the
 * search field (Ctrl+F; typing anywhere starts a search), the sort dropdown, the All / Enabled filter and the view
 * switch (List, Cards, Compact). All mods is grouped by category under sticky section headers, with your pinned
 * mods first.
 *
 * <p>List (default, dense): 32 px rows (Density: Comfortable = 40) with the module's icon tile, its name and a
 * one-line description, and the key chip, gear and switch grouped at the right. Cards: a 3-column grid of cards that
 * tilt toward the cursor. Compact: two columns of slim rows. Click toggles a module, right-click (or the gear) opens
 * its settings; arrow keys move the keyboard focus through the list.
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
    private final Map<String, List<String>> wraps = new HashMap<>();
    private final int[] totals = initTotals();

    private static int[] initTotals() { int[] t = new int[MenuPage.values().length]; java.util.Arrays.fill(t, -1); return t; }
    private final List<int[]> plates = new ArrayList<>();
    private int nameCol = 150;
    /** The name column each row uses: the list's one column (kept per module for rows drawn outside a section). */
    private final Map<Module, Integer> sectionCol = new java.util.HashMap<>();
    /** Cards view: a section with fewer cards than a row (Pinned with one or two) shows as list rows instead. */
    private final java.util.Set<Module> asRow = new java.util.HashSet<>();

    /** Secondary text: n700, or #404040 on the Classic theme's light panels (n700 is too faint there). */
    private static int muted() { return Theme.square ? 0xFF404040 : Tokens.N700; }
    private Module pendingFocus;
    private boolean pendingVisible;

    static final int HEADER_H = 24, CARD_H = 96, CARD_GAP = 8, COMPACT_H = 24, COMPACT_GAP = 4, ROW_GAP = 6, ROW_H = 40;

    public ModsPage(MenuHost host) { this.host = host; }

    private static ClientSettings cs() { return EvadeClient.modules.get(ClientSettings.class); }

    private static String style() { return cs().guiStyle.get(); }

    // ------------------------------------------------------------------ layout

    /** Lay the list out: sections (pinned first, then categories in their curated order) and the rows or cards. */
    private String laidOut;

    private void layout(int x, int y0, int w) {
        // Laid out again only when something it depends on changed (search, filter, sort, view, pins, size).
        int pins = 0, on = 0;
        for (Module m : EvadeClient.modules.all()) { if (MenuState.isPinned(m)) pins = pins * 31 + m.hashCode(); if (host.filtered() && m.isEnabled()) on = on * 31 + m.hashCode(); }
        String sig = host.page() + "|" + host.search() + "|" + host.filter() + "|" + host.sortAz() + "|" + style() + "|" + x + "," + y0 + "," + w
                + "|" + ListRow.height() + "|" + pins + "|" + on + "|" + host.compactLayout() + "|" + host.kit().smooth;
        if (sig.equals(laidOut)) return;
        laidOut = sig;
        items.clear();
        plates.clear();
        sectionCol.clear();
        asRow.clear();
        List<Module> mods = host.visibleModules();
        MenuPage p = host.page();
        boolean searching = !host.search().isBlank();
        boolean grouped = (p == MenuPage.ALL || searching);
        Map<String, List<Module>> sections = new LinkedHashMap<>();
        List<MenuSearch.SettingHit> setHits = List.of();
        boolean settingsFirst = false;
        if (searching) {
            // Search results: the best mods first (ranked, one list), and the settings that match as their own rows.
            boolean changedView = MenuSearch.changedQuery(host.search());
            setHits = new ArrayList<>(MenuSearch.settings(host.search(), changedView ? 400 : MAX_SETTING_HITS));
            if (host.filtered()) setHits.removeIf(hh -> hh.mod().getCategory() != Category.CLIENT && !passes(hh.mod()));
            if (!mods.isEmpty()) sections.put(MenuSearch.fuzzy(host.search()) ? "CLOSE MATCHES" : changedView ? "MODS WITH CHANGES" : "MODS", mods);
            settingsFirst = !setHits.isEmpty() && (mods.isEmpty() || setHits.get(0).score() > MenuSearch.topModuleScore(mods, host.search()) * 3 / 2);
        } else if (grouped) {
            if (!searching) {
                List<Module> pinned = new ArrayList<>();
                for (Module m : mods) if (MenuState.isPinned(m)) pinned.add(m);
                if (!pinned.isEmpty()) { sections.put("★ Pinned", pinned); mods = new ArrayList<>(mods); mods.removeAll(pinned); }
            }
            for (Module m : mods) sections.computeIfAbsent(m.getCategory().displayName.toUpperCase(Locale.ROOT), c -> new ArrayList<>()).add(m);
        } else {
            sections.put("", mods);
        }
        String st = style();
        boolean cards = st.equals("Cards"), compact = st.equals("Compact");
        int cols = cards ? (w >= 600 ? 3 : 2) : compact ? (w >= 380 ? 2 : 1) : 1;
        int gap = cards ? CARD_GAP : compact ? COMPACT_GAP : ROW_GAP;
        int h = cards ? CARD_H : compact ? COMPACT_H : ROW_H; // List: 2.9's two-line row cards
        // The name column: as wide as the longest name shown (plus 24), at most 180, so descriptions start close.
        int longest = 0;
        for (Module m : mods) longest = Math.max(longest, host.kit().width(m.getName(), nameRole()));
        for (List<Module> l : sections.values()) for (Module m : l) longest = Math.max(longest, host.kit().width(m.getName(), nameRole()));
        nameCol = Math.max(90, Math.min(longest + 24, 180));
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
            // One description column for the whole list (CRITIQUE7: per-section columns made the blocks step).
            for (Module m : list) sectionCol.put(m, nameCol);
            if (cards && cols > 1 && list.size() < cols && sections.size() > 1) {
                // Too few for a row of cards: list rows on a plate, like the List view.
                int rh = ROW_H;
                for (Module m : list) { asRow.add(m); items.add(new Item(K_MOD, m, null, null, x, y, w, rh)); y += rh + ROW_GAP; }
                y += gap - ROW_GAP;
                continue;
            }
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

    /** The SETTINGS results: a header, then one row per setting. Returns the y below them. */
    private int settingSection(List<MenuSearch.SettingHit> hits, int x, int y, int w, int rh) {
        items.add(new Item(K_HEADER, null, MenuSearch.changedQuery(host.search()) ? "CHANGED SETTINGS" : "SETTINGS", String.valueOf(hits.size()), x, y, w, HEADER_H - 2));
        y += HEADER_H - 2;
        for (MenuSearch.SettingHit hh : hits) {
            items.add(new Item(K_SET, hh.mod(), null, null, x, y, w, rh, hh.setting()));
            y += rh + ROW_GAP;
        }
        return y + 10 - ROW_GAP;
    }

    // ------------------------------------------------------------------ render

    public void render(Kit k) {
        rects.clear();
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
        boolean mixed = host.page() == MenuPage.ALL || host.page() == MenuPage.PINNED || !host.search().isBlank();
        k.ctx.enableScissor(cx - 12, cy, cx + cw + 12, cy + ch);
        scroll.push(k.ctx);
        Item sticky = null;
        try {
            // List view: one raised plate per section; the rows inside are flat, split by 2 dp gaps.
            for (int[] pl : plates) {
                int y1 = pl[0] - si, y2 = pl[1] - si;
                if (y2 < cy - 8 || y1 > cy + ch + 8) continue;
                Paint.surface(k.ctx, cx, y1, cx + cw, y2, Tokens.R_MD, Tokens.E2.noAmbient(), 0, k.mx - cx);
            }
            for (Item it : items) {
                int y = it.y - si;
                if (it.kind == K_HEADER && it.y - si <= cy) sticky = it;
                if (y + it.h < cy || y > cy + ch) continue;
                if (it.kind == K_HEADER) header(k, it.title, it.count, it.x, y);
                else if (it.kind == K_SET) settingRow(k, it.mod, it.setting, it.x, y, it.w, it.h);
                else if (asRow.contains(it.mod)) row(k, it.mod, it.x, y, it.w, it.h);
                else if (st.equals("Cards")) card(k, it.mod, it.x, y, it.w, it.h, mixed && (host.page() == MenuPage.PINNED || MenuState.isPinned(it.mod) || !host.search().isBlank()));
                else if (st.equals("Compact")) compact(k, it.mod, it.x, y, it.w, it.h);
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

    private void headerBar(Kit k, int cx, int cw, int top, int cy) {
        boolean searching = !host.search().isBlank();
        MenuPage p = host.page();
        String title = searching ? "Search" : p.label;
        k.textCentredY(title, cx, top + 16, Tokens.N950, Role.HEADLINE);
        MenuPage tp = searching ? MenuPage.ALL : p;
        if (totals[tp.ordinal()] < 0 || tp == MenuPage.PINNED) totals[tp.ordinal()] = host.modulesFor(tp, "").size();
        int total = totals[tp.ordinal()];
        int shown = 0;
        for (Item it : items) if (it.kind == K_MOD) shown++;
        String count = searching || host.filtered() ? net.evadeclient.util.Lang.fmt("{0} of {1}", shown, total) : String.valueOf(total);
        int tx = cx + k.width(title, Role.HEADLINE) + 10;
        Badge.draw(k, tx, top + 10, count, Badge.Tone.NEUTRAL);

        int right = host.headerRight();
        int dw = 112;
        Dropdown.draw(k, "sort", right - dw, top + 4, dw, List.of("Featured", "A–Z"), host.sortAz() ? "A–Z" : "Featured", true,
                o -> host.sortAz(o.equals("A–Z")));
        k.tooltip("sort", "Sort", "Featured keeps Evade’s order; A–Z sorts by name", right - dw, top + 4, right, top + 28);
        int sw = Math.min(SearchField.MAX_W - 100, right - dw - 8 - (tx + 60));
        SearchField.draw(k, net.evadeclient.gui.EvadeMenu.SEARCH, right - dw - 8 - sw, top + 4, sw, "Search mods and settings", "Ctrl F", true);
        rects.put("search", new int[]{right - dw - 8 - sw, top + 4, right - dw - 8, top + 28});

        int fy = top + 42;
        Segmented.draw(k, "filter", cx, fy, FILTERS, host.filter(), true, host::filter);
        segRects(k, "filter", cx, fy, FILTERS);
        List<String> styles = List.of("List", "Cards", "Compact");
        int vw = Segmented.width(k, styles), vx = host.cx() + cw - vw;
        Segmented.draw(k, "view", vx, fy, styles, style(), true, o -> { cs().guiStyle.set(o); EvadeClient.config.save(); });
        segRects(k, "view", vx, fy, styles);
        UiFont.caps(k.ctx, k.tr, "View", vx - 8 - UiFont.capsWidth(k.tr, "View", Role.CAPS, 0.9f, k.smooth), fy + 8, Tokens.N600, Role.CAPS, 0.9f, k.smooth);
        Paint.fadeLine(k.ctx, cx - 8, cy - 7, cx + cw + 8, Theme.alpha(0xFFFFFFFF, 0.06f));
    }

    private void segRects(Kit k, String id, int x, int y, List<String> options) {
        int sx = x + 2;
        for (String o : options) {
            int w = k.width(o, Role.LABEL) + 20;
            rects.put(id + ":" + o, new int[]{sx, y, sx + w, y + Segmented.H});
            sx += w;
        }
    }

    private void header(Kit k, String title, String count, int x, int y) {
        int ty = y + 8;
        List<Module> in = sectionMods.get(title);
        if (in != null && !in.isEmpty()) {
            int on = 0;
            for (Module m : in) if (m.isEnabled()) on++;
            count = on + "/" + in.size() + " " + net.evadeclient.util.Lang.trKey("on (count)", "on");
        }
        if (title.startsWith("★")) {
            Icons.draw(k.ctx, "star", x, ty - 1, 9, Tokens.WARN);
            title = title.substring(2).toUpperCase(Locale.ROOT);
            x += 13;
        }
        // Compact layout: LABEL caps with +0.4 tracking (wide tracking at that size reads as gaps).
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

    private void empty(Kit k, int cx, int y) {
        String q = host.search().trim();
        String title, line;
        if (MenuSearch.changedQuery(q)) { title = "Nothing changed yet"; line = "Every setting is at Evade’s default."; }
        else if (!q.isEmpty()) { title = "No mods or settings match “" + q + "”"; line = host.filtered() ? "The filter hides some mods: try All." : "Try fewer words, or type @changed to see what you’ve changed."; }
        else if (host.filter().equals("On")) { title = "Nothing switched on here"; line = "Switch the filter back to All to see every mod."; }
        else if (host.filter().equals("Off")) { title = "Everything here is switched on"; line = "Switch the filter back to All to see every mod."; }
        else if (host.filter().equals("Pinned") || host.page() == MenuPage.PINNED) { title = "Nothing pinned yet"; line = "Click the star next to a mod’s name to pin it."; }
        else { title = "Nothing here yet"; line = null; }
        EmptyState.draw(k, "empty", cx, y, q.isEmpty() ? "star" : "search", host.fit(title, Role.TITLE, host.cw() - 40), line,
                host.filtered() ? "Show all" : null, () -> host.filter("All"));
    }

    // ------------------------------------------------------------------ pieces

    /** The list filters, left to right. */
    static final List<String> FILTERS = List.of("All", "On", "Off", "Pinned");

    /** Whether {@code mod} passes the current filter (search hits on settings follow it too). */
    private boolean passes(Module mod) {
        return switch (host.filter()) {
            case "On" -> mod.isEnabled();
            case "Off" -> !mod.isEnabled();
            case "Pinned" -> MenuState.isPinned(mod);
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

    /** Switch {@code mod}; switching it on "ignites" its row (a slanted light sweep and embers from the switch). */
    private void toggle(Module mod) {
        mod.toggle();
        MenuState.markSeen(mod);
        int[] r = rects.get("row:" + mod.getName());
        if (mod.isEnabled() && r != null) Paint.igniteStart(host.kit(), "ig:" + mod.getName(), r, r[2] - Tokens.S4 - Toggle.MD_W / 2f, (r[1] + r[3]) / 2f);
    }

    /** The pin star after the name (gold when pinned, faint while the row is hovered). */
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
            Notifications.push(mod.getName(), on ? "Pinned" : "Unpinned", on);
        }, false);
        k.tooltip(id, pinned ? "Unpin" : "Pin to the top of All mods", null, x - 2, Math.round(cy - 7), x + 12, Math.round(cy + 7));
    }

    /** The icon tile: the module glyph, accent when on. */
    private static void tile(Kit k, Module mod, int x, float cy, int size, float hov) {
        boolean on = mod.isEnabled();
        float t = k.anim("tile:" + mod.getName(), on ? 1f : 0f);
        if (t > 0.01f) Paint.rect(k.ctx, x, cy - size / 2f, x + size, cy + size / 2f, Tokens.R_XS + 1, Theme.alpha(Tokens.N250, t));
        int is = Math.round(size * 0.62f);
        ModuleIcons.draw(k.ctx, mod, x + (size - is) / 2, Math.round(cy - is / 2f), is, Theme.lerpColor(Theme.lerpColor(Tokens.N700, Tokens.N900, hov), Tokens.A400, t));
    }

    /** Key chip, gear and switch, right to left from {@code right}; returns the x left of them. */
    private int trailing(Kit k, Module mod, int right, float cy, boolean gear) {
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
        if (mod.getKey() != Keys.NONE) {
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
        // 2.9's row card (the owner's pick): each mod on its own card, the name over its description, and a
        // switched-on mod lit red (a red rim, the slanted red edge and a faint red wash).
        String id = "row:" + mod.getName();
        int st = k.state(id, x, y, x + w, y + h, true);
        boolean inside = k.mx >= x && k.mx < x + w && k.my >= y && k.my < y + h && k.my >= host.cy() && k.my < host.cy() + host.ch();
        float hov = k.anim(id + "#h", inside ? 1f : 0f);
        float on = k.anim(id + "#on", mod.isEnabled() ? 1f : 0f);
        float press = (st & Kit.PRESSED) != 0 ? 0.5f / Theme.deviceScale(k.ctx) : 0f;
        Paint.surface(k.ctx, x, y + press, x + w, y + h + press, Tokens.R_MD,
                Tokens.E2.noAmbient().withFill(Theme.lerpColor(Tokens.N150, Tokens.N200, hov)), hov, k.mx - x);
        if (on > 0.01f) {
            Paint.hgradient(k.ctx, x, y + press, x + w, y + h + press, Tokens.R_MD, Theme.alpha(Tokens.A700, 0.18f * on), Theme.alpha(Tokens.A700, 0.04f * on));
            Paint.edgeLight(k.ctx, x + 1, y + 5 + press, y + h - 5 + press, Theme.alpha(Tokens.A500, on));
        }
        Paint.ring(k.ctx, x, y + press, x + w, y + h + press, Tokens.R_MD,
                Theme.lerpColor(Theme.alpha(0xFFFFFFFF, 0.06f + 0.06f * hov), Theme.alpha(Tokens.A500, 0.75f), on), 1);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_MD, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, bodyClick(mod), true);
        if (k.speaking(id)) k.describe(id, (mod.isEnabled() ? "on" : "off") + (MenuState.isPinned(mod) ? ", pinned" : ""));
        rects.put(id, new int[]{x, y, x + w, y + h});
        float cy = y + h / 2f + press;
        int tx = x + Tokens.S5;
        tile(k, mod, tx, cy, 24, hov);
        tx += 24 + 10;
        boolean showGear = hov > 0.02f || focusWithin(k, mod);
        int right = trailing(k, mod, x + w - Tokens.S5, cy, showGear);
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
        Paint.ignite(k, "ig:" + mod.getName());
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
                Tokens.E2.noAmbient().withFill(Theme.lerpColor(Tokens.N150, Tokens.N200, hov)), hov, k.mx - x);
        Paint.ring(k.ctx, x, y + press, x + w, y + h + press, Tokens.R_MD, Theme.alpha(0xFFFFFFFF, 0.06f + 0.06f * hov), 1);
        if ((s & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_MD, Tokens.FOCUS_RING);
        // Click (or right-click) goes to it; middle-click puts a changed setting back to Evade's default, as on its page.
        k.hit(id, x, y, x + w, y + h, (b, mx, my) -> {
            if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE && MenuSearch.changed(st)) { st.reset(); EvadeClient.config.save(); }
            else if (b == 0 || b == 1) host.openSetting(mod, st);
        }, true);
        rects.put(id, new int[]{x, y, x + w, y + h});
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
                Paint.ring(k.ctx, right - 14, cy - 7, right, cy + 7, Tokens.R_XS, Theme.alpha(0xFFFFFFFF, 0.18f), 1);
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
        Paint.surface(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Tokens.E2.noAmbient().withFill(Theme.lerpColor(Tokens.N200, Tokens.N250, hov)), hov, k.mx - x);
        // Lit red when on, like List and Cards (CRITIQUE11): a faint wash and a red rim; no slash at this height.
        float on = k.anim(id + "#on", mod.isEnabled() ? 1f : 0f);
        if (on > 0.01f) {
            Paint.hgradient(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.A700, 0.16f * on), Theme.alpha(Tokens.A700, 0.03f * on));
            Paint.ring(k.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.A500, 0.6f * on), 1);
        }
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, bodyClick(mod), true);
        if (k.speaking(id)) k.describe(id, (mod.isEnabled() ? "on" : "off") + (MenuState.isPinned(mod) ? ", pinned" : ""));
        rects.put(id, new int[]{x, y, x + w, y + h});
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

    private void card(Kit k, Module mod, int x, int y, int w, int h, boolean mixed) {
        String id = "row:" + mod.getName();
        Surface.card(k, id, x, y, x + w, y + h, false, true, null);
        try {
            // Lit like the list's row cards (CRITIQUE10: a switched-on mod looked the same as an off one here):
            // a faint red wash from the left, the slanted red edge and a red rim.
            float on = k.anim(id + "#on", mod.isEnabled() ? 1f : 0f);
            if (on > 0.01f) {
                Paint.hgradient(k.ctx, x, y, x + w, y + h, Tokens.R_MD, Theme.alpha(Tokens.A700, 0.16f * on), Theme.alpha(Tokens.A700, 0.03f * on));
                // The edge only beside the name row: full-height it cut through the description.
                Paint.edgeLight(k.ctx, x + 1, y + Tokens.S5 + 1, y + Tokens.S5 + 25, Theme.alpha(Tokens.A500, on));
                Paint.ring(k.ctx, x, y, x + w, y + h, Tokens.R_MD, Theme.alpha(Tokens.A500, 0.75f * on), 1);
            }
            k.hit(id, x, y, x + w, y + h, bodyClick(mod), true);
        if (k.speaking(id)) k.describe(id, (mod.isEnabled() ? "on" : "off") + (MenuState.isPinned(mod) ? ", pinned" : ""));
            rects.put(id, new int[]{x, y, x + w, y + h});
            float hov = k.anim(id + "#h", k.hovered(id) ? 1f : 0f);
            int pad = Tokens.S5;
            float cy = y + pad + 13;
            tile(k, mod, x + pad, cy, 26, hov);
            int right = x + w - pad - Toggle.MD_W;
            Toggle.draw(k, "tg:" + mod.getName(), right, Math.round(cy - Toggle.MD_H / 2f), false, mod.isEnabled(), true, () -> toggle(mod));
            int tx = x + pad + 26 + 10;
            String name = host.fit(mod.getName(), Role.STRONG, right - tx - 22);
            named(k, name, tx, cy, Tokens.N950, Role.STRONG);
            star(k, mod, tx + k.width(name, Role.STRONG) + 6, cy, hov);
            String full = blurb(mod);
            // The font size the text is rasterised at is part of the key: a wrap measured mid-animation (a scaled
            // card) must not be reused at rest (CRITIQUE6: descriptions ran past the card edge).
            String key = w + ":" + net.evadeclient.util.UiFont.drawQ(k.ctx) + ":" + full;
            List<String> lines = wraps.get(key);
            if (lines == null) {
                if (wraps.size() > 600) wraps.clear();
                lines = k.wrap(full, Role.SMALL, w - 2 * pad, 2);
                wraps.put(key, lines);
            }
            int ly = y + pad + 32;
            for (String l : lines) { k.text(l, x + pad, ly, blocked(mod) ? Tokens.WARN : Tokens.N700, Role.SMALL); ly += 10; }
            // Footer: the category (only where the page mixes them), the key chip and the gear.
            float fy = y + h - pad - 8;
            if (mixed) Badge.draw(k, x + pad, Math.round(fy - Badge.H / 2f), mod.getCategory().displayName, Badge.Tone.NEUTRAL);
            int gx = x + w - pad + 3 - 22;
            Button.icon(k, "gear:" + mod.getName(), gx, Math.round(fy - 11), 22, "settings", "Settings and keybind", true, () -> host.openModule(mod));
            if (mod.getKey() != Keys.NONE) {
                String kn = KeyChip.label(net.evadeclient.util.Keybinds.comboName(mod.getKey(), mod.getBindMods()));
                int kw = KeyChip.width(k, KeyChip.Mode.BOUND, kn);
                KeyChip.draw(k, "kc:" + mod.getName(), gx - 4 - kw, Math.round(fy - KeyChip.H / 2f), KeyChip.Mode.BOUND, kn, null, () -> host.openModule(mod));
            }
        } finally {
            Surface.endCard(k);
        }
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
        boolean cards = style().equals("Cards"), compact = style().equals("Compact");
        int cols = cards ? (host.cw() >= 600 ? 3 : 2) : compact ? (host.cw() >= 380 ? 2 : 1) : 1;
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
