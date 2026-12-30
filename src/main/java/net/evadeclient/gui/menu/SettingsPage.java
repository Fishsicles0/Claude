package net.evadeclient.gui.menu;

import net.evadeclient.util.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.ItemListRow;
import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Dropdown;
import net.evadeclient.gui.kit.KeyChip;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Segmented;
import net.evadeclient.gui.kit.Slider;
import net.evadeclient.gui.kit.Toggle;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.ItemListSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.setting.StatusSetting;
import net.evadeclient.setting.StringSetting;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Keybinds;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.StringUtil;

import net.evadeclient.module.HudElementModule;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * A module's settings page (and Client Settings' own page). Header: back, the module's icon tile, its name with the
 * master switch right beside it, its description, and Reset once anything differs from the default. Rows sit in
 * sections: KEYS first (the toggle key chip, Toggle / Hold and the Ctrl / Shift / Alt modifiers on one row), then
 * the module's own groups ({@link Setting#group}) or, without them, groups by kind of control, then SHARE.
 *
 * <p>Every setting is a kit control: switches, sliders with a typed value chip, segmented choices or dropdowns
 * (never the old cyclers), key chips that listen for a key, colour swatches that open the colour picker, and text
 * fields. A setting that {@link Setting#dependsOn depends on} a switch is indented under it and dimmed while it is
 * off. Right-click a changed setting's name (or middle-click its row) to reset it.
 */
public final class SettingsPage {
    private static final int K_SECTION = 0, K_KEYBIND = 1, K_SETTING = 2, K_SHARE = 3, K_ADVANCED = 4;

    private record Row(int kind, Object item, String label, String desc, boolean dependent, int h) {}

    private final MenuHost host;
    private final List<Row> rows = new ArrayList<>();
    private Module built;
    private int builtCount = -1;

    /** The module (its keybind) or KeySetting waiting for a key, and since when. */
    private Object listening;
    private double listenAt;
    private Object rejectRow;
    private double rejectAt;
    private String rejectMsg = "";
    private Editor editor;
    private NumberSetting hoverSlider;
    /** When the wheel last scrolled the list (ms), so a scroll gesture isn't taken over by a slider it passes. */
    private double listWheelAt = Double.NEGATIVE_INFINITY;
    private static final double LIST_WHEEL_GRACE_MS = 600;
    private double capNoteAt = Double.NEGATIVE_INFINITY;

    private static final int ROW_H = 28, ROW_DESC_H = 38, SECTION_H = 26, SLIDER_W = 236, ADVANCED_H = 40;

    public SettingsPage(MenuHost host) { this.host = host; }

    /** A setting to scroll to on the next frame (a search result was opened), and the one that glows and since when. */
    private Setting<?> revealPending, revealed;
    private boolean revealKeyboard;
    private double revealAt = Double.NEGATIVE_INFINITY;
    /** How long a revealed setting's row glows (ms): it fades over the last half. */
    static final double REVEAL_MS = 1800;

    /** Scroll to {@code st} once the page is drawn, and light its row up briefly so the eye finds it. */
    public void reveal(Setting<?> st, boolean keyboard) {
        // A setting folded under Advanced: open the fold so the row is there to scroll to.
        for (Module m : EvadeClient.modules.all()) if (m.getSettings().contains(st)) { setAdvancedOpen(m, true); break; }
        revealPending = st;
        revealKeyboard = keyboard;
    }

    /** Test hook: the setting last revealed (its row glows for {@link #REVEAL_MS}; slow test frames can outlast that). */
    public Setting<?> revealedForTest() { return revealed; }

    private static ClientSettings cs() { return EvadeClient.modules.get(ClientSettings.class); }

    // ------------------------------------------------------------------ rows

    /**
     * Long pages (more than this many settings besides keys) show their first section as Basics, then a fold that
     * opens the rest ("Advanced"), so the main sliders are on screen without scrolling.
     */
    static final int FOLD_OVER = 10;
    /** Mods whose Advanced fold is open (for this session; a search result inside it opens it too). */
    private static final java.util.Set<String> OPEN_ADVANCED = new java.util.HashSet<>();
    /** The settings folded under Advanced on the page last built (closed or open). */
    private final java.util.Set<Setting<?>> advanced = new java.util.HashSet<>();

    /** Whether {@code mod}'s Advanced fold is open (tests). */
    public static boolean advancedOpen(Module mod) { return OPEN_ADVANCED.contains(mod.getName()); }

    /** Open or close {@code mod}'s Advanced fold. */
    public static void setAdvancedOpen(Module mod, boolean open) {
        if (open) OPEN_ADVANCED.add(mod.getName()); else OPEN_ADVANCED.remove(mod.getName());
    }

    /** The settings folded under Advanced on the page last built (tests). */
    public java.util.Set<Setting<?>> advancedForTest() { return advanced; }

    /** How many settings under the Advanced fold differ from their defaults. */
    int advancedChanged() {
        int n = 0;
        for (Setting<?> st : advanced) if (changed(st)) n++;
        return n;
    }

    public int advancedChangedForTest() { return advancedChanged(); }

    /** The rows' labels on the page last built, in order (tests): sections in capitals are their names. */
    public List<String> rowLabelsForTest() {
        List<String> out = new ArrayList<>();
        for (Row r : rows) out.add(r.kind == K_SECTION ? "#" + r.label : r.kind == K_ADVANCED ? "+" + r.label : r.label);
        return out;
    }

    /** The rows [foldFrom, foldTo) slide in and out under the Advanced row; foldT is how far open they are (0..1). */
    private int foldFrom, foldTo;
    private float foldT;

    private void build(Module mod) {
        // While the drawer slides shut its rows are still there, clipped to what is left of it.
        boolean drawer = advancedOpen(mod) || foldT > 0.002f && mod == built;
        int count = mod.getSettings().size() * 2 + (host.compactLayout() ? 1 : 0) + (drawer ? 1000 : 0);
        if (mod == built && count == builtCount) return;
        built = mod;
        builtCount = count;
        rows.clear();
        boolean client = mod.getCategory() == Category.CLIENT;
        List<Setting<?>> keys = new ArrayList<>(), rest = new ArrayList<>();
        for (Setting<?> st : mod.getSettings()) {
            if (st.isHidden()) continue;
            if (st instanceof KeySetting && st.getGroup() == null) keys.add(st); else rest.add(st);
        }
        advanced.clear();
        Map<String, List<Setting<?>>> groups = new LinkedHashMap<>();
        boolean explicit = rest.stream().anyMatch(s -> s.getGroup() != null);
        for (Setting<?> st : rest) groups.computeIfAbsent(groupOf(st, explicit, rest.size()), g -> new ArrayList<>()).add(st);
        // The sections every HUD widget shares (Look, Text, Visibility) come after the widget's own.
        for (String shared : net.evadeclient.module.SettingLayout.SHARED) {
            List<Setting<?>> moved = groups.remove(shared);
            if (moved != null) groups.put(shared, moved);
        }
        // A long page: its first section is Basics, at the top; everything after it folds under Advanced.
        boolean fold = !client && rest.size() > FOLD_OVER && groups.size() >= 2;
        if (fold) {
            var first = groups.entrySet().iterator().next();
            section("Basics");
            for (Setting<?> st : first.getValue()) add(st);
            groups.remove(first.getKey());
            for (List<Setting<?>> g : groups.values()) advanced.addAll(g);
        }
        if (!client || !keys.isEmpty()) {
            section("Keys");
            if (!client) rows.add(new Row(K_KEYBIND, mod, "On/off key", net.evadeclient.util.Lang.fmt("Press it to switch {0} on and off.", net.evadeclient.util.Lang.tr(mod.getName())), false, rowH(true)));
            for (Setting<?> st : keys) add(st);
        }
        if (fold) {
            int n = advanced.size();
            rows.add(new Row(K_ADVANCED, "advanced", "Advanced", net.evadeclient.util.Lang.fmt(n == 1 ? "{0} more setting" : "{0} more settings", n), false, ADVANCED_H));
            if (!drawer) groups.clear();
        }
        foldFrom = fold ? rows.size() : 0;
        for (var e : groups.entrySet()) {
            section(e.getKey());
            for (Setting<?> st : e.getValue()) add(st);
        }
        foldTo = fold ? rows.size() : 0;
        if (!client) {
            section("Share");
            rows.add(new Row(K_SHARE, "share", "Share settings", "A code with this mod’s settings, for chat or a message", false, rowH(true)));
        }
    }

    /** The section of a setting: its own group, else a group by kind of control (only when there are many). */
    private static String groupOf(Setting<?> st, boolean explicit, int total) {
        if (st.getGroup() != null) return st.getGroup();
        if (explicit || total <= 6) return "Options";
        if (st instanceof NumberSetting) return "Adjust";
        if (st instanceof ColorSetting) return "Colours";
        if (st instanceof KeySetting) return "Keys";
        if (st instanceof StringSetting) return "More";
        return "Options";
    }

    private void section(String name) { rows.add(new Row(K_SECTION, null, name, null, false, SECTION_H)); }

    private void add(Setting<?> st) {
        String d = st.getDescription();
        boolean desc = d != null && !d.isEmpty();
        rows.add(new Row(K_SETTING, st, sentence(st.getName()), desc ? (net.evadeclient.util.Lang.has(d) ? net.evadeclient.util.Lang.tr(d) : labelsAsShown(d)) : null, st.isDependent(), rowH(desc)));
    }

    /**
     * A description that names other settings ("instead of Zoom Level") quotes them as the rows show them ("Zoom
     * level"): every multi-word setting name of the open module, and a few app-wide labels, in sentence case.
     */
    private String labelsAsShown(String d) { return labelsAsShown(built, d); }

    /** {@link #labelsAsShown(String)} for {@code mod}'s settings (search results quote them the same way). */
    static String labelsAsShown(Module mod, String d) {
        if (d == null) return null;
        if (mod != null) for (Setting<?> o : mod.getSettings()) {
            String n = o.getName();
            if (n.indexOf(' ') > 0 && d.contains(n)) d = d.replace(n, sentence(n));
        }
        return d.replace("GUI Scale", "GUI scale").replace("Custom Accent", "Custom accent");
    }

    /** Rows with a description are taller, except in the compact layout (the description moves to the tooltip). */
    private int rowH(boolean desc) { return desc && !host.compactLayout() ? ROW_DESC_H : ROW_H; }

    /** "Scroll To Zoom" as "Scroll to zoom": sentence case, keeping acronyms (HUD, FOV) and words with digits. */
    public static String sentence(String s) {
        String[] w = s.split(" ");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            String x = w[i];
            boolean keep = i == 0 || x.length() > 1 && x.equals(x.toUpperCase(java.util.Locale.ROOT)) || x.chars().anyMatch(Character::isDigit)
                    || x.length() > 1 && Character.isUpperCase(x.charAt(1));
            if (i > 0) b.append(' ');
            b.append(keep ? x : x.toLowerCase(java.util.Locale.ROOT));
        }
        return net.evadeclient.gui.ColorPicker.display(b.toString()); // UK spelling on screen
    }

    // ------------------------------------------------------------------ render

    /** The slider being dragged with Live Preview this frame (the menu fades so the game shows), or null. */
    private NumberSetting seeThrough;

    public NumberSetting seeThrough() { return seeThrough; }

    /**
     * Whether dragging {@code mod}'s sliders previews it live in the game: in a world, Live Preview on, and a mod
     * whose effect is on the world or camera (Visuals, Zoom, Crosshair). HUD widgets have their own preview pane.
     */
    public static boolean livePreview(Module mod) {
        if (net.minecraft.client.Minecraft.getInstance().level == null || mod instanceof HudElementModule) return false;
        ClientSettings cs = cs();
        if (cs != null && !cs.livePreview.get()) return false;
        return mod.getCategory() == Category.VISUALS || mod instanceof net.evadeclient.module.mods.Zoom
                || mod instanceof net.evadeclient.module.mods.Crosshair;
    }

    public void render(Kit k, Module mod, boolean modulePage) {
        seeThrough = null;
        boolean another = mod != built;
        build(mod);
        String foldId = "fold:" + mod.getName();
        if (another) k.snapAnim(foldId, advancedOpen(mod) ? 1f : 0f);
        foldT = Math.max(0f, Math.min(1f, k.anim(foldId, advancedOpen(mod) ? 1f : 0f, Motion.SMOOTH)));
        lastPreviewShown = false;
        hoverSlider = null;
        int cx = host.cx(), fullW = host.cw(), top = host.top();
        int listTop = top + 64, listBottom = host.cy() + host.ch();
        // HUD widgets get a live preview beside their settings when the window is wide enough for both.
        int pw = previewWidth(mod, modulePage, fullW);
        int cw = pw > 0 ? fullW - pw - PREVIEW_GAP : fullW;
        MenuScroll scroll = host.scroll();
        int contentH = 0;
        int drawerH = 0;
        for (int i = 0; i < rows.size(); i++) {
            contentH += rows.get(i).h;
            if (i >= foldFrom && i < foldTo) drawerH += rows.get(i).h;
        }
        int drawerShown = Math.round(drawerH * foldT);
        contentH -= drawerH - drawerShown;
        scroll.clamp(contentH + 8, listBottom - listTop);
        if (revealPending != null) {
            k.snapAnim(foldId, advancedOpen(mod) ? 1f : 0f); // going straight to a row: the drawer is simply open
            int at = 0;
            for (Row r : rows) {
                if (r.item == revealPending) {
                    // Centre the row (or as near as the list allows), and let the keyboard carry on from it.
                    scroll.jump(at - (listBottom - listTop) / 2.0 + r.h / 2.0);
                    if (revealKeyboard) k.focus("row:" + rowId(r.item, mod), true);
                    revealed = revealPending;
                    revealAt = host.now();
                    break;
                }
                at += r.h;
            }
            revealPending = null;
        }

        int si = scroll.px();
        int right = cx + cw - 10;
        k.ctx.enableScissor(cx - 12, listTop, cx + cw + 12, listBottom);
        scroll.push(k.ctx);
        try {
            int y = listTop - si;
            boolean firstSection = true;
            int drawerY = 0;
            boolean clipped = false;
            for (int i = 0; i < rows.size(); i++) {
                Row r = rows.get(i);
                if (i == foldFrom && foldTo > foldFrom) {
                    drawerY = y;
                    clipped = drawerShown < drawerH;
                    // The drawer's rows are cut, and can be clicked, only as far as it is open.
                    if (clipped) {
                        k.ctx.enableScissor(cx - 12, drawerY, cx + cw + 12, drawerY + drawerShown);
                        k.clipHits(cx - 12, drawerY, cx + cw + 12, drawerY + drawerShown);
                    }
                }
                if (i == foldTo && foldTo > foldFrom) {
                    if (clipped) { k.ctx.disableScissor(); k.unclipHits(); clipped = false; }
                    y = drawerY + drawerShown;
                }
                if (y + r.h >= listTop && y <= listBottom) {
                    switch (r.kind) {
                        case K_SECTION -> {
                            if (!firstSection) Paint.fadeLine(k.ctx, cx, y + 3, cx + cw, Theme.alpha(Tokens.LINE, 0.05f));
                            UiFont.caps(k.ctx, k.tr, r.label.toUpperCase(java.util.Locale.ROOT), cx + 2, y + 12, Tokens.N700, Role.CAPS, 0.9f, k.smooth);
                        }
                        case K_ADVANCED -> advancedRow(k, mod, r, cx, y, cw, listTop, listBottom);
                        default -> row(k, mod, r, cx, y, cw, right, listTop, listBottom);
                    }
                }
                if (r.kind == K_SECTION) firstSection = false;
                y += r.h;
            }
            if (clipped) { k.ctx.disableScissor(); k.unclipHits(); }
        } finally {
            scroll.pop(k.ctx);
            k.ctx.disableScissor();
        }
        scroll.chrome(k, "setbar", cx - 12, listTop, cx + cw, listBottom);
        k.barrier("set#top", cx - 12, top, cx + cw + 20, listTop, null);
        k.barrier("set#bottom", cx - 12, listBottom, cx + cw + 20, listBottom + 40, null);
        if (pw > 0) preview(k, (HudElementModule) mod, cx + cw + PREVIEW_GAP, listTop, pw, listBottom);
        header(k, mod, modulePage, cx, fullW, top);
        Paint.fadeLine(k.ctx, cx - 8, listTop - 6, cx + fullW + 8, Theme.alpha(Tokens.LINE, 0.06f));
    }

    /**
     * The Advanced fold: a quiet full-width row ("Advanced · 14 more settings" and a chevron) that opens or closes
     * the sections below it. Click, Enter or Space; it says how many settings it holds and which way it will go.
     */
    private void advancedRow(Kit k, Module mod, Row r, int cx, int y, int cw, int viewTop, int viewBottom) {
        String id = "adv:" + mod.getName();
        boolean open = advancedOpen(mod);
        int y1 = y + 6, y2 = y + r.h - 4;
        boolean inView = k.my >= viewTop && k.my < viewBottom;
        int st = k.state(id, cx - 4, y1, cx + cw, y2, true);
        boolean hover = inView && (st & Kit.HOVER) != 0;
        float hov = k.anim(id + "#h", hover ? 1f : 0f);
        Paint.rect(k.ctx, cx - 4, y1, cx + cw, y2, Tokens.R_SM, Theme.lerpColor(Tokens.N100, Tokens.N200, hov));
        Paint.dashed(k.ctx, cx - 4, y1, cx + cw, y2, Theme.lerpColor(Tokens.N400, Tokens.N500, hov));
        float my = (y1 + y2) / 2f;
        float turn = k.anim(id + "#o", open ? 1f : 0f, Motion.SMOOTH);
        var m = k.ctx.pose();
        m.pushMatrix();
        try {
            m.translate(cx + 14, my);
            m.rotate((float) (Math.PI / 2 * turn));
            Icons.draw(k.ctx, "chevron_r", -5, -5, 10, Tokens.N800);
        } finally {
            m.popMatrix();
        }
        k.textCentredY(r.label, cx + 28, my, Tokens.N950, Role.BODY);
        int lw = k.width(r.label, Role.BODY);
        k.textCentredY(r.desc, cx + 28 + lw + 10, my, Tokens.N700, Role.SMALL);
        // Changed settings folded away stay visible: an accent dot and "2 changed" beside the count.
        int changedInside = advancedChanged();
        if (changedInside > 0) {
            int dx = cx + 28 + lw + 10 + k.width(r.desc, Role.SMALL) + 12;
            Paint.circle(k.ctx, dx + 4, Math.round(my), 4, Tokens.A500);
            k.textCentredY(net.evadeclient.util.Lang.fmt("{0} changed", changedInside), dx + 14, my, Tokens.A500, Role.SMALL);
        }
        String hint = open ? "Hide" : "Show";
        k.textCentredY(hint, cx + cw - 12 - k.width(hint, Role.LABEL), my, Theme.lerpColor(Tokens.N700, Tokens.N950, hov), Role.LABEL);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, cx - 4, y1, cx + cw, y2, Tokens.R_SM, Tokens.FOCUS_RING);
        if (k.speaking(id)) k.describe(id, open ? "open" : "closed");
        k.hit(id, cx - 4, y1, cx + cw, y2, () -> setAdvancedOpen(mod, !open));
        k.tooltip(id, open ? "Hide the advanced settings" : "Show the advanced settings", "Basics stay at the top; a search opens this by itself", cx - 4, y1, cx + cw, y2);
    }

    private static final int PREVIEW_GAP = 16, PREVIEW_MIN_LIST = 400;

    /** The live preview column's width for this page, or 0 for none (not a HUD widget, or too narrow). */
    static int previewWidth(Module mod, boolean modulePage, int cw) {
        if (!modulePage || !(mod instanceof HudElementModule)) return 0;
        int pw = Math.max(160, Math.min(210, Math.round(cw * 0.27f)));
        return cw - pw - PREVIEW_GAP >= PREVIEW_MIN_LIST ? pw : 0;
    }

    /** Test hook: whether the last frame drew a live preview, and whether the widget drew in it. */
    public static boolean lastPreviewShown, lastPreviewDrawn;

    /**
     * The live preview: the widget drawn as it looks in game (its Scale, background, colours and font) over a small
     * game-like backdrop, updating as you change its settings. A widget wider than the box is shrunk to fit and says
     * so; a button under it opens the HUD editor on this widget.
     */
    private void preview(Kit k, HudElementModule hud, int x, int top, int w, int bottom) {
        lastPreviewShown = true;
        UiFont.caps(k.ctx, k.tr, "PREVIEW", x + 2, top + 6, Tokens.N700, Role.CAPS, 0.9f, k.smooth);
        int bx1 = x, by1 = top + 20, bx2 = x + w, bh = Math.max(96, Math.min(150, Math.round(w * 0.62f))), by2 = by1 + bh;
        if (by2 > bottom - 40) by2 = Math.max(by1 + 70, bottom - 40);
        // Backdrop: a dusk sky over a grass line, so light and dark widgets both read the way they will in game.
        Paint.rect(k.ctx, bx1, by1, bx2, by2, Tokens.R_SM, 0xFF2B3A52);
        k.ctx.fillGradient(bx1 + 1, by1 + 1, bx2 - 1, by2 - (by2 - by1) / 4, 0xFF35507A, 0xFF7C93AE);
        k.ctx.fillGradient(bx1 + 1, by2 - (by2 - by1) / 4, bx2 - 1, by2 - 1, 0xFF4E7A35, 0xFF33521F);
        Paint.ring(k.ctx, bx1, by1, bx2, by2, Tokens.R_SM, Theme.alpha(Tokens.LINE, 0.08f), 1);
        boolean on = hud.isEnabled();
        float hs = Math.max(0.05f, hud.scale.getFloat());
        float ww = Math.max(1, hud.previewW * hs), wh = Math.max(1, hud.previewH * hs);
        float room = Math.min((bx2 - bx1 - 16) / ww, (by2 - by1 - 16) / wh);
        float fit = Math.min(1f, room);
        float dx = bx1 + (bx2 - bx1 - ww * fit) / 2f, dy = by1 + (by2 - by1 - wh * fit) / 2f;
        k.ctx.enableScissor(bx1 + 1, by1 + 1, bx2 - 1, by2 - 1);
        boolean drawn;
        try {
            drawn = hud.renderPreview(k.ctx, dx, dy, fit);
        } finally {
            k.ctx.disableScissor();
        }
        lastPreviewDrawn = drawn;
        if (!drawn) {
            String msg = "Join a world to see it";
            k.text(msg, (bx1 + bx2 - k.width(msg, Role.SMALL)) / 2, (by1 + by2) / 2 - 4, 0xFFE8EDF4, Role.SMALL);
        }
        if (!on) {
            // Off: dim the box and say how it will look once switched on.
            Paint.rect(k.ctx, bx1, by1, bx2, by2, Tokens.R_SM, Theme.alpha(0xFF000000, 0.35f));
            Badge.draw(k, bx1 + 8, by1 + 8, "Off", Badge.Tone.NEUTRAL);
        }
        int ty = by2 + 8;
        String note = fit < 0.99f ? net.evadeclient.util.Lang.fmt("Shown at {0}% to fit", Math.round(fit * 100)) : "Updates as you change it";
        k.text(host.fit(note, Role.SMALL, w - 4), x + 2, ty, Tokens.N700, Role.SMALL);
        ty += 16;
        if (ty + 22 <= bottom) {
            int bw = Math.min(w, Button.width(k, "Move it on screen", Button.Size.SM, "hud", false));
            Button.draw(k, "preview#edit", x, ty, bw, Button.Size.SM, Button.Variant.GHOST, "Move it on screen", "hud", true,
                    SettingsPage::openHudEditor);
            k.tooltip("preview#edit", "Open the HUD editor", net.evadeclient.util.Lang.fmt("Drag {0} where you want it, with snapping", net.evadeclient.util.Lang.tr(hud.getName())), x, ty, x + bw, ty + 20);
        }
    }

    private static final List<String> HALVES = List.of("Settings", "Performance");

    private void header(Kit k, Module mod, boolean modulePage, int cx, int cw, int top) {
        int x = cx;
        float cy = top + 20;
        if (modulePage) {
            Button.icon(k, "back", x - 4, Math.round(cy - 12), 24, "chevron_l", net.evadeclient.util.Lang.fmt("Back to {0}  (Esc)", net.evadeclient.util.Lang.tr(host.page() == MenuPage.ALL ? "Mods" : host.page().label)), true, host::leaveModulePage);
            x += 26;
        }
        // Icon tile: the module's glyph, accent while it is on.
        boolean on = (modulePage || host.performanceTab()) && mod.isEnabled();
        Paint.surface(k.ctx, x, cy - 16, x + 32, cy + 16, Tokens.R_SM, Tokens.E3.noAmbient(), 0, Float.NaN);
        ModuleIcons.draw(k.ctx, modulePage || host.performanceTab() ? ModuleIcons.of(mod) : "settings", x + 7, Math.round(cy - 9), 18, on ? Tokens.A400 : Tokens.N900);
        x += 32 + 12;
        boolean changed = hasChanged(mod);
        int resetW = changed ? Button.width(k, "Reset", Button.Size.SM, "reset", false) : 0;
        if (!modulePage) { // Performance & Settings: which half
            int sw = Segmented.width(k, HALVES), sx = host.headerRight() - resetW - (changed ? 10 : 0) - sw;
            Segmented.draw(k, "half", sx, Math.round(cy - Segmented.H / 2f), HALVES, host.performanceTab() ? HALVES.get(1) : HALVES.get(0), true,
                    o -> host.performanceTab(o.equals(HALVES.get(1))));
            resetW += sw + 10;
        }
        // Peek: hide the menu to see what a setting does in the game (in a world only).
        boolean canPeek = modulePage && net.minecraft.client.Minecraft.getInstance().level != null && !host.compactLayout();
        if (canPeek) {
            int pw = Button.width(k, "Peek", Button.Size.SM, "camera", false);
            int px = host.headerRight() - resetW - (changed ? 6 : 0) - pw;
            Button.draw(k, "peek", px, Math.round(cy - 10), pw, Button.Size.SM, Button.Variant.GHOST, "Peek", "camera", true, host::peek);
            k.tooltip("peek", "See it in the game", "Hides the menu until you click or press a key. Or hold Alt.", px, Math.round(cy - 10), px + pw, Math.round(cy + 10));
            resetW += pw + (changed ? 6 : 0);
        }
        // Where you are: the list this page belongs to, above the name.
        String crumb = !modulePage ? MenuPage.SETTINGS.label : host.page().isList() && host.page() != MenuPage.ALL ? host.page().label : "Mods";
        k.text(crumb, x, top - 1, Tokens.N700, Role.LABEL);
        int titleMax = host.headerRight() - x - resetW - 70;
        String name = host.fit(modulePage || host.performanceTab() ? mod.getName() : "Settings", Role.HEADLINE, titleMax);
        k.textCentredY(name, x, cy - 1, Tokens.N950, Role.HEADLINE);
        int nw = k.width(name, Role.HEADLINE);
        if (modulePage || host.performanceTab()) {
            Toggle.draw(k, "master", x + nw + 12, Math.round(cy - 1 - Toggle.LG_H / 2f), true, mod.isEnabled(), true, mod::toggle);
            k.tooltip("master", mod.isEnabled() ? "On" : "Off", "Click or press Space to switch " + mod.getName(), x + nw + 12, Math.round(cy - 10), x + nw + 48, Math.round(cy + 8));
        }
        String blurb = net.evadeclient.util.ServerRules.isDisabled(mod) ? "Disabled by this server" : mod.getDescription();
        k.text(host.fit(blurb, Role.SMALL, host.headerRight() - x - resetW - 12), x, Math.round(cy + 11),
                net.evadeclient.util.ServerRules.isDisabled(mod) ? Tokens.WARN : Tokens.N700, Role.SMALL);
        if (changed) {
            int rw = Button.width(k, "Reset", Button.Size.SM, "reset", false);
            Button.draw(k, "reset", host.headerRight() - rw, Math.round(cy - 10), rw, Button.Size.SM, Button.Variant.GHOST, "Reset", "reset", true, () -> {
                Runnable undo = resetSettings(mod);
                Notifications.push(net.evadeclient.util.Lang.fmt("{0} reset", net.evadeclient.util.Lang.tr(mod.getName())), "Settings are back to Evade’s defaults.", Notifications.Level.INFO, 10_000,
                        List.of(new Notifications.Action("Undo", undo)));
            });
            k.tooltip("reset", "Reset every setting", "Back to Evade’s defaults (you can undo it). Its HUD position stays put.",
                    host.headerRight() - rw, Math.round(cy - 10), host.headerRight(), Math.round(cy + 10));
        }
    }

    /**
     * The module page's Reset: every setting you can see goes back to its default and the config is saved. Hidden
     * state the module keeps for itself and a HUD element's position are left alone (the HUD editor resets
     * positions). Returns an undo that puts back exactly what was there before.
     */
    public static Runnable resetSettings(Module mod) {
        Map<Setting<?>, com.google.gson.JsonElement> before = new LinkedHashMap<>();
        for (Setting<?> st : mod.getSettings()) {
            if (st.isHidden() || st instanceof StatusSetting) continue;
            before.put(st, st.toJson());
            st.reset();
        }
        EvadeClient.config.save();
        return () -> {
            before.forEach(Setting::loadJson);
            EvadeClient.config.save();
        };
    }

    private static boolean hasChanged(Module mod) {
        for (Setting<?> st : mod.getSettings()) if (changed(st)) return true;
        return false;
    }

    private static boolean changed(Setting<?> st) {
        return !st.isHidden() && !(st instanceof StatusSetting) && !st.isDefault();
    }

    private static String rowId(Object item, Module mod) {
        return mod.getName() + "/" + (item instanceof Setting<?> st ? st.getName() : item instanceof Module ? "keybind" : String.valueOf(item));
    }

    private void row(Kit k, Module mod, Row r, int cx, int y, int cw, int right, int viewTop, int viewBottom) {
        String rid = rowId(r.item, mod);
        boolean inView = k.my >= viewTop && k.my < viewBottom;
        boolean hover = inView && k.mx >= cx - 4 && k.mx < cx + cw && k.my >= y && k.my < y + r.h - 2;
        float hov = k.anim("rh:" + rid, hover ? 1f : 0f);
        // 2.9's setting rows (the owner preferred them): each row its own rounded card with a faint rim.
        Paint.rect(k.ctx, cx - 4, y, cx + cw, y + r.h - 3, Tokens.R_SM, Theme.lerpColor(Tokens.N150, Tokens.N200, hov));
        Paint.ring(k.ctx, cx - 4, y, cx + cw, y + r.h - 3, Tokens.R_SM, Theme.alpha(Tokens.LINE, 0.05f + 0.05f * hov), 1);
        if (r.item != null && r.item == revealed) {
            // Opened from a search result: an accent wash and rim that hold, then fade (no motion, so it's the same
            // under Reduce Motion).
            double t = (host.now() - revealAt) / REVEAL_MS;
            if (t < 1) {
                float a = t < 0.5 ? 1f : (float) (1 - (t - 0.5) / 0.5);
                Paint.rect(k.ctx, cx - 4, y, cx + cw, y + r.h - 3, Tokens.R_SM, Theme.alpha(Tokens.A700, 0.22f * a));
                Paint.ring(k.ctx, cx - 4, y, cx + cw, y + r.h - 3, Tokens.R_SM, Theme.alpha(Tokens.A500, 0.9f * a), 1);
            }
        }
        boolean enabled = !(r.item instanceof Setting<?> st0) || st0.isLive();
        int lx = cx + 8 + (r.dependent ? 16 : 0);
        float midY = y + (r.h - 2) / 2f;
        float base = Theme.fade;
        if (!enabled) Theme.fade = base * 0.4f;
        try {
            if (r.dependent) Paint.rect(k.ctx, cx + 12, y + 4, cx + 13, y + r.h - 6, 0, Theme.alpha(Tokens.LINE, 0.08f));
            if (r.item instanceof Setting<?> st && changed(st)) Paint.circle(k.ctx, lx - 5, r.desc != null && !host.compactLayout() ? y + 11 : midY, 4, Tokens.A500);
            if (k.speaking("row:" + rid) && r.item instanceof Setting<?> said) k.describe("row:" + rid, said.display());
            // The row itself: right-click its name / middle-click resets a changed setting.
            k.hit("row:" + rid, cx - 4, y, cx + cw, y + r.h - 2, (b, mx, my) -> {
                if (r.item instanceof Setting<?> st && changed(st) && (b == InputConstants.MOUSE_BUTTON_MIDDLE || (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && mx < lx + k.width(r.label, Role.BODY) + 8))) {
                    st.reset();
                    EvadeClient.config.save();
                } else if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && r.item instanceof BooleanSetting bs && enabled) {
                    bs.toggle();
                } else if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && (r.kind == K_KEYBIND || r.item instanceof KeySetting)) {
                    startListening(r.kind == K_KEYBIND ? mod : r.item);
                }
            }, false);
            int left = control(k, mod, r, rid, right, y, midY, hover, enabled);
            int labelMax = Math.max(60, left - lx - 16);
            boolean descShown = false;
            if (r.desc != null && !host.compactLayout()) {
                k.text(host.fit(r.label, Role.BODY, labelMax), lx, y + 7, Tokens.N950, Role.BODY);
                String shown = host.fit(r.desc, Role.SMALL, labelMax);
                k.text(shown, lx, y + 21, Tokens.N700, Role.SMALL);
                descShown = shown.equals(r.desc); // cut short: the tooltip carries the whole of it
            } else {
                k.textCentredY(host.fit(r.label, Role.BODY, labelMax), lx, midY, Tokens.N950, Role.BODY);
            }
            String how = how(r.item, mod);
            if (hover && (how != null || r.desc != null && !descShown)) {
                // Never repeat what the row already says: with its whole description on screen, the tip is only the "how".
                if (descShown) k.tooltip("row:" + rid, how, null, cx, y, cx + cw, y + r.h - 2);
                else k.tooltip("row:" + rid, r.desc != null ? r.desc : r.label, how, cx, y, cx + cw, y + r.h - 2);
            }
        } finally {
            Theme.fade = base;
        }
    }

    private String how(Object item, Module mod) {
        if (item instanceof Module || item instanceof KeySetting) {
            Object self = item;
            int code = self instanceof Module m ? m.getKey() : ((KeySetting) self).get();
            List<String> users = conflicts(code, self);
            String c = users.isEmpty() ? "" : net.evadeclient.util.Lang.fmt("Also used by {0}. ", String.join(", ", users));
            return c + (isMenuKey(self) ? "Click to change · right-click resets to Right Shift"
                    : acceptsMouse(self) ? "Click, then press a key or a middle / side mouse button · right-click clears" : "Click to change · right-click clears");
        }
        if (item instanceof NumberSetting) return "Drag, scroll or use ← → (Shift ×10) · click the value to type it";
        if (item instanceof ColorSetting) return "Click the swatch for the colour picker";
        if (item instanceof StringSetting st && editable(st)) return "Click to edit · Enter saves, Esc cancels";
        if (item instanceof Setting<?> st && changed(st)) return "Right-click the name to reset it";
        return null;
    }

    // ------------------------------------------------------------------ controls

    /** Draws the row's control right-aligned at {@code right}; returns its left edge (the label stops before it). */
    private int control(Kit k, Module mod, Row r, String rid, int right, int y, float midY, boolean hover, boolean enabled) {
        Object item = r.item;
        int my = Math.round(midY);
        if (r.kind == K_SHARE) {
            int w = Button.draw(k, "share#paste", right - Button.width(k, "Paste code", Button.Size.SM, null, false), my - 10, 0,
                    Button.Size.SM, Button.Variant.SECONDARY, "Paste code", null, true, () -> share(mod, false));
            Button.draw(k, "share#copy", right - w - 6 - Button.width(k, "Copy code", Button.Size.SM, null, false), my - 10, 0,
                    Button.Size.SM, Button.Variant.SECONDARY, "Copy code", null, true, () -> share(mod, true));
            return right - w - 6 - Button.width(k, "Copy code", Button.Size.SM, null, false);
        }
        if (r.kind == K_KEYBIND) {
            // [ key ] + Ctrl Shift Alt, then Hold | Toggle: the modifiers read as part of the bind.
            int[] bits = {Keybinds.ALT, Keybinds.SHIFT, Keybinds.CTRL};
            String[] names = {"Alt", "Shift", "Ctrl"};
            int x = right;
            // Modifiers only mean something once there is a key: an unbound row shows just "Set key".
            boolean bound = mod.getKey() != Keys.NONE || listening == mod;
            for (int i = 0; bound && i < 3; i++) {
                int bit = bits[i];
                x -= modifier(k, "mod:" + names[i] + ":" + rid, x, my, names[i], (mod.getBindMods() & bit) != 0, () -> {
                    mod.setBindMods(mod.getBindMods() ^ bit);
                    EvadeClient.config.save();
                }) + 4;
            }
            if (bound) {
                k.textCentredY("+", x - 8, my, Tokens.N600, Role.BODY);
                x -= 14;
            }
            x = keyChip(k, mod, rid, x, my) - 12;
            // A module with its own Mode setting already says how it behaves: Hold | Toggle would be a second answer.
            if (hasMode(mod)) return x + 12;
            List<String> modes = List.of("Hold", "Toggle");
            int sw = Segmented.width(k, modes);
            Segmented.draw(k, "bm:" + rid, x - sw, my - Segmented.H / 2, modes, mod.isHoldBind() ? "Hold" : "Toggle", true, o -> {
                mod.setHoldBind(o.equals("Hold"));
                EvadeClient.config.save();
            });
            return x - sw;
        }
        if (item instanceof KeySetting) return keyChip(k, item, rid, right, my);
        int left = right - 120;
        if (item instanceof BooleanSetting b) {
            Toggle.draw(k, "c:" + rid, right - Toggle.MD_W, my - Toggle.MD_H / 2, false, b.get(), enabled, () -> { b.toggle(); EvadeClient.config.save(); });
            left = right - Toggle.MD_W;
        } else if (item instanceof NumberSetting n) {
            int sx = right - SLIDER_W;
            left = sx;
            Slider.draw(k, "c:" + rid, sx, my - 8, SLIDER_W, n.get(), n.getMin(), n.getMax(), n.getStep(),
                    editor != null && editor.target == n ? "" : n.display(), enabled, v -> n.set(v));
            if (enabled && ("c:" + rid).equals(k.draggingId()) && livePreview(mod)) {
                mod.menuPreview();
                seeThrough = n;
            }
            int vx = right - Slider.VALUE_W;
            if (editor != null && editor.target == n) {
                editor.draw(k, vx - 20, my - 9, right, my + 9);
            } else if (enabled) {
                k.hit("v:" + rid, vx, my - 8, right, my + 8, (b, mx, mmy) -> {
                    if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) editor = new Editor(n, n.display(), 12, cp -> Character.isDigit(cp) || cp == '.' || cp == ',' || cp == '-');
                }, false);
                if (k.hovered("v:" + rid)) Paint.ring(k.ctx, vx, my - 8, right, my + 8, Tokens.R_XS, Theme.alpha(Tokens.A400, 0.6f), 1);
                k.tooltip("v:" + rid, "Type a value", n.getMin() == Math.rint(n.getMin()) && n.getMax() == Math.rint(n.getMax())
                        ? net.evadeclient.util.Lang.fmt("{0} to {1}", plain(n.getMin()), plain(n.getMax())) : null, vx, my - 8, right, my + 8);
            }
            // Only the track itself takes the wheel, not the whole row.
            if (hover && enabled && k.mx >= sx && k.mx < right) hoverSlider = n;
        } else if (item instanceof ModeSetting md) {
            List<String> ids = md.getModes(), opts = labels(ids);
            String cur = CHOICE_LABELS.getOrDefault(md.get(), md.get());
            int segW = Segmented.width(k, opts);
            if (opts.size() <= 3 && segW <= 240) {
                Segmented.draw(k, "c:" + rid, right - segW, my - Segmented.H / 2, opts, cur, enabled, o -> { md.set(fromLabel(ids, o)); EvadeClient.config.save(); });
                left = right - segW;
            } else {
                int w = 96;
                for (String o : opts) w = Math.max(w, k.width(o, Role.BODY) + 40);
                boolean themes = md.getModes().contains("Clean Light");
                if (themes) w += Dropdown.SWATCH_W + 6;
                w = Math.min(w, 220);
                Dropdown.draw(k, "c:" + rid, right - w, my - Dropdown.H / 2, w, opts, cur, enabled, o -> { md.set(fromLabel(ids, o)); EvadeClient.config.save(); }, themes ? SettingsPage::themeSwatch : null);
                left = right - w;
            }
        } else if (item instanceof ColorSetting c) {
            left = colour(k, c, rid, right, my, enabled);
        } else if (item instanceof ItemListSetting il) {
            int w = ItemListRow.draw(k.ctx, il, right, my, hover);
            k.hit("c:" + rid, right - w - 4, my - 10, right, my + 10, () -> { if (il.clickAction() != null) il.clickAction().run(); });
            left = right - w - 4;
        } else if (item instanceof StringSetting st) {
            left = text(k, st, rid, right, my, enabled);
        }
        return left;
    }

    /** The on-row clash note, whole words only (the tooltip lists every name): "Also bound to X and 2 more". */
    private static String clash(Kit k, List<String> users) {
        String one = users.size() > 1 ? net.evadeclient.util.Lang.fmt("Also bound to {0} and {1} more", users.get(0), users.size() - 1) : net.evadeclient.util.Lang.fmt("Also bound to {0}", users.get(0));
        if (k.width(one, Role.SMALL) <= 230) return one;
        return net.evadeclient.util.Lang.fmt(users.size() == 1 ? "Also bound to {0} other key" : "Also bound to {0} other keys", users.size());
    }

    private static boolean hasMode(Module mod) {
        for (Setting<?> st : mod.getSettings()) if (st instanceof ModeSetting && st.getName().equalsIgnoreCase("Mode")) return true;
        return false;
    }

    /** Friendlier names for a few technical choices (display only: the saved value keeps its id). */
    private static final java.util.Map<String, String> CHOICE_LABELS = java.util.Map.of("Ease Out Back", "Bouncy", "Linear", "Steady", "Modern", "Obsidian Dark");

    /** A theme at a glance: its window, its cards and its accent, on a hairline so light and dark ones both show. */
    private static void themeSwatch(Kit k, String label, int x, float cy) {
        String preset = label.equals("Obsidian Dark") ? "Modern" : label;
        int[] n = Tokens.neutrals(preset);
        int[] cols = {n[3], n[7], Theme.ownAccent(preset)};
        for (int i = 0; i < 3; i++) {
            Paint.circle(k.ctx, x + 6 + i * 9, cy, 11, Theme.lerpColor(n[3], 0xFF808080, 0.55f));
            Paint.circle(k.ctx, x + 6 + i * 9, cy, 9.5f, cols[i]);
        }
    }

    private static List<String> labels(List<String> opts) {
        List<String> out = new java.util.ArrayList<>(opts.size());
        for (String o : opts) out.add(CHOICE_LABELS.getOrDefault(o, o));
        return out;
    }

    private static String fromLabel(List<String> opts, String label) {
        for (String o : opts) if (CHOICE_LABELS.getOrDefault(o, o).equals(label)) return o;
        return label;
    }

    private static String plain(double d) {
        return d == Math.rint(d) && Math.abs(d) < 1e15 ? String.valueOf((long) d) : String.valueOf(d);
    }

    /** A modifier pill (Ctrl / Shift / Alt) ending at {@code right}; returns its width. */
    private static int modifier(Kit k, String id, int right, int my, String label, boolean on, Runnable toggle) {
        float t0 = k.mem(id + "#w", on ? 1f : 0f);
        int w = k.width(label, Role.LABEL) + 14 + Math.round(9 * t0), x = right - w;
        int st = k.state(id, x, my - 9, right, my + 9, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        float t = k.anim(id + "#t", on ? 1f : 0f);
        k.remember(id + "#w", t);
        // A checkbox chip: ghost (an outline) when off, a solid n250 with a check when on. Neutral: the bind isn't red.
        if (hov > 0.01f || t < 0.99f) Paint.rect(k.ctx, x, my - 9, right, my + 9, Tokens.R_XS, Theme.alpha(Tokens.N200, 0.7f * hov * (1 - t)));
        Paint.ring(k.ctx, x, my - 9, right, my + 9, Tokens.R_XS, Theme.alpha(Tokens.N400, 1f - t), 1);
        if (t > 0.01f) Paint.rect(k.ctx, x, my - 9, right, my + 9, Tokens.R_XS, Theme.alpha(Theme.lerpColor(Tokens.N250, Tokens.N300, hov), t));
        if (t > 0.5f) Icons.draw(k.ctx, "check", x + 5, my - 4, 8, Theme.alpha(Tokens.N950, t));
        k.textCentredY(label, x + 7 + Math.round(9 * t), my, Theme.lerpColor(Tokens.N700, Tokens.N950, Math.max(t, hov * 0.6f)), Role.LABEL);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, my - 9, right, my + 9, Tokens.R_XS, Tokens.FOCUS_RING);
        k.hit(id, x, my - 9, right, my + 9, toggle);
        k.tooltip(id, on ? net.evadeclient.util.Lang.fmt("Needs {0} held too", label) : net.evadeclient.util.Lang.fmt("Also hold {0}?", label), null, x, my - 9, right, my + 9);
        return w;
    }

    /** The key chip of a module keybind or a KeySetting ending at {@code right}; returns its left x. */
    private int keyChip(Kit k, Object self, String rid, int right, int my) {
        double now = host.now();
        boolean l = listening == self;
        int code = self instanceof Module m ? m.getKey() : ((KeySetting) self).get();
        boolean rejected = rejectRow == self && now - rejectAt < 1400;
        List<String> users = l ? List.of() : conflicts(code, self);
        KeyChip.Mode mode = l ? KeyChip.Mode.LISTENING : code == Keys.NONE ? KeyChip.Mode.NONE
                : !users.isEmpty() || rejected ? KeyChip.Mode.CONFLICT : KeyChip.Mode.BOUND;
        String label = self instanceof Module m ? Keybinds.comboName(code, m.getBindMods()) : KeySetting.keyName(code);
        label = KeyChip.label(label);
        int w;
        String tip = !users.isEmpty() ? "Also bound to: " + String.join(", ", users) : null;
        // Every key row on every mod uses one chip column: the same width whether the key is set, unset or being
        // listened for, so the chips line up down the page (the "Set key" and "Z" chips used to differ).
        int colW = Math.max(KeyChip.MIN_W, k.width("Set key", Role.LABEL) + 16);
        if (mode == KeyChip.Mode.NONE) {
            // Unbound: a solid chip that says what it does ("Set key"), not a dash.
            String t = "Set key";
            w = colW;
            int x = right - w, y = my - KeyChip.H / 2;
            String id = "key:" + rid;
            int st = k.state(id, x, y, right, y + KeyChip.H, true);
            float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
            Paint.rect(k.ctx, x, y, right, y + KeyChip.H, Tokens.R_XS, Theme.lerpColor(Tokens.N150, Tokens.N200, hov));
            Paint.ring(k.ctx, x, y, right, y + KeyChip.H, Tokens.R_XS, Tokens.N400, 1f / Theme.deviceScale(k.ctx) * 1.0001f);
            k.textCentredY(t, x + (w - k.width(t, Role.LABEL)) / 2, my, Theme.lerpColor(Tokens.N800, Tokens.N950, hov), Role.LABEL);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, right, y + KeyChip.H, Tokens.R_XS, Tokens.FOCUS_RING);
            k.hit(id, x, y, right, y + KeyChip.H, () -> startListening(self));
        } else {
            w = Math.max(colW, KeyChip.width(k, mode, label));
            KeyChip.draw(k, "key:" + rid, right - w, my - KeyChip.H / 2, mode, label, tip, () -> startListening(self), colW);
        }
        // A clash says so on the row (in the warning colour), not only in a tooltip.
        String hint = rejected ? rejectMsg : l ? (isMenuKey(self) ? "Esc cancel · Del reset" : "Esc cancel · Del clear")
                : tip != null ? clash(k, users) : null;
        if (hint != null) {
            int hw = k.width(hint, Role.SMALL);
            k.textCentredY(hint, right - w - 8 - hw, my, rejected || tip != null && !l ? Tokens.WARN : Tokens.N700, Role.SMALL);
            return right - w - 16 - hw;
        }
        return right - w;
    }

    /** A colour: its hex in tabular digits and a swatch that opens the colour picker. */
    private int colour(Kit k, ColorSetting c, String rid, int right, int my, boolean enabled) {
        String id = "c:" + rid;
        int sw = 26, x = right - sw;
        boolean themed = c.get() >>> 24 == 0;
        int st = k.state(id, x - 70, my - 9, right, my + 9, enabled);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        if (themed) {
            Paint.dashed(k.ctx, x, my - 8, right, my + 8, Tokens.N500);
            k.textCentredY("A", x + (sw - k.width("A", Role.LABEL)) / 2, my, Tokens.N800, Role.LABEL);
        } else {
            if ((c.get() >>> 24) < 0xFF) checker(k, x, my - 8, right, my + 8);
            Paint.rect(k.ctx, x, my - 8, right, my + 8, Tokens.R_XS, c.get());
            Paint.ring(k.ctx, x, my - 8, right, my + 8, Tokens.R_XS, Theme.alpha(Tokens.LINE, 0.16f + 0.4f * hov), 1);
        }
        String hex = themed ? "Theme" : c.hasAlpha() && (c.get() >>> 24) != 0xFF ? String.format("#%08X", c.get()) : c.display();
        int hw = themed ? k.width(hex, Role.LABEL) : UiFont.tabularWidth(k.tr, hex, Role.LABEL, k.smooth);
        float ty = UiFont.centredY(Role.LABEL, my, k.smooth);
        if (themed) k.text(hex, x - 8 - hw, Math.round(ty), Tokens.N800, Role.LABEL);
        else UiFont.drawTabular(k.ctx, k.tr, hex, x - 8 - hw, Math.round(ty), Theme.lerpColor(Tokens.N800, Tokens.N950, hov), Role.LABEL, k.smooth);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, my - 8, right, my + 8, Tokens.R_XS, Tokens.FOCUS_RING);
        if (enabled) k.hit(id, x - 8 - hw, my - 9, right, my + 9, () -> host.openPicker(c, x, my));
        return x - 8 - hw;
    }

    private static void checker(Kit k, int x1, int y1, int x2, int y2) {
        for (int y = y1; y < y2; y += 4)
            for (int x = x1; x < x2; x += 4)
                Theme.fill(k.ctx, x, y, Math.min(x + 4, x2), Math.min(y + 4, y2), ((x - x1) / 4 + (y - y1) / 4) % 2 == 0 ? 0xFF8A8D96 : 0xFF54575F);
    }

    /** A text setting: an editable field, an action button, or a read-only status. */
    private int text(Kit k, StringSetting st, String rid, int right, int my, boolean enabled) {
        int maxW = Math.max(120, host.cw() / 2 - 40);
        if (editor != null && editor.target == st) {
            int ew = Math.min(maxW, Math.max(140, k.width(editor.text, Role.BODY) + 20));
            editor.draw(k, right - ew, my - 11, right, my + 11);
            return right - ew;
        }
        String id = "c:" + rid;
        if (st.isList()) return listRow(k, st, id, right, my, enabled, maxW);
        if (st.clickAction() != null) {
            String label = st.get().isEmpty() ? st.hint() : st.get();
            label = host.fit(label, Role.LABEL, maxW - 20);
            int w = Button.width(k, label, Button.Size.SM, null, false);
            Button.draw(k, id, right - w, my - 10, w, Button.Size.SM, Button.Variant.SECONDARY, label, null, enabled, st.clickAction());
            return right - w;
        }
        if (!editable(st)) {
            String v = host.fit(st.get(), Role.LABEL, maxW);
            k.textCentredY(v, right - k.width(v, Role.LABEL), my, Tokens.N800, Role.LABEL);
            return right - k.width(v, Role.LABEL);
        }
        String v = host.fit(st.get(), Role.BODY, maxW - 16);
        int w = Math.min(maxW, Math.max(120, k.width(v, Role.BODY) + 20));
        int s = k.state(id, right - w, my - 11, right, my + 11, enabled);
        float hov = k.anim(id + "#h", (s & Kit.HOVER) != 0 ? 1f : 0f);
        Paint.surface(k.ctx, right - w, my - 11, right, my + 11, Tokens.R_SM, Tokens.SUNKEN.withFill(Theme.lerpColor(Tokens.N150, Tokens.N200, hov)), 0, Float.NaN);
        k.textCentredY(v.isEmpty() ? st.hint() : v, right - w + 8, my, v.isEmpty() ? Tokens.N600 : Tokens.N900, Role.BODY);
        Icons.draw(k.ctx, "edit", right - 16, my - 5, 10, Theme.lerpColor(Tokens.N600, Tokens.N900, hov));
        if ((s & Kit.FOCUSED) != 0) Paint.focusRing(k, right - w, my - 11, right, my + 11, Tokens.R_SM, Tokens.FOCUS_RING);
        if (enabled) k.hit(id, right - w, my - 11, right, my + 11, () -> editor = new Editor(st, st.get(), stringLimit(st), StringUtil::isAllowedChatCharacter));
        return right - w;
    }

    // ------------------------------------------------------------------ list picker (Hidden Modules and the like)

    /** The open list picker: which setting, what's typed in its search box, the keyboard row and the scroll. */
    private static final class Pick {
        final StringSetting target;
        final String id;
        final StringBuilder filter = new StringBuilder();
        int cursor, scroll;
        Pick(StringSetting target, String id) { this.target = target; this.id = id; }
    }

    private Pick pick;
    public static final int PICK_W = 236, PICK_ROWS = 8, PICK_ROW_H = 22;

    /** The list row: a select-style trigger summing up the names ("Zoom, Fullbright"), opening the picker. */
    private int listRow(Kit k, StringSetting st, String id, int right, int my, boolean enabled, int maxW) {
        if (pick != null && pick.target == st && !id.equals(k.popup())) pick = null; // closed by a click outside
        List<String> items = st.names();
        String label = items.isEmpty() ? st.hint() : items.size() <= 2 ? String.join(", ", items) : items.size() + ": " + String.join(", ", items);
        int w = Math.min(maxW, Math.max(140, k.width(label, Role.BODY) + 32));
        label = host.fit(label, Role.BODY, w - 32);
        if (k.speaking(id)) k.describe(id, (items.isEmpty() ? "none" : String.join(", ", items)) + ", list");
        boolean open = pick != null && pick.target == st;
        int x = right - w, y = my - Dropdown.H / 2;
        int s = k.state(id, x, y, right, y + Dropdown.H, enabled);
        float hov = k.anim(id + "#h", (s & Kit.HOVER) != 0 || open ? 1f : 0f);
        Paint.surface(k.ctx, x, y, right, y + Dropdown.H, Tokens.R_SM, Tokens.E3.noAmbient().withFill(Theme.lerpColor(Tokens.N250, Tokens.N300, hov)), hov, Float.NaN);
        k.textCentredY(label, x + 10, my, items.isEmpty() ? Tokens.N600 : Tokens.N950, Role.BODY);
        var pm = k.ctx.pose();
        pm.pushMatrix();
        pm.translate(right - 13, my);
        pm.rotate((float) Math.toRadians(open ? -90 : 90));
        Icons.draw(k.ctx, "chevron_r", -4, -4, 8, Tokens.N700);
        pm.popMatrix();
        if ((s & Kit.FOCUSED) != 0 && !open) Paint.focusRing(k, x, y, right, y + Dropdown.H, Tokens.R_SM, Tokens.FOCUS_RING);
        if (!enabled) return x;
        k.hit(id, x, y, right, y + Dropdown.H, () -> {
            if (pick != null && pick.target == st) { pick = null; k.popup(null); return; }
            pick = new Pick(st, id);
            k.popup(id);
            k.remember(id + "#openedAt", k.now);
        });
        if (open) k.overlay(() -> drawPick(k, st, right, y + Dropdown.H + 4));
        return x;
    }

    /** What the picker lists for the typed filter: names already in the list first, then the suggestions. */
    private static List<String> pickOptions(StringSetting st, String filter) {
        List<String> all = new ArrayList<>(st.names());
        for (String o : st.suggestions()) if (!st.has(o) && all.stream().noneMatch(o::equalsIgnoreCase)) all.add(o);
        String f = filter.strip().toLowerCase(java.util.Locale.ROOT);
        if (f.isEmpty()) return all;
        List<String> starts = new ArrayList<>(), contains = new ArrayList<>();
        for (String o : all) {
            String l = o.toLowerCase(java.util.Locale.ROOT);
            if (l.startsWith(f)) starts.add(o);
            else if (l.contains(f)) contains.add(o);
        }
        starts.addAll(contains);
        return starts;
    }

    /** The typed name to offer as "Add", or null (nothing typed, or it's already an option). */
    private static String pickAdd(StringSetting st, String filter, List<String> options) {
        String t = filter.replace(",", " ").strip();
        if (t.isEmpty()) return null;
        for (String o : options) if (o.equalsIgnoreCase(t)) return null;
        return t;
    }

    private void drawPick(Kit k, StringSetting st, int right, int top) {
        Pick p = pick;
        if (p == null) return;
        String f = p.filter.toString();
        List<String> opts = pickOptions(st, f);
        String add = pickAdd(st, f, opts);
        int n = opts.size() + (add != null ? 1 : 0);
        int shown = Math.max(1, Math.min(PICK_ROWS, n));
        p.scroll = Math.max(0, Math.min(p.scroll, n - shown));
        p.cursor = Math.max(0, Math.min(p.cursor, Math.max(0, n - 1)));
        if (p.cursor < p.scroll) p.scroll = p.cursor;
        if (p.cursor >= p.scroll + shown) p.scroll = p.cursor - shown + 1;
        int w = PICK_W, x = right - w;
        int fieldH = 24, footH = 24;
        int h = 4 + fieldH + 4 + shown * PICK_ROW_H + 4 + footH;
        int y = top;
        if (y + h > k.screenH() - 4) y = Math.max(4, top - Dropdown.H - 8 - h);
        long openedAt = k.mem(p.id + "#openedAt", 0L);
        float a = Motion.level() == Motion.Level.OFF ? 1f
                : Motion.standard(Motion.clamp01((k.now - openedAt) / (float) Math.max(1, Motion.duration(Motion.DUR_QUICK))));
        float fade = Theme.fade;
        Theme.fade = fade * a;
        try {
            k.barrier(p.id + "#menu", x, y, x + w, y + h, null);
            Paint.surface(k.ctx, x, y, x + w, y + h, Tokens.R_MD, Tokens.E4, 0, Float.NaN);
            // The search box (typing goes here while the picker is open).
            int fy = y + 4;
            Paint.surface(k.ctx, x + 4, fy, x + w - 4, fy + fieldH, Tokens.R_SM, Tokens.SUNKEN, 0, Float.NaN);
            Icons.draw(k.ctx, "search", x + 10, fy + 6, 12, Tokens.N600);
            float fcy = fy + fieldH / 2f;
            String shownText = f.isEmpty() ? "Search or type a name" : k.ellipsize(f, Role.BODY, w - 44);
            k.textCentredY(shownText, x + 28, fcy, f.isEmpty() ? Tokens.N600 : Tokens.N950, Role.BODY);
            if (Motion.level() == Motion.Level.OFF || (k.now / 530) % 2 == 0) {
                int cx = x + 28 + (f.isEmpty() ? -2 : k.width(shownText, Role.BODY) + 1);
                Theme.fill(k.ctx, cx, Math.round(fcy - 5), cx + 1, Math.round(fcy + 5), Tokens.N950);
            }
            int ly = fy + fieldH + 4;
            if (n == 0) {
                k.textCentredY("Nothing to pick yet: type a name", x + 12, ly + PICK_ROW_H / 2f, Tokens.N600, Role.LABEL);
            }
            for (int i = p.scroll; i < Math.min(n, p.scroll + shown); i++) {
                int oy = ly + (i - p.scroll) * PICK_ROW_H;
                String oid = p.id + "#o" + i;
                boolean hot = k.hovered(oid) || i == p.cursor;
                if (hot) Paint.rect(k.ctx, x + 4, oy, x + w - 4, oy + PICK_ROW_H, Tokens.R_XS + 1, Tokens.N350);
                final int idx = i;
                if (add != null && i == opts.size()) {
                    Icons.draw(k.ctx, "plus", x + 10, oy + (PICK_ROW_H - 10) / 2, 10, Tokens.A400);
                    k.textCentredY(k.ellipsize("Add “" + add + "”", Role.BODY, w - 40), x + 26, oy + PICK_ROW_H / 2f, Tokens.N950, Role.BODY);
                } else {
                    String o = opts.get(i);
                    boolean on = st.has(o);
                    // A tick box: filled accent when the name is in the list.
                    int bx = x + 10, by = oy + (PICK_ROW_H - 12) / 2;
                    if (on) {
                        Paint.rect(k.ctx, bx, by, bx + 12, by + 12, 3, Tokens.A500);
                        Icons.draw(k.ctx, "check", bx + 1, by + 1, 10, Tokens.ON_ACCENT);
                    } else {
                        Paint.ring(k.ctx, bx, by, bx + 12, by + 12, 3, Tokens.N600, 1);
                    }
                    k.textCentredY(k.ellipsize(o, Role.BODY, w - 40), x + 28, oy + PICK_ROW_H / 2f, on ? Tokens.N950 : Tokens.N800, Role.BODY);
                }
                k.hit(oid, x + 4, oy, x + w - 4, oy + PICK_ROW_H, () -> { p.cursor = idx; pickChoose(st, idx); });
                k.onKey(oid + "#wheel", (key, mods) -> { pickScroll(key == InputConstants.KEY_UP ? -1 : 1); return true; });
            }
            if (n > shown) {
                // A thin scroll thumb on the right edge.
                int trackH = shown * PICK_ROW_H, th = Math.max(12, trackH * shown / n);
                int tt = ly + (trackH - th) * p.scroll / Math.max(1, n - shown);
                Paint.rect(k.ctx, x + w - 6, tt, x + w - 3, tt + th, 1, Tokens.N500);
            }
            // Footer: how many are picked, and Clear all.
            int fy2 = y + h - footH;
            Theme.fill(k.ctx, x + 8, fy2, x + w - 8, fy2 + 1, Tokens.N300);
            int count = st.names().size();
            k.textCentredY(count == 0 ? "None picked" : net.evadeclient.util.Lang.fmt("{0} picked", count), x + 10, fy2 + footH / 2f, Tokens.N700, Role.LABEL);
            if (count > 0) {
                String cl = "Clear all";
                int cw = Button.width(k, cl, Button.Size.SM, null, false);
                Button.draw(k, p.id + "#clear", x + w - 6 - cw, fy2 + 2, cw, Button.Size.SM, Button.Variant.GHOST, cl, null, true, () -> {
                    st.set("");
                    EvadeClient.config.save();
                });
            }
        } finally {
            Theme.fade = fade;
        }
    }

    private void pickScroll(int dir) {
        if (pick == null) return;
        // The keyboard row moves with the list, so it stays in view (draw keeps the row on screen).
        pick.scroll = Math.max(0, pick.scroll + dir);
        pick.cursor = Math.max(pick.scroll, pick.cursor + dir);
    }

    /** Ticks or unticks row {@code i} (the row after the matches is "Add" while a new name is typed). */
    private void pickChoose(StringSetting st, int i) {
        Pick p = pick;
        if (p == null) return;
        String f = p.filter.toString();
        List<String> opts = pickOptions(st, f);
        String add = pickAdd(st, f, opts);
        String name;
        name = i < opts.size() ? opts.get(i) : add != null && i == opts.size() ? add : null;
        if (name == null) return;
        boolean adding = !st.has(name);
        if (!st.toggle(name)) {
            Notifications.push(st.getName(), "The list is full: take a name out first", false);
            return;
        }
        EvadeClient.config.save();
        if (adding && add != null && i == opts.size()) { p.filter.setLength(0); p.cursor = 0; }
    }

    /** Keys while the picker is open: type to search, arrows move, Enter ticks, Escape closes. */
    private boolean pickKey(KeyEvent in) {
        Pick p = pick;
        if (p == null) return false;
        Kit k = host.kit();
        if (!p.id.equals(k.popup())) { pick = null; return false; }
        int key = in.key();
        if (in.isEscape()) {
            if (!p.filter.isEmpty()) { p.filter.setLength(0); p.cursor = 0; p.scroll = 0; }
            else { pick = null; k.popup(null); }
            return true;
        }
        if (in.isConfirmation()) { pickChoose(p.target, p.cursor); return true; }
        if (in.isPaste()) {
            String clip = net.evadeclient.gui.EvadeMenu.clean(Minecraft.getInstance().keyboardHandler.getClipboard());
            if (p.filter.length() + clip.length() <= 40) p.filter.append(clip);
            p.cursor = 0;
            return true;
        }
        switch (key) {
            case InputConstants.KEY_DOWN -> p.cursor++;
            case InputConstants.KEY_UP -> p.cursor = Math.max(0, p.cursor - 1);
            case InputConstants.KEY_PAGEDOWN -> p.cursor += PICK_ROWS;
            case InputConstants.KEY_PAGEUP -> p.cursor = Math.max(0, p.cursor - PICK_ROWS);
            case InputConstants.KEY_BACKSPACE -> {
                if (!p.filter.isEmpty()) {
                    if (in.hasControlDownWithQuirk()) p.filter.setLength(0);
                    else p.filter.setLength(p.filter.length() - 1);
                    p.cursor = 0;
                }
            }
            case InputConstants.KEY_TAB -> { return true; }
            default -> { }
        }
        return true;
    }

    /** Test hooks: the open picker's setting, its options for the current filter, and typing into it. */
    public void openPickForTest(StringSetting st) {
        Module mod = host.selected() != null ? host.selected() : cs();
        String id = "c:" + rowId(st, mod);
        pick = new Pick(st, id);
        host.kit().popup(id);
    }

    public StringSetting pickOpenForTest() { return pick == null ? null : pick.target; }

    public List<String> pickOptionsForTest() { return pick == null ? List.of() : pickOptions(pick.target, pick.filter.toString()); }

    public void pickTypeForTest(String s) { if (pick != null) { pick.filter.append(s); pick.cursor = 0; } }

    public void pickChooseForTest(int row) { if (pick != null) pickChoose(pick.target, row); }

    private static boolean editable(StringSetting st) { return !(st instanceof StatusSetting) && st.clickAction() == null; }

    private static int stringLimit(StringSetting st) {
        var nh = EvadeClient.modules.get(net.evadeclient.module.visuals.NickHider.class);
        if (nh != null && nh.nick == st) return Math.min(16, st.getMaxLength());
        return st.getMaxLength() < StringSetting.DEFAULT_MAX_LENGTH ? st.getMaxLength() : 32;
    }

    private static void share(Module mod, boolean copy) {
        Minecraft mc = Minecraft.getInstance();
        if (copy) {
            String code = net.evadeclient.config.ModShare.code(mod);
            if (code == null) { Notifications.push(mod.getName(), "Couldn’t make a code", false); return; }
            mc.keyboardHandler.setClipboard(code);
            Notifications.push(mod.getName(), "Settings code copied", true);
        } else {
            var r = net.evadeclient.config.ModShare.apply(mc.keyboardHandler.getClipboard(), mod);
            Notifications.push(mod.getName(), r.ok() ? "Settings pasted from the code" : r.error(), r.ok());
        }
    }

    // ------------------------------------------------------------------ key binding

    private static boolean isMenuKey(Object target) { return target == cs().menuKey; }

    private static boolean acceptsMouse(Object target) {
        return target instanceof Module || (target instanceof KeySetting k && k.allowMouse);
    }

    private static List<String> conflicts(int code, Object self) {
        if (code == Keys.NONE) return List.of();
        if (self instanceof Module m) return Keybinds.conflictNames(code, m.getBindMods(), m);
        return EvadeClient.modules.usersOf(code, self);
    }

    private void startListening(Object target) {
        listening = target;
        listenAt = host.now();
    }

    private boolean bindKey(Object target, int code) {
        boolean valid = KeySetting.isMouse(code) ? KeySetting.isValidMouse(code) : code != Keys.NONE && KeySetting.isValidKey(code);
        if (!valid) { reject(target, "Can’t bind that"); return false; }
        if (!isMenuKey(target) && code == cs().menuKey.get()) { reject(target, "That’s the Menu Key"); return false; }
        if (target instanceof Module m) m.setKey(code);
        else if (target instanceof KeySetting k) {
            if (!k.accepts(code)) { reject(target, "Keys only here"); return false; }
            k.set(code);
        }
        rejectRow = null;
        EvadeClient.config.save();
        return true;
    }

    private static void clearKey(Object target) {
        if (target instanceof Module m) m.setKey(Keys.NONE);
        else if (target instanceof KeySetting k) {
            if (isMenuKey(k)) k.reset(); else k.set(Keys.NONE);
        }
        EvadeClient.config.save();
    }

    private void reject(Object target, String why) {
        rejectRow = target;
        rejectAt = host.now();
        rejectMsg = why;
    }

    // ------------------------------------------------------------------ input (the host asks first)

    /** Whether a key capture or a text field is open (the Menu Key's release doesn't close the menu then). */
    public boolean busy() { return listening != null || editor != null || pick != null; }

    /** A click while a field is open or a key is being captured. Returns true when used. */
    public boolean preClick(double mx, double my, int button) {
        if (editor != null) {
            if (editor.contains(mx, my)) { editor.clickAt(host.kit(), mx); return true; }
            commit();
        }
        if (listening != null) {
            Object target = listening;
            if (button >= InputConstants.MOUSE_BUTTON_MIDDLE) {
                if (!acceptsMouse(target)) reject(target, "Keys only here");
                else if (bindKey(target, KeySetting.mouseCode(button))) listening = null;
                return true;
            }
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) clearKey(target);
            listening = null;
            return true;
        }
        // A right-click on a key chip clears it (the chip itself only handles the left button).
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            Kit k = host.kit();
            Module mod = host.selected() != null ? host.selected() : (host.page() == MenuPage.SETTINGS ? cs() : null);
            if (mod != null) for (Row r : rows) {
                if (r.kind != K_KEYBIND && !(r.item instanceof KeySetting)) continue;
                if (k.hovered("key:" + rowId(r.item, mod))) { clearKey(r.kind == K_KEYBIND ? mod : r.item); return true; }
            }
        }
        return false;
    }

    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (editor != null) { editor.key(input); return true; }
        if (pick != null && pickKey(input)) return true;
        if (listening != null) {
            if (key == InputConstants.KEY_ESCAPE) { listening = null; return true; }
            if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) { clearKey(listening); listening = null; return true; }
            if (bindKey(listening, key)) listening = null;
            return true;
        }
        return false;
    }

    public boolean charTyped(CharacterEvent input) {
        if (editor != null) { if (input.isAllowedChatCharacter()) editor.insert(input.codepointAsString()); return true; }
        if (pick != null && pick.id.equals(host.kit().popup())) {
            if (input.isAllowedChatCharacter() && pick.filter.length() < 40) { pick.filter.append(input.codepointAsString()); pick.cursor = 0; pick.scroll = 0; }
            return true;
        }
        return listening != null;
    }

    /** The wheel over a slider row steps it (Shift: 10 steps). */
    public boolean wheel(double amount, boolean shift) {
        // While the list picker is open the wheel scrolls it (the page stays put under the popup).
        if (pick != null && pick.id.equals(host.kit().popup())) { pickScroll(amount > 0 ? -1 : 1); return true; }
        double now = host.now();
        // A wheel gesture that started as list scrolling stays list scrolling, even when a slider slides under the
        // pointer mid-gesture: before, scrolling a long page nudged every slider it passed. The wheel only adjusts
        // a slider when the pointer is on its track and the list hasn't scrolled for a moment.
        boolean scrolling = now - listWheelAt < LIST_WHEEL_GRACE_MS;
        if (hoverSlider == null || editor != null || scrolling) {
            listWheelAt = now;
            return false;
        }
        NumberSetting n = hoverSlider;
        double step = n.getStep() > 0 ? n.getStep() : (n.getMax() - n.getMin()) / 100;
        if (!(step > 0)) return false;
        double delta = (amount > 0 ? 1 : -1) * (shift ? 10 : 1) * step;
        if (n.isLimited()) {
            // A server bounds this setting for now: get() is the bound, not your own value. Stepping outward can't
            // change what you see, so it leaves your saved value alone instead of overwriting it with the bound.
            double shown = n.get(), own = n.getOwn();
            if (shown != own && Math.signum(delta) == Math.signum(own - shown)) {
                if (now - capNoteAt > 3000) Notifications.push(n.getName(), "This server holds it at " + n.display() + " for now. Your own "
                        + plain(own) + " comes back when you leave.", false);
                capNoteAt = now;
                return true;
            }
            n.set(shown + delta);
        } else {
            n.set(n.get() + delta);
        }
        return true;
    }

    /** Leaving the page (or the menu): apply an open field, stop listening. */
    public void leave() {
        revealed = null;
        pick = null;
        commit();
        listening = null;
    }

    private void commit() {
        Editor e = editor;
        editor = null;
        if (e == null || e.text.equals(e.initial)) return;
        boolean applied = false;
        switch (e.target) {
            case NumberSetting n -> {
                try {
                    double d = Double.parseDouble(e.text.trim().replace(',', '.'));
                    if (Double.isFinite(d)) {
                        n.set(d);
                        applied = true;
                        if (d < n.getMin() || d > n.getMax())
                            Notifications.push(n.getName(), "Allowed " + net.evadeclient.util.Lang.fmt("{0} to {1}", plain(n.getMin()), plain(n.getMax())) + ": set to " + n.display(), false);
                    }
                } catch (NumberFormatException ignored) { }
            }
            case StringSetting st -> {
                String v = e.text.strip();
                if (!v.isEmpty()) { st.set(v.length() > e.max ? v.substring(0, e.max) : v); applied = true; }
            }
            default -> { }
        }
        if (applied) EvadeClient.config.save();
        else Notifications.push(e.target.getName(), "Not a valid value: kept " + e.target.display(), false);
    }

    /** A one-line text field opened on a row to type a number or a short text. Starts with everything selected. */
    private final class Editor {
        final Setting<?> target;
        final String initial;
        final int max;
        final IntPredicate allowed;
        String text;
        int caret, scroll;
        boolean all = true;
        double typedAt = host.now();
        int x1, y1, x2, y2;

        Editor(Setting<?> target, String initial, int max, IntPredicate allowed) {
            this.target = target;
            this.initial = initial;
            this.max = max;
            this.allowed = allowed;
            this.text = initial;
            this.caret = initial.length();
        }

        void draw(Kit k, int x1, int y1, int x2, int y2) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2;
            Paint.glow(k, x1, y1, x2, y2, Tokens.R_SM, 2, Theme.alpha(Tokens.A600, 0.35f));
            Paint.surface(k.ctx, x1, y1, x2, y2, Tokens.R_SM, Tokens.SUNKEN, 0, Float.NaN);
            Paint.ring(k.ctx, x1, y1, x2, y2, Tokens.R_SM, Tokens.A400, 1);
            float cy = (y1 + y2) / 2f;
            int caretPx = all ? 0 : k.width(text.substring(0, Math.min(caret, text.length())), Role.BODY);
            int room = Math.max(1, x2 - x1 - 12);
            scroll = Math.max(0, Math.min(scroll, caretPx));
            scroll = Math.max(scroll, caretPx - room);
            int tx = x1 + 6 - scroll;
            k.ctx.enableScissor(x1 + 2, y1, x2 - 2, y2);
            try {
                if (all && !text.isEmpty()) Paint.rect(k.ctx, tx - 1, cy - 6, tx + k.width(text, Role.BODY) + 1, cy + 6, 2, Theme.alpha(Tokens.A600, 0.45f));
                k.textCentredY(text, tx, cy, Tokens.N950, Role.BODY);
                boolean blink = Motion.level() == Motion.Level.OFF || Math.floorMod((long) Math.floor((host.now() - typedAt) / 530), 2L) == 0;
                if (!all && blink) Theme.fill(k.ctx, tx + caretPx, Math.round(cy - 5), tx + caretPx + 1, Math.round(cy + 5), Tokens.A400);
            } finally {
                k.ctx.disableScissor();
            }
        }

        boolean contains(double mx, double my) { return mx >= x1 && mx < x2 && my >= y1 && my < y2; }

        void clickAt(Kit k, double mx) {
            all = false;
            int tx = x1 + 6 - scroll, best = 0;
            double bestD = Double.MAX_VALUE;
            for (int i = 0; i <= text.length(); i++) {
                double d = Math.abs(tx + k.width(text.substring(0, i), Role.BODY) - mx);
                if (d < bestD) { bestD = d; best = i; }
            }
            caret = best;
            typedAt = host.now();
        }

        void insert(String s) {
            StringBuilder ok = new StringBuilder();
            s.codePoints().filter(allowed).forEach(ok::appendCodePoint);
            if (ok.isEmpty()) return;
            if (all) { text = ""; caret = 0; all = false; }
            String add = ok.toString();
            if (text.length() + add.length() > max) add = add.substring(0, Math.max(0, max - text.length()));
            text = text.substring(0, caret) + add + text.substring(caret);
            caret += add.length();
            typedAt = host.now();
        }

        void key(KeyEvent in) {
            int key = in.key();
            typedAt = host.now();
            if (in.isEscape()) { editor = null; return; }
            if (in.isConfirmation()) { commit(); return; }
            if (in.isSelectAll()) { all = true; return; }
            Minecraft mc = Minecraft.getInstance();
            if (in.isCopy() || in.isCut()) {
                mc.keyboardHandler.setClipboard(text);
                if (in.isCut()) { text = ""; caret = 0; all = false; }
                return;
            }
            if (in.isPaste()) { insert(net.evadeclient.gui.EvadeMenu.clean(mc.keyboardHandler.getClipboard())); return; }
            switch (key) {
                case InputConstants.KEY_BACKSPACE -> {
                    if (all) { text = ""; caret = 0; all = false; }
                    else if (caret > 0) {
                        int from = in.hasControlDownWithQuirk() ? 0 : caret - 1;
                        text = text.substring(0, from) + text.substring(caret);
                        caret = from;
                    }
                }
                case InputConstants.KEY_DELETE -> {
                    if (all) { text = ""; caret = 0; all = false; }
                    else if (caret < text.length()) text = text.substring(0, caret) + text.substring(caret + 1);
                }
                case InputConstants.KEY_LEFT -> { caret = all ? 0 : Math.max(0, caret - 1); all = false; }
                case InputConstants.KEY_RIGHT -> { caret = all ? text.length() : Math.min(text.length(), caret + 1); all = false; }
                case InputConstants.KEY_HOME -> { caret = 0; all = false; }
                case InputConstants.KEY_END -> { caret = text.length(); all = false; }
                default -> { }
            }
        }
    }

    private static void openHudEditor() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        mc.setScreen(new net.evadeclient.gui.HudEditorScreen(mc.screen));
    }
}
