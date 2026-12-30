package net.evadeclient.gui;

import net.evadeclient.util.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.SearchField;
import net.evadeclient.gui.menu.FriendsPage;
import net.evadeclient.gui.menu.MenuHistory;
import net.evadeclient.gui.menu.MenuHost;
import net.evadeclient.gui.menu.MenuPage;
import net.evadeclient.gui.menu.MenuScroll;
import net.evadeclient.gui.menu.MenuSidebar;
import net.evadeclient.gui.menu.ModsPage;
import net.evadeclient.gui.menu.ProfilesPage;
import net.evadeclient.gui.menu.SettingsPage;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Evade hub ("Obsidian", GUI 3.0): one glass window with a sidebar (pages, a tools grid and your account chip)
 * and a content area showing a module list (List, Cards or Compact), a module's settings, Profiles or Friends. Built
 * on the GUI kit ({@code gui/kit}): every control has hover, press and keyboard focus (Tab / Shift+Tab, Enter,
 * arrows), and every animation follows Client Settings › Animations (Full, Reduced, Off).
 *
 * <p>The window is laid out in design px (about 900 x 532) and drawn at the largest whole number of device px per
 * design px that fits, so it looks the same at GUI 2 and 3 and stays crisp at 4K. This class owns the window, its
 * open/close and page transitions, input routing and the state shared by the pages ({@code gui/menu/*}).
 */
public class EvadeMenu extends Screen implements MenuHost {
    private static MenuPage page = MenuPage.ALL;
    private static Module selected;
    /** Sort the module list A-Z instead of the curated order (kept for the session). */
    private static boolean sortAz;
    /** The list filter (All, On, Off, Favourites, Recently changed); kept while the menu is open, like the search. */
    private String filter = "All";
    /** The screen to go back to when the menu was opened from another one (the HUD editor's right-click). */
    private Screen returnTo;

    private final Kit kit = new Kit();
    private final MenuScroll scroll = new MenuScroll();
    /** The colour picker pop-over (opened from a colour row); it gets input before everything else. */
    public final ColorPicker picker = new ColorPicker();
    private final MenuSidebar sidebar = new MenuSidebar(this);
    private final ModsPage modsPage = new ModsPage(this);
    private final SettingsPage settingsPage = new SettingsPage(this);
    private final ProfilesPage profilesPage = new ProfilesPage(this);
    private final FriendsPage friendsPage = new FriendsPage(this);

    /** When the menu was last put on screen ({@link #clock} ms): the intro animation runs from here. */
    private double openedAt;
    /** When the close fade started ({@link #clock} ms), or -1 while the menu is open. */
    private double closingAt = -1;
    /** The close fade has played and the real close is queued (or done), so it is only queued once. */
    private boolean finishing;
    private static final long CLOCK_ORIGIN = System.nanoTime();
    /** The real animation clock: milliseconds since the client loaded, monotonic. */
    public static final java.util.function.DoubleSupplier SYSTEM_CLOCK = () -> (System.nanoTime() - CLOCK_ORIGIN) / 1e6;
    /** Milliseconds for animations (the menu's, Zoom's). Tests swap in a fixed-step clock and put
     *  {@link #SYSTEM_CLOCK} back after. */
    public static java.util.function.DoubleSupplier clock = SYSTEM_CLOCK;
    private double lastFrame = clock.getAsDouble();

    /** A modifier Menu Key (e.g. Right Shift) closes the menu when it is released, if nothing else was pressed,
     *  typed, clicked or scrolled meanwhile: Shift + letter types a capital and Shift + wheel steps by 10. */
    private boolean menuKeyDown, menuKeyUsed;
    /** The last input was a key (not the mouse): focus moves show their ring. */
    private boolean keyboard;
    /** The list's scroll when a module page opened: Back returns to it. */
    private double listScroll;

    /** When the content last changed page ({@link #clock} ms) and which way: +1 deeper, -1 back, 0 another page. */
    private double pageAt = -1e9;
    private int pageDir;

    /** Text fields of the pages (kit ids). */
    public static final String SEARCH = "search";

    // layout (design px, recomputed each frame)
    private int wx, wy, ww, wh;
    public static final int SIDEBAR_W = 184;
    private static final int DESIGN_W = 900, DESIGN_H = 532, COMPACT_W = 660, COMPACT_H = 400, RAIL_W = 52;
    /** Small windows (under 1.25 device px per design px at full size) get the compact layout: a smaller canvas
     *  drawn larger, an icon rail instead of the sidebar, no row descriptions, larger names. */
    private boolean compact;
    /** Window open: fade (dur.quick) while it grows from 97% and rises 10 px (dur.slow); close: 140 ms. */
    private static final double OPEN_FADE_MS = Motion.DUR_QUICK, OPEN_MOVE_MS = Motion.DUR_SLOW, CLOSE_MS = Motion.DUR_FAST;

    public EvadeMenu() {
        super(Component.literal("Evade"));
        selected = null; // opening the menu always starts on the list, not wherever it was last
        MenuHistory.rebase(); // changes made in game since (keybind toggles) are not menu steps
    }

    /** Test hook: jump the menu straight to the Profiles page. */
    public static void openProfilesForTest() { page = MenuPage.PROFILES; selected = null; }

    /** Test hook: jump straight to a page. */
    public static void openPageForTest(MenuPage p) { page = p; selected = null; }

    /** Test hook: back to the All mods page (what a fresh menu shows). */
    public static void openAllForTest() { page = MenuPage.ALL; selected = null; sortAz = false; }

    /** Test hook: the kit id with keyboard focus, or null. */
    public String focusedForTest() { return kit.focused(); }

    /** Test hook: type {@code q} into the search box. */
    public void searchForTest(String q) { SearchField.set(kit, SEARCH, q); scroll.reset(); }
    /** The page the menu shows (tests). */
    public static MenuPage pageForTest() { return selected != null ? null : page; }

    /** Test hook: jump to the Friends page, on a tab (0 Friends, 1 Requests, 2 Party, 3 Chat, 4 Settings). */
    public static void openFriendsForTest(int tab) {
        page = MenuPage.FRIENDS;
        selected = null;
        FriendsPage.setTab(tab);
    }

    /** Open the menu, optionally straight onto a module's settings page. */
    public static EvadeMenu open(Module select) { return open(select, null); }

    /** Open the menu on a module page from another screen: Escape (or Back) there returns to {@code returnTo}. */
    public static EvadeMenu open(Module select, Screen returnTo) {
        EvadeMenu menu = new EvadeMenu();
        if (select != null) selected = select;
        menu.returnTo = returnTo;
        return menu;
    }

    /** Each time the menu is put on screen: the intro starts here (a resize runs init again, not this). */
    @Override
    public void added() {
        super.added();
        openedAt = clock.getAsDouble();
        lastFrame = openedAt;
        closingAt = -1;
        finishing = false;
        if (selected != null) { pageAt = openedAt; pageDir = 1; }
    }

    private ClientSettings settings() { return EvadeClient.modules.get(ClientSettings.class); }

    private static Motion.Level level() { return Motion.level(); }

    // ------------------------------------------------------------------ MenuHost

    @Override public Kit kit() { return kit; }
    /** Tests: GUI units per menu unit (a hit's menu coordinates times this are GUI coordinates). */
    public float viewScaleForTest() { return vs; }
    @Override public MenuScroll scroll() { return scroll; }
    @Override public double now() { return clock.getAsDouble(); }
    @Override public int cx() { return wx + sbw() + (compact ? 14 : 20); }
    @Override public int cw() { return ww - sbw() - (compact ? 28 : 40); }
    @Override public boolean compactLayout() { return compact; }

    /** The sidebar's width: the full sidebar, or the icon rail in the compact layout. */
    private int sbw() { return compact ? RAIL_W : SIDEBAR_W; }
    @Override public int top() { return wy + 14; }
    @Override public int cy() { return wy + 92; }
    @Override public int ch() { return wy + wh - 10 - cy(); }
    @Override public int headerRight() { return closeX() - 8; }
    @Override public MenuPage page() { return page; }
    @Override public Module selected() { return selected; }
    @Override public String search() { return SearchField.text(kit, SEARCH); }
    @Override public String filter() { return filter; }
    @Override
    public void filter(String f) {
        if (f.equals(filter)) return;
        if (f.equals(ModsPage.RECENT)) recent = readRecent();
        filter = f;
        scroll.reset();
    }

    /** The mods changed lately, newest first: read when the filter is picked, so the list holds still while you use it. */
    private List<Module> recent = List.of();
    @Override public List<Module> recent() { return recent; }

    /** From the settings history of the profile in use (switched on or off, a setting, a key or a HUD position). */
    private static List<Module> readRecent() {
        EvadeClient.config.save(); // so what was just switched counts
        java.util.LinkedHashSet<Module> out = new java.util.LinkedHashSet<>();
        for (var c : EvadeClient.config.history.changes(EvadeClient.profiles.active())) {
            Module m = EvadeClient.modules.get(c.module());
            if (m != null && m.getCategory() != Category.CLIENT) out.add(m);
        }
        return new ArrayList<>(out);
    }
    @Override public boolean sortAz() { return sortAz; }
    @Override public void sortAz(boolean on) { if (on != sortAz) { sortAz = on; scroll.reset(); } }
    @Override public ColorPicker picker() { return picker; }

    @Override
    public void openPicker(ColorSetting c, int x, int y) {
        picker.open(c, x, y);
    }

    private int closeX() { return wx + ww - 16 - 20; }

    /** Performance & Settings shows the Performance mod's settings instead of the client's own (kept for the session). */
    private static boolean performance;
    @Override public boolean performanceTab() { return performance; }

    @Override
    public void performanceTab(boolean on) {
        if (on == performance) return;
        settingsPage.leave();
        performance = on;
        pageChanged(on ? 1 : -1);
        scroll.reset();
    }

    private static Module performanceMod() { return EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class); }

    // ------------------------------------------------------------------ text cache

    private final Map<String, String> fitCache = new HashMap<>();
    private boolean fitSmooth;

    @Override
    public String fit(String s, Role r, int max) {
        if (s == null) return "";
        if (fitSmooth != kit.smooth || fitCache.size() > 4000) { fitCache.clear(); fitSmooth = kit.smooth; }
        String key = r.ordinal() + ":" + max + ":" + s;
        String v = fitCache.get(key);
        if (v == null) {
            v = kit.ellipsize(s, r, max);
            fitCache.put(key, v);
        }
        return v;
    }

    // ------------------------------------------------------------------ modules

    @Override
    public List<Module> modulesFor(MenuPage p, String filter) {
        List<Module> out = new ArrayList<>();
        String f = filter.toLowerCase(Locale.ROOT);
        for (Module mod : EvadeClient.modules.all()) {
            if (mod.getCategory() == Category.CLIENT) continue;
            if (!p.lists(mod)) continue;
            if (p == MenuPage.PINNED && !net.evadeclient.config.MenuState.isPinned(mod)) continue;
            if (!f.isBlank() && !matches(mod, f)) continue;
            out.add(mod);
        }
        if (p == MenuPage.PVP) out.sort(java.util.Comparator.comparingInt(MenuPage::fightingOrder));
        return out;
    }

    /** Search: every word must be found in the mod's name, description, category or its settings (see
     *  {@link net.evadeclient.gui.menu.MenuSearch}; synonyms count, and typos are forgiven when nothing matches). */
    private static boolean matches(Module mod, String f) {
        return net.evadeclient.gui.menu.MenuSearch.matches(mod, f);
    }

    /** The page whose modules the list shows: a search looks through every category. */
    private MenuPage listPage() { return search().isBlank() ? page : MenuPage.ALL; }

    /** Modules to show, after the search box, the filter and the A-Z sort. */
    @Override
    public List<Module> visibleModules() {
        List<Module> list = modulesFor(listPage(), search());
        switch (filter) {
            case "On" -> list.removeIf(mod -> !mod.isEnabled());
            case "Off" -> list.removeIf(Module::isEnabled);
            case ModsPage.FAVOURITES -> list.removeIf(mod -> !net.evadeclient.config.MenuState.isPinned(mod));
            case ModsPage.RECENT -> { list.retainAll(recent); if (search().isBlank()) list.sort(Comparator.comparingInt(recent::indexOf)); return list; }
            default -> { }
        }
        if (sortAz) list.sort(Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER));
        else if (!search().isBlank()) list = net.evadeclient.gui.menu.MenuSearch.rank(list, search()); // best match first
        return list;
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        settings().applyTheme();
        Tokens.refresh();
        stepPeek();
        // Peeking shows the game as it is: no blur (it can't fade) and the scrim fades out with the window.
        if (settings().blur.get() && !peeking() && settingsPage.seeThrough() == null) super.renderBackground(ctx, mouseX, mouseY, delta);
        // The scrim fades with the window (the vanilla blur can't fade: it is on or off).
        float a = windowState(clock.getAsDouble()).alpha() * (1f - peekA);
        if (a > 0.004f) Paint.scrim(ctx, width, height, a);
    }

    // ---- Peek: hide the menu to see a change in the game (hold Alt, or the Peek button until a click or key)
    private boolean peekHeld, peekLatched;
    private float peekA;
    private long peekFrame = System.nanoTime();

    private boolean peeking() { return peekHeld || peekLatched; }

    /** Whether the menu is hidden for a look at the game (tests). */
    public boolean peekingForTest() { return peeking(); }

    /** The atlas scale (quarters) the menu's text was last drawn at. */
    private int menuDrawQ;
    public int drawQForTest() { return menuDrawQ; }

    /** The settings page (the list picker's test hooks). */
    public SettingsPage settingsForTest() { return settingsPage; }

    @Override
    public void peek() {
        if (minecraft == null || minecraft.level == null) return;
        peekLatched = true;
    }

    private void stepPeek() {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - peekFrame) / 1e9f);
        peekFrame = now;
        // Alt let go while the window lost focus (Alt+Tab): stop peeking.
        if (peekHeld && !Keys.keyDown(InputConstants.KEY_LALT) && !Keys.keyDown(InputConstants.KEY_RALT)) peekHeld = false;
        // Live Preview: dragging a visual mod's slider fades the menu to a ghost so the game shows the change.
        float target = peeking() ? 1f : settingsPage.seeThrough() != null ? SEE_THROUGH : 0f;
        if (level() == Motion.Level.OFF) peekA = target;
        else peekA += (target - peekA) * Math.min(1f, dt * 18f);
        if (Math.abs(peekA - target) < 0.01f) peekA = target;
    }

    /** How far the menu fades while a Live Preview slider is dragged (0.88: the menu is a faint ghost). */
    static final float SEE_THROUGH = 0.88f;

    /** Whether the menu is see-through for a Live Preview drag (tests). */
    public boolean seeThroughForTest() { return settingsPage.seeThrough() != null; }

    /** The Live Preview pill: the setting being dragged and its value, above the hotbar, fully opaque. */
    private void drawDragPill(GuiGraphics ctx) {
        var n = settingsPage.seeThrough();
        if (n == null || peekA < 0.05f) return;
        float f = Theme.fade;
        Theme.fade = f * Math.min(1f, peekA / SEE_THROUGH);
        try {
            String name = net.evadeclient.util.Lang.tr(net.evadeclient.gui.menu.SettingsPage.sentence(n.getName()));
            String v = n.display(), tail = "let go to come back";
            int nw = kit.width(name, Role.SMALL), vw = kit.width(v, Role.LABEL), tw = kit.width(tail, Role.SMALL);
            int pw = nw + vw + tw + 64, px = (width - pw) / 2, py = height - Math.round(64 / vs) - 26;
            Paint.surface(ctx, px, py, px + pw, py + 26, 13, Tokens.E4, 0, Float.NaN);
            Paint.rect(ctx, px + 12, py + 11, px + 16, py + 15, 2, Tokens.A500);
            kit.textCentredY(name, px + 22, py + 13, Tokens.N900, Role.SMALL);
            kit.textCentredY(v, px + 30 + nw, py + 13, Tokens.N950, Role.LABEL);
            kit.textCentredY("·  " + tail, px + 38 + nw + vw, py + 13, Tokens.N700, Role.SMALL);
        } finally {
            Theme.fade = f;
        }
    }

    private void drawPeekPill(GuiGraphics ctx) {
        if (peekA < 0.02f) return;
        float f = Theme.fade;
        Theme.fade = f * peekA;
        try {
            String s = peekHeld ? "Showing the game  ·  let go of Alt to come back" : "Showing the game  ·  click or press any key to come back";
            // Just above the hotbar and hearts (about 60 GUI px from the bottom), clear of top-corner HUD widgets.
            int tw = kit.width(s, Role.SMALL), pw = tw + 28, px = (width - pw) / 2, py = height - Math.round(64 / vs) - 26;
            Paint.surface(ctx, px, py, px + pw, py + 26, 13, Tokens.E4, 0, Float.NaN);
            Paint.rect(ctx, px + 12, py + 11, px + 16, py + 15, 2, Tokens.A500);
            kit.textCentredY(s, px + 22, py + 13, Tokens.N900, Role.SMALL);
        } finally {
            Theme.fade = f;
        }
    }

    /** How the whole window looks this frame: opacity, scale about the screen centre, and offset below its place. */
    private record WindowState(float alpha, float scale, float dy) {}

    private static final WindowState AT_REST = new WindowState(1f, 1f, 0f);
    private WindowState closeFrom = AT_REST;

    /**
     * The window's open or close animation at {@code now}. Full: fades in over 160 ms while it grows from 97% and
     * rises 10 px over 240 ms (easeOutBack: it settles from just past full size); closes in 140 ms, shrinking 1.5% and sinking 6 px (ease.exit). Reduced:
     * the same fades with no movement. Off: simply there.
     */
    private WindowState windowState(double now) {
        boolean full = level() == Motion.Level.FULL;
        if (closingAt >= 0) {
            if (now < closingAt && !finishing) closingAt = now;
            float c = finishing ? 1f : Motion.exit(Motion.clamp01((float) ((now - closingAt) / CLOSE_MS)));
            WindowState f = closeFrom;
            return full ? new WindowState(f.alpha() * (1f - c), f.scale() + (0.985f - f.scale()) * c, f.dy() + (6f - f.dy()) * c)
                    : new WindowState(f.alpha() * (1f - c), 1f, 0f);
        }
        if (level() == Motion.Level.OFF) return AT_REST;
        if (now < openedAt) openedAt = now - OPEN_MOVE_MS;
        float a = Motion.standard(Motion.clamp01((float) ((now - openedAt) / Math.min(OPEN_FADE_MS, Motion.duration((int) OPEN_FADE_MS)))));
        if (!full) return a >= 1f ? AT_REST : new WindowState(a, 1f, 0f);
        float p = Motion.outBack(Motion.clamp01((float) ((now - openedAt) / OPEN_MOVE_MS)));
        return now - openedAt >= OPEN_MOVE_MS && a >= 1f ? AT_REST : new WindowState(a, 0.97f + 0.03f * p, (1f - p) * 10f);
    }

    // ---- fitting the screen: menu units to GUI units, and screen pixels per menu pixel
    private float vs = 1f;
    private double menuPx = 2;

    private void updateScale() {
        if (minecraft == null) { vs = 1f; return; }
        var win = minecraft.getWindow();
        double gs = Math.max(1, win.getGuiScale());
        double fw = win.getWidth(), fh = win.getHeight();
        double fit = Math.min(fw / DESIGN_W, fh / DESIGN_H);
        // The full layout down to 1.25 dpx/dp (1280x720 and 1366x768 keep the sidebar and descriptions); only
        // smaller windows switch to the compact rail.
        compact = fit < 1.25;
        if (compact) fit = Math.min(fw / COMPACT_W, fh / COMPACT_H);
        // Decision 8 (CRITIQUE3): the largest whole number of device px per design px that fits, whatever the GUI
        // scale (GUI 1 at 1080p no longer draws a postage stamp at 1 dpx/dp). The compact layout also takes half
        // steps from 1.5, so a 1366x768 window gets 1.5 dpx/dp instead of falling back to 1.
        double k = fit >= 1 ? Math.floor(fit) : fit;
        if (compact && fit >= 1.5) k = Math.max(k, Math.floor(fit * 2) / 2);
        if (!compact && fit < 2) k = Math.floor(fit * 4) / 4; // quarter steps between 1.25 and 2
        vs = (float) (k / gs);
        menuPx = k;
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        updateScale();
        int realW = width, realH = height;
        width = Math.round(realW / vs);
        height = Math.round(realH / vs);
        var mm = ctx.pose();
        mm.pushMatrix();
        mm.scale(vs, vs);
        UiFont.designG = Math.max(UiFont.MIN_G, Math.min(UiFont.MAX_G, (int) Math.ceil(menuPx - 0.01)));
        try {
            int hx = picker.isOpen() || peeking() ? -10000 : (int) Math.floor(mouseX / vs), hy = picker.isOpen() || peeking() ? -10000 : (int) Math.floor(mouseY / vs);
            if (peekA < 0.99f) {
                float f = Theme.fade;
                Theme.fade = f * (1f - peekA);
                try { renderMenu(ctx, hx, hy); } finally { Theme.fade = f; }
                menuDrawQ = UiFont.lastDrawQ;
                // (No second kit frame here: that would replace the menu's hit list mid-drag. The kit still holds ctx.)
                if (settingsPage.seeThrough() != null) drawDragPill(ctx);
            } else {
                kit.begin(ctx, -10000, -10000);
                drawPeekPill(ctx);
                kit.end();
            }
            // The colour picker lives in the same design units, so it scales and stays crisp with the menu.
            picker.setScale(vs);
            picker.render(ctx, (int) Math.floor(mouseX / vs), (int) Math.floor(mouseY / vs), width, height);
        } finally {
            UiFont.designG = 0;
            mm.popMatrix();
            width = realW;
            height = realH;
        }
    }

    private void renderMenu(GuiGraphics ctx, int mouseX, int mouseY) {
        MenuHistory.tick();
        double now = clock.getAsDouble();
        float dt = (float) Math.max(0, Math.min(0.1, (now - lastFrame) / 1000));
        lastFrame = now;
        scroll.frame(dt);

        ww = compact ? Math.min(width - 12, 648) : Math.min(width - 20, 880);
        wh = compact ? Math.min(height - 8, 392) : Math.min(height - 12, 520);
        wx = (width - ww) / 2;
        wy = (height - wh) / 2;
        // Toasts dock at the bottom of the window while the menu is open, so they never cover the page title or a
        // header control (CRITIQUE6: they sat on the View control; then on the list's first row under the header).
        Notifications.screenTopInset = Math.round((wy + 84) * vs);
        Notifications.screenRightInset = Math.round((wx + ww) * vs); // and inside the window's right edge
        Notifications.screenBottomInset = Math.round((wy + wh) * vs); // docked at the bottom of the window

        WindowState ws = windowState(now);
        var m = ctx.pose();
        float base = Theme.fade;
        kit.boundsW = width;
        kit.boundsH = height;
        kit.begin(ctx, mouseX, mouseY);
        // A popover (the colour picker) pushes the window back a little (spec 4.7).
        float push = kit.anim("pushback", picker.isOpen() ? 1f : 0f, Motion.SMOOTH);
        m.pushMatrix();
        try {
            m.translate(width / 2f, height / 2f + Theme.snap(ctx, ws.dy()));
            // (The push-back is a dim only: scaling the window would minify its text off the pixel grid.)
            float sc = ws.scale();
            m.scale(sc, sc);
            m.translate(-width / 2f, -height / 2f);
            Theme.fade = base * ws.alpha();
            drawWindow(ctx, mouseX, mouseY);
            sidebar.render(kit, wx, wy, sbw(), wh, compact);

            float pt = pageProgress(now);
            float pageBase = Theme.fade;
            boolean moving = pt < 1f;
            if (moving) {
                Theme.fade = pageBase * pt;
                m.pushMatrix();
                if (level() == Motion.Level.FULL) {
                    float from = pageDir > 0 ? 24f : pageDir < 0 ? -16f : 0f;
                    m.translate(Theme.snap(ctx, from * (1f - pt)), pageDir == 0 ? Theme.snap(ctx, (1f - pt) * 6f) : 0f);
                }
            }
            try {
                if (selected != null) settingsPage.render(kit, selected, true);
                else if (page == MenuPage.SETTINGS) settingsPage.render(kit, performance ? performanceMod() : settings(), false);
                else if (page == MenuPage.PROFILES) profilesPage.render(kit);
                else if (page == MenuPage.FRIENDS) friendsPage.render(kit);
                else modsPage.render(kit);
            } finally {
                if (moving) {
                    m.popMatrix();
                    Theme.fade = pageBase;
                }
            }
            Button.icon(kit, "close", closeX(), top() + 4, 24, "close", "Close", true, this::onClose);
            kit.end();
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
        if (closingAt >= 0 && !finishing && now - closingAt >= CLOSE_MS) queueFinishClose();
    }

    /**
     * The window: e1 with its ambient and contact shadows, a specular rim that follows the cursor, the darker
     * sidebar plate and the hairline between them.
     */
    private void drawWindow(GuiGraphics ctx, int mouseX, int mouseY) {
        int x2 = wx + ww, y2 = wy + wh;
        // Evade Glass, edge only (WINDOW): a narrow lip bends the world at the rim; the content area is near solid.
        if (net.evadeclient.render.ui.Glass.on())
            Paint.glass(ctx, wx, wy, x2, y2, Tokens.R_LG, net.evadeclient.gui.kit.GlassStyle.WINDOW, 0, mouseX, mouseY, 0, 0);
        else Paint.surface(ctx, wx, wy, x2, y2, Tokens.R_LG, Tokens.E1, 0, Math.max(0, Math.min(ww, mouseX - wx)));
        int sx2 = wx + sbw();
        int plate = Tokens.light ? Tokens.N50 : Theme.alpha(Tokens.N0, Tokens.reduceTransparency ? 0.45f : 0.32f);
        if (Paint.gpu()) {
            // With glass the plate keeps clear of the window's lensing lip (concentric: radius minus the inset), so the
            // rim bends the world all the way round.
            float gi = 0.5f; // the window is solid now (glass only on the showpieces)
            UiShape.shape(wx + gi, wy + gi, sx2, y2 - gi).radii(Math.max(2f, Tokens.R_LG - gi), 0, 0, Math.max(2f, Tokens.R_LG - gi))
                    .vertical(plate, Tokens.light ? Tokens.N50 : Theme.alpha(Tokens.N0, Tokens.reduceTransparency ? 0.5f : 0.40f)).draw(ctx);
            float px = 1f / Theme.deviceScale(ctx);
            UiShape.shape(sx2, wy + 10, sx2 + px, y2 - 10).mirror(Theme.alpha(Tokens.LINE, 0.07f), Tokens.LINE & 0xFFFFFF, false, 0.35f).draw(ctx);
        } else {
            Theme.round(ctx, wx + 1, wy + 1, sx2, y2 - 1, plate, Math.round(Tokens.R_LG - 1), Theme.TL | Theme.BL);
            Theme.fill(ctx, sx2, wy + 1, sx2 + 1, y2 - 1, Theme.alpha(Tokens.LINE, 0.06f));
        }
    }

    /** How far the page's fade-through is: 0 just changed, 1 at rest (dur.base, ease.standard; Off: 1). */
    private float pageProgress(double now) {
        int d = Motion.duration(Motion.DUR_BASE);
        if (d <= 0) return 1f;
        if (now < pageAt) pageAt = now - d;
        return Motion.standard(Motion.clamp01((float) ((now - pageAt) / d)));
    }

    @Override
    public void pageChanged(int dir) {
        pageAt = clock.getAsDouble();
        pageDir = dir;
    }

    // ------------------------------------------------------------------ input

    /** The close fade is playing: input is swallowed (a close is never reversed). */
    private boolean closing() { return closingAt >= 0 || finishing; }

    private double dx(double x) { return x / vs; }
    private double dy(double y) { return y / vs; }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (closing()) return true;
        if (picker.isOpen()) return picker.mouseClicked(dx(click.x()), dy(click.y()), click.button());
        if (peekLatched) { peekLatched = false; return true; }
        if (menuKeyDown) menuKeyUsed = true;
        keyboard = false;
        double mx = dx(click.x()), my = dy(click.y());
        int button = click.button();
        if (settingsPage.preClick(mx, my, button)) return true;
        kit.mouseClicked(mx, my, button);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        picker.mouseReleased();
        kit.mouseReleased(dx(click.x()), dy(click.y()), click.button());
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double ddx, double ddy) {
        if (closing()) return true;
        if (picker.isOpen()) return picker.mouseDragged(dx(click.x()), dy(click.y()));
        kit.mouseDragged(dx(click.x()), dy(click.y()), click.button());
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        if (closing() || picker.isOpen()) return true;
        if (menuKeyDown) menuKeyUsed = true;
        double mx = dx(mouseX), my = dy(mouseY);
        double amount = v != 0 ? v : h; // Shift + wheel arrives as horizontal scrolling on macOS
        if (amount == 0) return true;
        if (mx >= wx && mx < wx + sbw()) { sidebar.wheel(amount); return true; }
        if (selected != null || page == MenuPage.SETTINGS) {
            if (settingsPage.wheel(amount, minecraft != null && minecraft.hasShiftDown())) return true;
        }
        if (kit.mouseScrolled(mx, my, amount)) return true;
        scroll.wheel(v);
        return true;
    }

    /** The id of the focused text field, or null. */
    private String typingIn() {
        for (String id : new String[]{SEARCH, ProfilesPage.FIELD, FriendsPage.ADD, FriendsPage.CHAT})
            if (kit.isFocused(id)) return id;
        return null;
    }

    private boolean onListPage() { return selected == null && page.isList(); }

    /** Ctrl+Z / Ctrl+Y: step back or forward through what was changed in the menu, with a toast that says what. */
    public void undoRedo(boolean forward) {
        String what = forward ? MenuHistory.redo() : MenuHistory.undo();
        if (what == null) {
            Notifications.push(forward ? "Nothing to redo" : "Nothing to undo", forward ? "Ctrl+Z steps back through your changes" : "Changes you make in this menu can be undone with Ctrl+Z",
                    Notifications.Level.INFO, 2500);
            return;
        }
        Notifications.push(forward ? "Redone" : "Undone", what, Notifications.Level.INFO, 4000,
                List.of(new Notifications.Action(forward ? "Undo" : "Redo", () -> undoRedo(!forward))));
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (closing()) return true;
        if (picker.isOpen()) return picker.keyPressed(input);
        int key = input.key();
        if (peekLatched) { peekLatched = false; return true; }
        if ((key == InputConstants.KEY_LALT || key == InputConstants.KEY_RALT) && typingIn() == null && kit.popup() == null
                && minecraft != null && minecraft.level != null) {
            peekHeld = true;
            return true;
        }
        keyboard = true;
        if (settingsPage.keyPressed(input)) return true;
        if (key == InputConstants.KEY_Z || key == InputConstants.KEY_Y) {
            boolean ctrl = input.hasControlDownWithQuirk() || (minecraft != null && minecraft.hasControlDown());
            boolean shift = input.hasShiftDown() || (minecraft != null && minecraft.hasShiftDown());
            // The search box has no undo of its own, so Ctrl+Z there still steps back through settings.
            String t = typingIn();
            if (ctrl && (t == null || t.equals(SEARCH)) && kit.popup() == null) {
                undoRedo(key == InputConstants.KEY_Y || shift);
                return true;
            }
        }
        int menuKey = settings().menuKey.get();
        if (menuKeyDown && key != menuKey) menuKeyUsed = true;
        if (key == InputConstants.KEY_F && Keys.ctrl(input.modifiers())) {
            // Ctrl+F (Cmd+F): jump to the search box from anywhere in the menu.
            returnTo = null;
            if (selected != null) back();
            if (!page.isList()) { pageChanged(0); page = MenuPage.ALL; scroll.reset(); }
            kit.focus(SEARCH, false);
            kit.selectAll(SEARCH); // like a browser: the old search is selected, so typing starts a new one
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            if (kit.popup() != null) return kit.keyPressed(key, input.modifiers());
            String t = typingIn();
            if (t != null) {
                if (!SearchField.text(kit, t).isEmpty()) {
                    SearchField.set(kit, t, "");
                    if (t.equals(SEARCH)) scroll.reset();
                } else {
                    kit.focus(null, false);
                }
                return true;
            }
            if (selected != null) { leaveModulePage(); return true; }
            if (onListPage() && !search().isEmpty()) { SearchField.set(kit, SEARCH, ""); scroll.reset(); return true; }
            onClose();
            return true;
        }
        boolean enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
        String typing = typingIn();
        if (enter && typing != null) {
            switch (typing) {
                case SEARCH -> {
                    // Enter toggles the module when the search has narrowed the list down to one.
                    List<Module> vis = visibleModules();
                    if (vis.size() == 1) vis.get(0).toggle();
                }
                case ProfilesPage.FIELD -> profilesPage.create();
                default -> friendsPage.submit();
            }
            return true;
        }
        if (input.isPaste() && typing == null && !(selected != null || page == MenuPage.SETTINGS)) {
            String clip = minecraft != null ? clean(minecraft.keyboardHandler.getClipboard()) : "";
            String target = fieldFor();
            if (target != null) {
                kit.focus(target, false);
                SearchField.set(kit, target, SearchField.text(kit, target) + clip);
                sanitize();
                if (target.equals(SEARCH)) scroll.reset();
            }
            return true;
        }
        // Backspace / Delete with the box unfocused (after a click on the list) still edit the search, as typing
        // does; before, they did nothing and only Escape cleared it.
        if (typing == null && (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE)) {
            String target = fieldFor();
            if (target != null && !SearchField.text(kit, target).isEmpty()) {
                kit.focus(target, false);
                typing = target;
            }
        }
        String before = typing == null ? null : SearchField.text(kit, typing);
        if (kit.keyPressed(key, input.modifiers())) {
            if (typing != null && !before.equals(SearchField.text(kit, typing))) { sanitize(); if (typing.equals(SEARCH)) scroll.reset(); }
            return true;
        }
        if (onListPage() && modsPage.keyNav(key)) return true;
        double to = switch (key) {
            case InputConstants.KEY_PAGEUP -> scroll.target - ch();
            case InputConstants.KEY_PAGEDOWN -> scroll.target + ch();
            case InputConstants.KEY_HOME -> 0;
            case InputConstants.KEY_END -> scroll.max();
            default -> Double.NaN;
        };
        if (!Double.isNaN(to)) { scroll.to(to); return true; }
        if (key == menuKey) {
            boolean typingNow = typing != null;
            if (isModifier(key)) {
                if (!menuKeyDown) {
                    menuKeyDown = true;
                    menuKeyUsed = typingNow;
                }
                return true;
            }
            if (!typingNow && page != MenuPage.PROFILES && page != MenuPage.FRIENDS) { onClose(); return true; }
        }
        return super.keyPressed(input);
    }

    /** Where unfocused typing goes on this page (the search on lists, the name field on Profiles, ...). */
    private String fieldFor() {
        if (selected != null || page == MenuPage.SETTINGS) return null;
        if (page == MenuPage.PROFILES) return ProfilesPage.FIELD;
        if (page == MenuPage.FRIENDS) return FriendsPage.field();
        return SEARCH;
    }

    /** Keep the fields within their limits (names: letters, digits, underscores; lengths). */
    private void sanitize() {
        cap(SEARCH, 32, null);
        cap(ProfilesPage.FIELD, 24, null);
        cap(FriendsPage.ADD, 16, "[^A-Za-z0-9_]");
        cap(FriendsPage.CHAT, net.evadeclient.social.SocialChat.MAX_CHARS, null);
    }

    private void cap(String id, int max, String strip) {
        String s = SearchField.text(kit, id), t = strip == null ? s : s.replaceAll(strip, "");
        if (t.length() > max) t = t.substring(0, max);
        if (!t.equals(s)) SearchField.set(kit, id, t);
    }

    @Override
    public boolean keyReleased(KeyEvent input) {
        if (closing()) return true;
        if (input.key() == InputConstants.KEY_LALT || input.key() == InputConstants.KEY_RALT) peekHeld = false;
        if (menuKeyDown && input.key() == settings().menuKey.get()) {
            menuKeyDown = false;
            if (!menuKeyUsed && !settingsPage.busy()) onClose();
            return true;
        }
        return super.keyReleased(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (closing()) return true;
        if (picker.isOpen()) return picker.charTyped(input);
        if (menuKeyDown) menuKeyUsed = true;
        if (settingsPage.charTyped(input)) return true;
        if (!input.isAllowedChatCharacter()) return false;
        String typing = typingIn();
        if (typing == null) {
            typing = fieldFor();
            if (typing == null) return false;
            if (typing.equals(FriendsPage.ADD) && !FriendsPage.friendsOn()) return true;
            kit.focus(typing, false);
        }
        kit.charTyped(input.codepoint());
        sanitize();
        if (typing.equals(SEARCH)) scroll.reset();
        return true;
    }

    private static boolean isModifier(int key) {
        return Keys.isModifier(key);
    }

    /** Clipboard text as one line of valid characters. */
    public static String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        s.codePoints().forEach(cp -> {
            if (cp == '\n' || cp == '\r' || cp == '\t') b.append(' ');
            else if (StringUtil.isAllowedChatCharacter(cp)) b.appendCodePoint(cp);
        });
        return b.toString().replaceAll(" {2,}", " ").strip();
    }

    // ------------------------------------------------------------------ navigation

    @Override
    public void openModule(Module mod) {
        net.evadeclient.config.MenuState.markSeen(mod);
        settingsPage.leave();
        if (mod != selected) pageChanged(1);
        if (selected == null) listScroll = scroll.pos;
        selected = mod;
        scroll.reset();
    }

    /** Open the page that holds {@code st} (its mod's page, or Settings for Client Settings) and point at it. */
    @Override
    public void openSetting(Module mod, Setting<?> st) {
        if (mod.getCategory() == net.evadeclient.module.Category.CLIENT) { performance = false; go(MenuPage.SETTINGS); }
        else openModule(mod);
        settingsPage.reveal(st, keyboard);
    }

    @Override
    public void go(MenuPage p) {
        settingsPage.leave();
        if (p != page || selected != null || !search().isEmpty() || scroll.target != 0 || scroll.pos >= 0.5) pageChanged(0);
        if (p == MenuPage.FRIENDS && p != page) net.evadeclient.social.SocialClient.refresh();
        page = p;
        selected = null;
        returnTo = null;
        SearchField.set(kit, SEARCH, "");
        if (kit.focused() != null && kit.focused().equals(SEARCH)) kit.focus(null, false);
        profilesPage.reset();
        friendsPage.reset();
        scroll.reset();
    }

    private void back() {
        settingsPage.leave();
        Module was = selected;
        if (selected != null) pageChanged(-1);
        selected = null;
        scroll.reset();
        // Keyboard users land back on the gear they came in from.
        if (was != null) modsPage.returnFocus(was, keyboard, listScroll);
    }

    @Override
    public void leaveModulePage() {
        if (returnTo != null && minecraft != null) {
            settingsPage.leave();
            EvadeClient.config.save();
            Screen to = returnTo;
            returnTo = null;
            minecraft.setScreen(to);
            return;
        }
        back();
    }

    /** Open the HUD editor over the menu (it comes back here). */
    public void editHud() {
        returnTo = null;
        if (minecraft != null) minecraft.setScreen(new HudEditorScreen(this));
    }

    /** Escape, the Menu Key or the close button: the window fades out first (unless Animations is Off). */
    @Override
    public void onClose() {
        if (level() != Motion.Level.OFF && closingAt < 0 && !finishing) {
            settingsPage.leave();
            double now = clock.getAsDouble();
            closeFrom = windowState(now);
            closingAt = now;
            return;
        }
        finishClose();
    }

    private void queueFinishClose() {
        finishing = true;
        double at = closingAt;
        if (minecraft != null) minecraft.schedule(() -> { if (closingAt == at) finishClose(); });
        else finishClose();
    }

    /** Close for real: save, then leave for the screen the menu came from, or the game. */
    private void finishClose() {
        finishing = true;
        closingAt = -1;
        settingsPage.leave();
        EvadeClient.config.save();
        if (minecraft == null || minecraft.screen != this) return;
        if (returnTo != null) {
            Screen to = returnTo;
            returnTo = null;
            minecraft.setScreen(to);
            return;
        }
        super.onClose();
    }

    @Override
    public void tick() {
        super.tick();
        if (closingAt >= 0 && clock.getAsDouble() - closingAt >= CLOSE_MS + 250) finishClose();
    }

    @Override
    public void removed() {
        settingsPage.leave();
        picker.close();
        Notifications.screenTopInset = -1;
        Notifications.screenRightInset = -1;
        Notifications.screenBottomInset = -1;
        if (closingAt >= 0 && !finishing) {
            finishing = true;
            EvadeClient.config.save();
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    /** Test hook: the setting a search result last pointed at, while its row still glows (else null). */
    public Setting<?> revealedForTest() { return settingsPage.revealedForTest(); }

    /** Test hook: the setting results the search box shows now, as "Mod/Setting". */
    public List<String> settingHitsForTest() {
        List<String> out = new ArrayList<>();
        for (var h : net.evadeclient.gui.menu.MenuSearch.settings(search(), net.evadeclient.gui.menu.ModsPage.MAX_SETTING_HITS))
            out.add(h.mod().getName() + "/" + h.setting().getName());
        return out;
    }

    /** Test hook: the centre of a kit control drawn last frame (e.g. "nav:HUD"), in window (GUI) px, or null. */
    public double[] controlCentreForTest(String id) {
        int[] r = sidebar.rectForTest(id);
        if (r == null) r = modsPage.rectForTest(id);
        if (r == null) {
            double[] at = kit.centreForTest(id);
            return at == null ? null : new double[]{at[0] * vs, at[1] * vs};
        }
        return new double[]{(r[0] + r[2]) / 2.0 * vs, (r[1] + r[3]) / 2.0 * vs};
    }
}
