package net.evadeclient.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Scrollbar;
import net.evadeclient.gui.kit.SearchField;
import net.evadeclient.gui.kit.Surface;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Icons;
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

import java.util.function.IntConsumer;

/**
 * The window every Evade panel shares (Keybinds, Waypoints, Schematics, Material List, Text Hotkeys, the setup wizard,
 * the screenshot gallery): GUI 3.0 "Obsidian" chrome built on the kit. A glass window (e1, r12, grain, rim light and
 * a faint accent light leaking from below) over a dithered scrim; a header with a back (or close) button, the
 * HEADLINE title and a subtitle, and right-side actions; an optional toolbar row with the kit search field; the
 * scrolling content with fading edges and the overlay scrollbar; and an optional footer bar.
 *
 * <p>Subclasses draw with the kit ({@link #kit}) or the helpers here and register what can be clicked with
 * {@link #contentHit} / {@link #hit}; every hit goes through the kit, so the keyboard (Tab, Enter) reaches them and
 * the topmost one wins. Hits made while the content draws are clipped to the content view.
 *
 * <p>Motion: the window enters with a fade, a 0.97 to 1 scale and a 10 px rise (Full); a short fade only (Reduced);
 * nothing (Off). Rows can stagger in with {@link #enter}.
 */
public abstract class EvadePanelScreen extends Screen {
    protected final Screen parent;
    protected final Kit kit = new Kit();
    protected boolean smooth = true, anims = true;
    private long openedAt, listAt;
    protected float dt;

    /** Header height, toolbar row height and the gap under it. */
    protected static final int HEAD_H = 56, TOOL_H = 24, FOOT_H = 56;

    // window and content rect, set each frame
    protected int wx, wy, ww, wh, cx, cy, cw, ch;

    // content scrolling
    protected float scroll, scrollTarget;
    protected int contentHeight;

    /** The search field's text (when {@link #hasSearch}). */
    protected String search = "";
    private int autoId, frames;

    /** Whether the window shrinks to its content (default) or always takes {@link #prefHeight}. */
    protected boolean shrinkToContent() { return true; }

    /** Button styles for {@link #button}. One primary (red) per view. */
    protected static final int SECONDARY = 0, PRIMARY = 1, DANGER = 2, GHOST = 3, SELECTED = 4, GHOST_DANGER = 5;

    protected EvadePanelScreen(String title, Screen parent) {
        super(Component.literal(title));
        this.parent = parent;
    }

    protected static ClientSettings settings() {
        return EvadeClient.modules == null ? null : EvadeClient.modules.get(ClientSettings.class);
    }

    @Override
    protected void init() {
        ClientSettings s = settings();
        smooth = s == null || s.smoothFont.get();
        anims = Motion.level() != Motion.Level.OFF;
        if (openedAt == 0) { openedAt = System.currentTimeMillis(); listAt = openedAt; }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }

    // ------------------------------------------------------------------ to implement

    /** Window size wanted (clamped to the screen). */
    protected int prefWidth() { return 640; }
    protected int prefHeight() { return 400; }

    /** A subtitle under the title (may be empty). */
    protected String subtitle() { return ""; }

    /** An icon shown in a tile before the title (null: none). */
    protected String headerIcon() { return null; }

    protected boolean hasSearch() { return false; }

    /** The search field's placeholder. */
    protected String searchHint() { return "Search"; }

    /** Draw the header's right side (buttons, chips) ending at {@code right}; {@code y} is the top of a 20 px row. */
    protected void renderHeaderRight(GuiGraphics ctx, int right, int y, int mx, int my) {}

    /** Draw toolbar controls right of the search field, from {@code x} to {@code right}, in a 24 px row at {@code y}. */
    protected void renderToolbar(GuiGraphics ctx, int x, int y, int right, int mx, int my) {}

    /** Draw the scrolling content starting at {@code top} (already offset by the scroll); return its total height. */
    protected abstract int renderContent(GuiGraphics ctx, int top, int mx, int my);

    /** Height of the footer bar under the content (0: none). */
    protected int footerHeight() { return 0; }

    /** Draw the footer bar's content between x1 and x2, {@code y} being the top of the bar. */
    protected void renderFooter(GuiGraphics ctx, int x1, int y, int x2, int mx, int my) {}

    /** Draw anything over the content (a toast-like bar, a popup). */
    protected void renderOverlay(GuiGraphics ctx, int mx, int my) {}

    // ------------------------------------------------------------------ frame

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ClientSettings s = settings();
        if (s != null) s.applyTheme();
        if (s == null || s.blur.get()) super.renderBackground(ctx, mouseX, mouseY, delta);
        float a = openFade();
        Paint.scrim(ctx, width, height, a);
    }

    /** 0..1: how far the window's fade-in has come. */
    protected float openFade() {
        Motion.Level l = Motion.level();
        if (l == Motion.Level.OFF) return 1f;
        int d = l == Motion.Level.REDUCED ? Motion.DUR_REDUCED_MAX : Motion.DUR_QUICK;
        return Motion.standard((System.currentTimeMillis() - openedAt) / (float) d);
    }

    /** 0..1: the window's scale-and-rise entrance (Full motion only). */
    private float openRise() {
        if (!Motion.decorative()) return 1f;
        return Motion.standard(Motion.clamp01((System.currentTimeMillis() - openedAt) / (float) Motion.DUR_SLOW));
    }

    /** GUI px per design px this frame, and whether the window is in the compact tier ({@link PanelFit}). */
    protected float vs = 1f;
    protected boolean compact;

    /** Whether the window is small (the compact tier): layouts drop descriptions, columns and labels. */
    protected boolean compactLayout() { return compact; }

    /** A mouse position from the game (GUI px) in this panel's design px. */
    protected double dx(double guiX) { return guiX / vs; }
    protected double dy(double guiY) { return guiY / vs; }

    private MouseButtonEvent design(MouseButtonEvent c) { return vs == 1f ? c : new MouseButtonEvent(c.x() / vs, c.y() / vs, c.buttonInfo()); }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        // Laid out in design px at a whole number of device px each (the menu's fit): on small windows 1 device px
        // per design px with the compact layout, instead of 2 overflowing the window.
        PanelFit fit = PanelFit.of(minecraft);
        vs = (float) fit.vs();
        compact = fit.compact();
        int realW = width, realH = height;
        width = Math.round(realW / vs);
        height = Math.round(realH / vs);
        var mm = ctx.pose();
        mm.pushMatrix();
        mm.scale(vs, vs);
        UiFont.designG = fit.fontG();
        try {
            kit.boundsW = width;
            kit.boundsH = height;
            kit.stepSmall = compact && fit.px() < 1.5;
            renderPanel(ctx, (int) Math.floor(mx / vs), (int) Math.floor(my / vs), delta);
        } finally {
            UiFont.designG = 0;
            mm.popMatrix();
            width = realW;
            height = realH;
        }
    }

    private void renderPanel(GuiGraphics ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        anims = Motion.level() != Motion.Level.OFF;
        kit.begin(ctx, mx, my);
        dt = kit.dt;
        autoId = 0;

        ww = Math.min(prefWidth(), width - 20);
        // The window fits its content: clamp(200, content + chrome, 0.86 x screen), up to prefHeight, and grows
        // (spring) as content arrives.
        int foot0 = footerHeight();
        int chrome = HEAD_H + (hasSearch() ? TOOL_H + 10 : 0) + 6 + (foot0 > 0 ? foot0 : 10);
        int maxH = Math.min(prefHeight(), Math.round(Math.min(height - 20, height * 0.86f)));
        int wantH = shrinkToContent() ? Math.max(Math.min(200, maxH), Math.min(maxH, contentHeight + chrome)) : maxH;
        if (frames++ < 2) kit.snapAnim("panel#h", wantH);
        wh = Math.round(kit.anim("panel#h", wantH, Motion.SMOOTH));
        wx = (width - ww) / 2;
        wy = (height - wh) / 2;
        int pad = Surface.PAD;
        cx = wx + pad;
        cw = ww - 2 * pad;
        cy = wy + HEAD_H + (hasSearch() ? TOOL_H + 10 : 0) + 6;
        int foot = footerHeight();
        ch = wy + wh - (foot > 0 ? foot : 10) - cy;

        float base = Theme.fade;
        float a = openFade(), rise = openRise();
        Theme.fade = base * a;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            if (rise < 1f) {
                float sc = 0.97f + 0.03f * rise;
                m.translate(width / 2f, height / 2f);
                m.scale(sc, sc);
                m.translate(-width / 2f, -height / 2f + Theme.snap(ctx, (1f - rise) * 10f));
            }
            drawWindow(ctx);
            drawHeader(ctx, mx, my);
            if (hasSearch()) drawToolbar(ctx, mx, my);

            // content
            float target = Math.max(0, Math.min(maxScroll(), scrollTarget));
            scroll = kit.anim("panel#scroll", target, Motion.SMOOTH);
            if (Math.abs(scroll - target) < 0.25f) scroll = target;
            ctx.enableScissor(cx - 6, cy, cx + cw + 6, cy + ch);
            kit.clipHits(cx - 6, cy, cx + cw + 6, cy + ch);
            try {
                contentHeight = renderContent(ctx, cy - Math.round(scroll), mx, my);
            } finally {
                kit.unclipHits();
                ctx.disableScissor();
            }
            int max = maxScroll();
            if (scrollTarget > max) scrollTarget = max;
            if (max > 0) {
                int bg = Tokens.N100;
                Scrollbar.edgeFades(kit, cx - 6, cy, cx + cw + 6, cy + ch, Theme.alpha(bg, 0.85f), scroll > 1, scroll < max - 1);
                Scrollbar.draw(kit, "panel#bar", wx + ww - 4, cy, cy + ch, scroll, max, v -> { scrollTarget = v; kit.snapAnim("panel#scroll", v); });
            }
            if (foot > 0) {
                int fy = wy + wh - foot;
                Paint.fadeLine(ctx, wx + 10, fy, wx + ww - 10, Theme.alpha(Tokens.LINE, 0.06f));
                renderFooter(ctx, cx, fy, cx + cw, mx, my);
            }
            renderOverlay(ctx, mx, my);
            kit.end();
        } finally {
            m.popMatrix();
            Theme.fade = base;
        }
    }

    /** The glass window, its shadows and the faint accent light along its bottom edge. */
    private void drawWindow(GuiGraphics ctx) {
        if (Paint.gpu() && Tokens.glows() && kit.glow())
            UiShape.glow(ctx, wx + ww * 0.2f, wy + wh - 6, wx + ww * 0.8f, wy + wh, 6, 22, Theme.alpha(Tokens.A600, 0.10f));
        Surface.window(kit, wx, wy, wx + ww, wy + wh);
    }

    /** Whether the header shows the window title (the setup wizard puts its own eyebrow in the content). */
    protected boolean showTitle() { return true; }

    private void drawHeader(GuiGraphics ctx, int mx, int my) {
        int hx = wx + Surface.PAD - 4, mid = wy + HEAD_H / 2;
        int tx = wx + Surface.PAD;
        if (parent != null) {
            Button.icon(kit, "panel#back", hx, mid - 12, 24, "chevron_l", "Back", true, this::onClose);
            tx = hx + 24 + Tokens.S3;
        }
        String icon = headerIcon();
        if (icon != null && showTitle()) {
            Paint.surface(ctx, tx, mid - 16, tx + 32, mid + 16, Tokens.R_SM, Tokens.E3.noAmbient(), 0, Float.NaN);
            PanelGlyphs.draw(ctx, icon, tx + 8, mid - 8, 16, Tokens.N900);
            tx += 32 + Tokens.S5;
        }
        // The close x is always there (one chrome dialect for every window and dialog).
        int right = wx + ww - Surface.PAD + 4 - 24;
        Button.icon(kit, "panel#close", right, mid - 12, 24, "close", "Close (Esc)", true, this::onClose);
        right -= Tokens.S4;
        String sub = subtitle();
        String t = title.getString();
        int maxT = Math.max(40, (right - tx) / 2);
        boolean hasSub = sub != null && !sub.isEmpty() && showTitle();
        if (showTitle()) kit.textCentredY(kit.ellipsize(t, Role.HEADLINE, maxT), tx, hasSub ? mid - 7 : mid, Tokens.N950, Role.HEADLINE);
        headerRightX = right;
        inHeader = true;
        try {
            renderHeaderRight(ctx, right, mid - 10, mx, my);
        } finally {
            inHeader = false;
        }
        if (hasSub) {
            // The subtitle stops short of the right-side actions.
            int max = Math.max(60, headerRightX - tx - 16);
            kit.textCentredY(kit.ellipsize(sub, Role.SMALL, max), tx, mid + 11, Tokens.N700, Role.SMALL);
        }
        Paint.fadeLine(ctx, wx + 10, wy + HEAD_H, wx + ww - 10, Theme.alpha(Tokens.LINE, 0.06f));
    }

    private boolean inHeader;
    private int headerRightX = Integer.MAX_VALUE;

    /** Header actions drawn by hand report how far left they reach (so the subtitle stops before them). */
    protected void headerReach(int x) { headerRightX = Math.min(headerRightX, x); }

    private void drawToolbar(GuiGraphics ctx, int mx, int my) {
        int y = wy + HEAD_H + 10;
        int w = Math.min(SearchField.MAX_W, Math.max(160, cw * 11 / 20));
        search = SearchField.draw(kit, "search", cx, y, w, searchHint(), "Ctrl F", true);
        if (!search.equals(lastSearch)) { lastSearch = search; searchChanged(); }
        renderToolbar(ctx, cx + w + Tokens.S3, y, cx + cw, mx, my);
    }

    private String lastSearch = "";

    // ------------------------------------------------------------------ helpers

    protected int maxScroll() { return Math.max(0, contentHeight - ch); }

    /** Whether the search field has the keyboard. */
    protected boolean searchFocused() { return hasSearch() && kit.isFocused("search"); }

    /** Replace the search text. */
    protected void setSearch(String s) {
        SearchField.set(kit, "search", s);
        search = s == null ? "" : s;
        lastSearch = search;
        searchChanged();
    }

    /** A 0..1 hover amount that springs toward {@code on}. */
    protected float hover(String key, boolean on) {
        return Motion.clamp01(kit.anim("h:" + key, on ? 1f : 0f));
    }

    /**
     * The entrance of the {@code index}th row (0..1): the first ten rows fade and rise in, 16 ms apart, when the
     * panel opens or {@link #restartEntrance} runs. 1 at once below Full motion.
     */
    protected float enter(int index) {
        if (!Motion.decorative() || index > 12) return 1f;
        float t = (System.currentTimeMillis() - listAt - Math.min(index, 10) * 16L) / (float) Motion.DUR_BASE;
        return Motion.standard(Motion.clamp01(t));
    }

    /** Replay the row entrance (a new page of content). */
    protected void restartEntrance() { listAt = System.currentTimeMillis(); }

    protected void text(GuiGraphics ctx, String s, int x, int y, int color, Role r) {
        UiFont.draw(ctx, font, s, x, y, color, r, smooth);
    }

    protected int width(String s, Role r) { return UiFont.width(font, s, kit.role(r), smooth); }

    protected String ellipsize(String s, Role r, int max) {
        if (max <= 0) return "";
        return kit.ellipsize(s, r, max);
    }

    private static Button.Variant variant(int style) {
        return switch (style) {
            case PRIMARY -> Button.Variant.PRIMARY;
            case DANGER -> Button.Variant.DANGER;
            case GHOST -> Button.Variant.GHOST;
            default -> Button.Variant.SECONDARY;
        };
    }

    /**
     * A small (20 px) kit button ending at {@code right} whose old 16 px box started at {@code y} (it is centred on
     * that box). Returns its left edge. {@code style}: {@link #SECONDARY}, {@link #PRIMARY} (one per view),
     * {@link #DANGER}, {@link #GHOST} or {@link #SELECTED} (a secondary that is switched on). {@code action} gets the
     * mouse button (0 left, 1 right).
     */
    protected int button(GuiGraphics ctx, String id, String label, int right, int y, int mx, int my, int style, IntConsumer action) {
        return button(id, label, null, right, y - 2, style, action);
    }

    /** A header action: Ghost sm with an icon (every window's header actions look the same). Returns its left edge. */
    protected int headerAction(String id, String label, String icon, int right, int top, boolean on, IntConsumer action) {
        return button(id, label, icon, right, top, on ? SELECTED : GHOST, action);
    }

    /** {@link #button} with an optional leading icon, its top at {@code top} (20 tall). Returns its left edge. */
    protected int button(String id, String label, String icon, int right, int top, int style, IntConsumer action) {
        int w = Button.width(kit, label, Button.Size.SM, icon, false);
        int x = right - w;
        drawButton(id, label, icon, x, top, w, Button.Size.SM, style, true, action);
        if (inHeader) headerReach(x);
        return x;
    }

    /** A kit button at (x, top) of any size; returns its width. */
    protected int drawButton(String id, String label, String icon, int x, int top, int w, Button.Size size, int style,
                             boolean enabled, IntConsumer action) {
        if (w <= 0) w = Button.width(kit, label, size, icon, false);
        if ((icon != null && PanelGlyphs.has(icon) && style != PRIMARY) || style == GHOST_DANGER) {
            glyphLabelButton(id, label, icon, x, top, w, size, style, enabled);
        } else if (style == SELECTED && enabled) {
            // A switched-on secondary: the accent surface, a slanted edge light and a check, never a red fill.
            int h = size.h;
            int st = kit.state(id, x, top, x + w, top + h, true);
            float hov = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
            Paint.surface(kit.ctx, x, top, x + w, top + h, Tokens.R_SM,
                    Tokens.E3.noAmbient().withFill(Theme.lerpColor(Tokens.ACCENT_SURFACE, Theme.lerpColor(Tokens.ACCENT_SURFACE, Tokens.N300, 0.4f), hov)), hov, kit.mx - x);
            Paint.ring(kit.ctx, x, top, x + w, top + h, Tokens.R_SM, Theme.alpha(Tokens.A500, 0.55f), 1);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, x, top, x + w, top + h, Tokens.R_SM, Tokens.FOCUS_RING);
            int is = size == Button.Size.SM ? 12 : 14, lw = kit.width(label, size.role);
            String ic = icon != null ? icon : "check";
            int gx = x + (w - (is + Tokens.S3 + lw)) / 2;
            Icons.draw(kit.ctx, ic, gx, Math.round(top + h / 2f - is / 2f), is, Tokens.A400);
            kit.textCentredY(label, gx + is + Tokens.S3, top + h / 2f, Tokens.N950, size.role);
        } else {
            Button.draw(kit, id, x, top, w, size, variant(style), label, icon, enabled, () -> action.accept(0));
        }
        // Every mouse button reaches the action (right-click cycles backwards on sort buttons and the like).
        if (enabled) kit.hit(id, x, top, x + w, top + size.h, (b, px, py) -> action.accept(b), true);
        return w;
    }

    /** A secondary / ghost / danger / selected button whose leading icon is a {@link PanelGlyphs} glyph. */
    private void glyphLabelButton(String id, String label, String icon, int x, int top, int w, Button.Size size, int style, boolean enabled) {
        int h = size.h;
        int st = kit.state(id, x, top, x + w, top + h, enabled);
        boolean dis = (st & Kit.DISABLED) != 0, press = (st & Kit.PRESSED) != 0;
        float hov = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        float dy = press ? 0.5f / Theme.deviceScale(kit.ctx) : 0f;
        float f = Theme.fade;
        if (dis) Theme.fade = f * 0.4f;
        try {
            int text = Tokens.N950, ic = Tokens.N800;
            switch (style) {
                case GHOST -> {
                    if (hov > 0.01f || press) Paint.rect(kit.ctx, x, top + dy, x + w, top + h + dy, Tokens.R_SM, press ? Tokens.N200 : Theme.alpha(Tokens.N250, 0.6f * hov));
                    text = Theme.lerpColor(Tokens.N800, Tokens.N950, hov);
                    ic = text;
                }
                case DANGER -> {
                    if (hov > 0.01f || press) Paint.rect(kit.ctx, x, top + dy, x + w, top + h + dy, Tokens.R_SM, Theme.alpha(Tokens.DANGER, press ? 0.22f : 0.14f * hov));
                    text = Tokens.DANGER;
                    ic = text;
                }
                case GHOST_DANGER -> { // quiet at rest; the danger colour only on hover
                    if (hov > 0.01f || press) Paint.rect(kit.ctx, x, top + dy, x + w, top + h + dy, Tokens.R_SM, Theme.alpha(Tokens.DANGER, press ? 0.22f : 0.14f * hov));
                    text = Theme.lerpColor(Tokens.N800, Tokens.DANGER, hov);
                    ic = text;
                }
                case SELECTED -> {
                    Paint.surface(kit.ctx, x, top + dy, x + w, top + h + dy, Tokens.R_SM, Tokens.E3.noAmbient().withFill(Tokens.ACCENT_SURFACE), hov, kit.mx - x);
                    Paint.ring(kit.ctx, x, top + dy, x + w, top + h + dy, Tokens.R_SM, Theme.alpha(Tokens.A500, 0.55f), 1);
                    ic = Tokens.A400;
                }
                default -> {
                    int fill = press ? Tokens.N250 : Theme.lerpColor(Tokens.N250, Tokens.N300, hov);
                    Paint.surface(kit.ctx, x, top + dy, x + w, top + h + dy, Tokens.R_SM, Tokens.E3.noAmbient().withFill(fill), press ? 0 : hov, kit.mx - x);
                    ic = Theme.lerpColor(Tokens.N800, Tokens.N950, hov);
                }
            }
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, x, top, x + w, top + h, Tokens.R_SM, style == DANGER ? Tokens.DANGER : Tokens.FOCUS_RING);
            int is = size == Button.Size.SM ? 12 : size == Button.Size.XL ? 16 : 14;
            int lw = kit.width(label, size.role);
            int iw = icon == null ? 0 : is + Tokens.S3;
            int gx = Math.round(x + (w - (iw + lw)) / 2f);
            float cyy = top + h / 2f + dy;
            if (icon != null) PanelGlyphs.draw(kit.ctx, icon, gx, Math.round(cyy - is / 2f), is, ic);
            kit.textCentredY(label, gx + iw, cyy, text, size.role);
        } finally {
            Theme.fade = f;
        }
    }

    /**
     * A square ghost icon button (24 or 28) showing an {@link Icons} icon or a {@link PanelGlyphs} glyph, with a kit
     * tooltip. {@code on}: switched on (accent surface, accent glyph).
     */
    protected void glyphButton(String id, int x, int y, int size, String glyph, String tip, boolean enabled, boolean on, IntConsumer action) {
        PanelGlyphs.button(kit, id, x, y, size, glyph, tip, enabled, on, action);
    }

    /** A CAPS section header with an optional count; returns the y below it. */
    protected int section(String title, String count, int x, int y) {
        return Surface.section(kit, title, count, x, y);
    }

    /**
     * A list row's surface at (x1, y1)-(x2, y2): e2 without the ambient shadow, lifting to e3 with {@code hover}.
     * {@code on}: the selected look (accent surface from the left and the slanted edge light).
     */
    protected void rowSurface(int x1, int y1, int x2, int y2, float hover, boolean on) {
        Paint.surface(kit.ctx, x1, y1, x2, y2, Tokens.R_SM,
                Tokens.E2.noAmbient().withFill(Theme.lerpColor(Tokens.N200, Tokens.N250, hover)), hover, kit.mx - x1);
        if (on) {
            // Selected: one neutral step lighter and a straight 2-unit red edge (one quiet cue, no red wash).
            Paint.rect(kit.ctx, x1, y1, x2, y2, Tokens.R_SM, Theme.alpha(Tokens.N300, 0.7f));
            Paint.rect(kit.ctx, x1, y1 + 8, x1 + 2, y2 - 8, 1, Tokens.A500);
        }
    }

    /** Whether a row at {@code y..y+h} is inside the content view (worth drawing and clicking). */
    protected boolean inView(int y, int h) { return y + h > cy && y < cy + ch; }

    /** Register a click region in the content (clipped to the view). {@code action} gets the mouse button. */
    protected void contentHit(int x1, int y1, int x2, int y2, IntConsumer action) {
        contentHit("c#" + (autoId++), x1, y1, x2, y2, action);
    }

    /** {@link #contentHit} with a stable id (keyboard focus survives scrolling). */
    protected void contentHit(String id, int x1, int y1, int x2, int y2, IntConsumer action) {
        int a = Math.max(y1, cy), b = Math.min(y2, cy + ch);
        if (b > a) kit.hit(id, x1, a, x2, b, (btn, px, py) -> action.accept(btn), true);
    }

    /** Register a click region anywhere (not clipped). */
    protected void hit(String id, int x1, int y1, int x2, int y2, IntConsumer action) {
        kit.hit(id, x1, y1, x2, y2, (btn, px, py) -> action.accept(btn), true);
    }

    /** A region that swallows clicks under it (a full-screen view over the panel). */
    protected void barrier(String id, int x1, int y1, int x2, int y2) {
        kit.barrier(id, x1, y1, x2, y2, null);
    }

    protected boolean mouseIn(int mx, int my, int x1, int y1, int x2, int y2) {
        return mx >= x1 && mx < x2 && my >= y1 && my < y2 && my >= cy && my < cy + ch;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        MouseButtonEvent d = design(click);
        if (kit.mouseClicked(d.x(), d.y(), d.button())) return true;
        return super.mouseClicked(d, doubled);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        MouseButtonEvent d = design(click);
        return kit.mouseReleased(d.x(), d.y(), d.button()) || super.mouseReleased(d);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        MouseButtonEvent d = design(click);
        return kit.mouseDragged(d.x(), d.y(), d.button()) || super.mouseDragged(d, dx / vs, dy / vs);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (kit.mouseScrolled(x / vs, y / vs, v)) return true;
        scrollTarget = Math.max(0, Math.min(maxScroll(), scrollTarget - (float) v * 28f));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        boolean ctrl = (input.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
        if (key == InputConstants.KEY_F && ctrl && hasSearch()) { kit.focus("search", true); return true; }
        if (kit.keyPressed(key, input.modifiers())) return true;
        if (searchFocused()) {
            if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                kit.focus(null, false);
                return true;
            }
        }
        if (key == InputConstants.KEY_PAGEDOWN || key == InputConstants.KEY_PAGEUP) {
            scrollTarget = Math.max(0, Math.min(maxScroll(), scrollTarget + (key == InputConstants.KEY_PAGEDOWN ? ch - 30 : -(ch - 30))));
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (kit.charTyped(input.codepoint())) return true;
        // Typing anywhere starts a search.
        if (hasSearch() && input.isAllowedChatCharacter()) {
            String s = input.codepointAsString();
            if (!s.isBlank()) {
                kit.focus("search", false);
                return kit.charTyped(input.codepoint());
            }
        }
        return super.charTyped(input);
    }

    /** The search text changed: back to the top. */
    protected void searchChanged() { scrollTarget = 0; }
}
