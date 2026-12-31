package net.evadeclient.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.hud.HudLayout;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lay out the HUD. Drag widgets around with snapping (screen edges and centre, other widgets' edges and centres, an
 * optional grid) and guide lines; scroll to resize; right-click a widget for its settings, or empty space to add one.
 *
 * <p>Several widgets at once: Shift+click, drag a box on empty space, or Ctrl+A. A selection moves, resizes, nudges,
 * locks and hides together, and can be aligned and spaced out evenly from the toolbar. Stack groups the selection
 * (see {@link net.evadeclient.hud.HudStacks}): stacked widgets move together and sit one under another; Unstack parts them. Arrow keys nudge (Shift: 10),
 * L locks, Delete hides, R resets; Ctrl+Z / Ctrl+Y (or Ctrl+Shift+Z) undo and redo every change made here.
 * Layouts offers the built-in layouts and HUD-only share codes (Ctrl+C / Ctrl+V copy and paste one).
 */
public class HudEditorScreen extends Screen {
    private static final int GRID = 8, UNDO_LIMIT = 100, BTN_H = 16;
    /** Undo steps closer together than this on the same thing (scroll notches, held arrows) merge into one. */
    private static final long MERGE_MS = 700;
    private final Screen parent;

    /** The widgets picked (Shift+click, box or Ctrl+A); the first is the one picked first. */
    private final Set<HudElementModule> selection = new LinkedHashSet<>();
    /** The widget under the mouse when a drag started (it snaps; the rest of the selection follows). */
    private HudElementModule dragging;
    private final Map<HudElementModule, int[]> dragFrom = new HashMap<>();
    private double grabX, grabY;
    private String dragBefore;
    /** Box selection on empty space: where it started and where the mouse is (HUD units). */
    private boolean boxing;
    private double boxX0, boxY0, boxX1, boxY1;
    private Set<HudElementModule> boxBase = Set.of();
    /** The magnets across and down (see {@link net.evadeclient.hud.HudSnap}), and whether they hold the widget now. */
    private final net.evadeclient.hud.HudSnap snapAcross = new net.evadeclient.hud.HudSnap(), snapDown = new net.evadeclient.hud.HudSnap();
    private boolean guiding;
    /** Whether the widget being dragged is snapped to the vertical centre line (stored as centred). */
    private boolean centred;
    /** Mouse position in HUD units, from the last frame (for the keyboard shortcuts). */
    private double mouseHudX = -1, mouseHudY = -1;

    private final Deque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private String mergeKey;
    private long mergeAt;

    /** The open popover (Add widget, Layouts), the shortcut sheet, or none. */
    private enum Pop { NONE, ADD, LAYOUTS, HELP, MENU }
    private Pop pop = Pop.NONE;
    /** Where the open popover is anchored (GUI px) and whether it opens above that point. */
    private int popX, popY;
    private boolean popAbove;
    /** Where an Add widget picked from a right-click lands (HUD units), or -1 for the widget's own spot. */
    private int addAtX = -1, addAtY = -1;
    private float addScroll;
    private long popAt, openedAt;

    /** The kit draws the editor's chrome (dock, popovers, the shortcut sheet) in GUI px, over the HUD. */
    private final net.evadeclient.gui.kit.Kit kit = new net.evadeclient.gui.kit.Kit();
    /** This frame's dock and popover rectangles in GUI px (the widgets under them aren't picked). */
    private int dockX1, dockY1, dockX2, dockY2, popX1, popY1, popX2, popY2;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("Edit HUD"));
        this.parent = parent;
    }

    /** The one-time "Press ? for every shortcut" hint (shown on the editor's first open on this PC only). */
    private boolean showHint;
    /** The widget the right-click menu is for. */
    private HudElementModule menuEl;
    /** The Add widget category tab. */
    private String addTab = "All";
    /** Where each labelled dock button's centre is (GUI px), to anchor its popover. */
    private int addBtnCx = -1, layoutsBtnCx = -1;

    // Corner resize: the widget, its fixed opposite corner (HUD units), its size and scale when grabbed.
    private HudElementModule resizing;
    private int resizeCorner;
    private double anchorX, anchorY, resizeW0, resizeH0, resizeS0;
    private String resizeBefore;

    @Override
    protected void init() {
        super.init();
        if (openedAt == 0) {
            openedAt = System.currentTimeMillis();
            // The one-time shortcuts hint waits for an editor with widgets to edit (a world), not the title's hint page.
            if (minecraft == null || minecraft.player == null) return;
            showHint = !net.evadeclient.config.MenuState.hintSeen("hudEditorShortcuts");
            if (showHint) net.evadeclient.config.MenuState.markHintSeen("hudEditorShortcuts");
        }
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        // No world (opened from the title screen): the menu panorama, not a black screen.
        if (minecraft == null || minecraft.level == null) { super.renderBackground(ctx, mouseX, mouseY, delta); return; }
        // The live game, dimmed a quarter (n0 @ 25%) so the outlines and the dock read.
        ctx.fill(0, 0, width, height, Theme.alpha(Tokens.N0, 0.25f));
    }

    // The editor works in HUD units (see Hud.scale()), so elements line up with the in-game HUD at any GUI scale.
    private float k = 1f;
    private int realW, realH;

    /** Nested calls count, so an action run from inside a click doesn't scale the screen twice. */
    private int hudSpace;

    private void enterHudSpace() {
        if (hudSpace++ > 0) return;
        k = net.evadeclient.hud.Hud.scale();
        realW = width; realH = height;
        width = Math.round(realW / k); height = Math.round(realH / k);
    }

    private void leaveHudSpace() { if (--hudSpace > 0) return; width = realW; height = realH; }

    private MouseButtonEvent hud(MouseButtonEvent c) { return new MouseButtonEvent(c.x() / k, c.y() / k, c.buttonInfo()); }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        enterHudSpace();
        ctx.pose().pushMatrix();
        ctx.pose().scale(k, k);
        try {
            mouseHudX = mouseX / k;
            mouseHudY = mouseY / k;
            renderHud(ctx, Math.round(mouseX / k), Math.round(mouseY / k), delta);
        } finally {
            ctx.pose().popMatrix();
            leaveHudSpace();
        }
        // The chrome (dock, popovers, chips) draws in design px at a whole number of device px each, like the
        // panels and the menu: 1 device px per design px on small windows, so the dock and the Add widget sheet fit.
        float kh = k;
        int rw = width, rh = height;
        cs = (float) PanelFit.of(minecraft).vs();
        k = kh / cs;
        width = Math.round(rw / cs);
        height = Math.round(rh / cs);
        ctx.pose().pushMatrix();
        ctx.pose().scale(cs, cs);
        net.evadeclient.util.UiFont.designG = PanelFit.of(minecraft).fontG();
        try {
            kit.boundsW = width;
            kit.boundsH = height;
            renderChrome(ctx, (int) Math.floor(mouseX / cs), (int) Math.floor(mouseY / cs));
        } finally {
            net.evadeclient.util.UiFont.designG = 0;
            ctx.pose().popMatrix();
            k = kh;
            width = rw;
            height = rh;
        }
    }

    /** GUI px per chrome (design) px; see {@link PanelFit}. */
    private float cs = 1f;

    // ---- undo / redo ------------------------------------------------------------------------------------

    /** Record {@code before} as one undo step (nothing when it equals the layout now). */
    private void remember(String before) {
        if (before == null || before.equals(HudLayout.snapshot())) return;
        undo.push(before);
        while (undo.size() > UNDO_LIMIT) undo.removeLast();
        redo.clear();
        mergeKey = null;
    }

    /** Run {@code edit} as one undo step. */
    private void change(Runnable edit) {
        String before = HudLayout.snapshot();
        edit.run();
        remember(before);
    }

    /**
     * Run {@code edit} as an undo step that merges with the previous one when it is the same kind of change
     * ({@code key}) made just before (scroll notches, a held arrow key).
     */
    private void mergedChange(String key, Runnable edit) {
        long now = System.currentTimeMillis();
        boolean merge = key.equals(mergeKey) && now - mergeAt < MERGE_MS && !undo.isEmpty();
        String before = HudLayout.snapshot();
        edit.run();
        if (merge) {
            redo.clear();
            mergeAt = now;
            return;
        }
        int depth = undo.size();
        remember(before);
        // Only a step that was recorded can take the next ones in.
        mergeKey = undo.size() > depth ? key : null;
        mergeAt = now;
    }

    public void undo() {
        if (undo.isEmpty()) return;
        redo.push(HudLayout.snapshot());
        HudLayout.restore(undo.pop());
        mergeKey = null;
        pruneSelection();
    }

    public void redo() {
        if (redo.isEmpty()) return;
        undo.push(HudLayout.snapshot());
        HudLayout.restore(redo.pop());
        mergeKey = null;
        pruneSelection();
    }

    /** Test hooks. */
    public void openAddForTest() { togglePop(Pop.ADD, -1, -1); }
    public void openMenuForTest(HudElementModule el) { menuEl = el; selection.clear(); selection.add(el); togglePop(Pop.MENU, left(el) + 10, top(el) + 10); }
    public void openHelpForTest() { togglePop(Pop.HELP, -1, -1); }
    public String popoverForTest() { return pop.name(); }
    public int undoDepth() { return undo.size(); }
    /** Where each enabled widget showed last frame (HUD units, after the layout pass): name → {x, y, w, h}. */
    public Map<String, int[]> shownRectsForTest() {
        Map<String, int[]> out = new java.util.LinkedHashMap<>();
        float kh = net.evadeclient.hud.Hud.scale();
        int hudW = Math.round(width / kh), hudH = Math.round(height / kh);
        for (HudElementModule el : EvadeClient.modules.hudElements())
            if (el.isEnabled() && el.shouldShow()) out.put(el.getName(), new int[]{gx(el, hudW), gy(el, hudH), el.scaledWidth(), el.scaledHeight()});
        return out;
    }
    public int redoDepth() { return redo.size(); }
    public Set<HudElementModule> selection() { return selection; }

    private void pruneSelection() { selection.removeIf(e -> !e.isEnabled()); }

    // ---- geometry helpers -------------------------------------------------------------------------------

    private int left(HudElementModule el) { return el.resolveX(width) + fdx(el); }
    private int top(HudElementModule el) { return el.resolveY(height) + fdy(el); }

    /**
     * The in-game layout pass ({@link net.evadeclient.hud.HudFlow}: safe margin and push-apart) as it stood this
     * frame, so the editor shows, hits and measures widgets exactly where the game will draw them. The widgets being
     * dragged or resized sit at their raw spot (no jump under the cursor); the rest make way for them live.
     */
    private final Map<HudElementModule, int[]> flow = new java.util.IdentityHashMap<>();
    private int fdx(HudElementModule el) { int[] o = flow.get(el); return o == null ? 0 : o[0]; }
    private int fdy(HudElementModule el) { int[] o = flow.get(el); return o == null ? 0 : o[1]; }
    /** The stored spot (before the layout pass): what align, distribute and nudge move, step for step. */
    private int rawL(HudElementModule el) { return el.resolveX(width); }
    private int rawT(HudElementModule el) { return el.resolveY(height); }
    private int gx(HudElementModule el, int hudW) { return el.resolveX(hudW) + fdx(el); }
    private int gy(HudElementModule el, int hudH) { return el.resolveY(hudH) + fdy(el); }

    private boolean inside(HudElementModule el, double mx, double my) {
        int x = left(el), y = top(el);
        return mx >= x && mx <= x + el.scaledWidth() && my >= y && my <= y + el.scaledHeight();
    }

    private HudElementModule at(double mx, double my) {
        if (EvadeClient.modules == null) return null;
        var list = EvadeClient.modules.hudElements();
        for (int i = list.size() - 1; i >= 0; i--) {
            HudElementModule el = list.get(i);
            if (el.isEnabled() && inside(el, mx, my)) return el;
        }
        return null;
    }

    /** What the keys act on: the selection, else the widget under the mouse. */
    private List<HudElementModule> targets() {
        pruneSelection();
        if (!selection.isEmpty()) return new ArrayList<>(selection);
        HudElementModule el = at(mouseHudX, mouseHudY);
        return el == null ? List.of() : List.of(el);
    }

    /** Move {@code el}'s top-left to (x, y), keeping it centred when it was and only moves vertically. */
    private void place(HudElementModule el, int x, int y, boolean keepCentre) {
        el.moveTo(x, y, width, height, keepCentre);
    }

    // ---- drawing: the HUD pass (HUD units) ---------------------------------------------------------------

    /** What the chrome pass draws over the HUD: outlines, handles and the readout, in GUI px. */
    private HudElementModule hoveredEl;

    private void renderHud(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        boolean moving = dragging != null || boxing;
        // Grid: dots every 8 while dragging (lines would fight the HUD); the centre lines always, faintly.
        if (grid() && moving) {
            for (int gx = GRID; gx < width; gx += GRID)
                for (int gy = GRID; gy < height; gy += GRID)
                    ctx.fill(gx, gy, gx + 1, gy + 1, (gx % (GRID * 4) == 0 && gy % (GRID * 4) == 0) ? 0x40FFFFFF : 0x1CFFFFFF);
        } else if (grid() && minecraft.player != null) {
            for (int gx = GRID * 4; gx < width; gx += GRID * 4) ctx.fill(gx, 0, gx + 1, height, 0x0CFFFFFF);
            for (int gy = GRID * 4; gy < height; gy += GRID * 4) ctx.fill(0, gy, width, gy + 1, 0x0CFFFFFF);
        }
        if (minecraft.player != null) { // no world: only the hint and its Back button, no guides
            ctx.fill(width / 2, 0, width / 2 + 1, height, 0x14FFFFFF);
            ctx.fill(0, height / 2, width, height / 2 + 1, 0x14FFFFFF);
        }

        boolean overUi = pop != Pop.NONE || (!moving && overChrome(mouseX * k / cs, mouseY * k / cs));
        hoveredEl = null;
        if (minecraft.player != null) {
            pruneSelection();
            net.evadeclient.hud.HudStacks.apply(width, height, true);
            var els = EvadeClient.modules.hudElements();
            net.evadeclient.hud.HudFlow.apply(els, width, height);
            flow.clear();
            for (HudElementModule el : els) {
                if (dragFrom.containsKey(el) || el == resizing) el.layoutDx = el.layoutDy = 0;
                // Never off the screen in the editor (where it couldn't be grabbed), whatever the pass did.
                int lx = el.resolveX(width), ly = el.resolveY(height);
                el.layoutDx = Math.max(-lx, Math.min(width - el.scaledWidth() - lx, el.layoutDx));
                el.layoutDy = Math.max(-ly, Math.min(height - el.scaledHeight() - ly, el.layoutDy));
                if (el.layoutDx != 0 || el.layoutDy != 0) flow.put(el, new int[]{el.layoutDx, el.layoutDy});
            }
            try {
                for (HudElementModule el : els) {
                    if (!el.isEnabled()) continue;
                    el.renderScaled(ctx, width, height, sample);
                    // Live, with nothing to show right now (no effects, no target): a quiet name plate to grab it by.
                    if (!sample && el.drewNothing()) placeholder(ctx, el);
                }
            } finally {
                net.evadeclient.hud.HudFlow.clear(els);
            }
            hoveredEl = dragging != null ? dragging : overUi || boxing ? null : at(mouseX, mouseY);
        }
    }

    /**
     * Sample combat data (clicks, effects, worn armour, a target) in the widgets while you place them, or what they'd
     * really show this moment. Kept while the game runs.
     */
    private static boolean sample = true;
    public static boolean sampleData() { return sample; }
    public static void sampleData(boolean on) { sample = on; }

    /** The name of a widget that draws nothing right now, on a faint plate at its place (HUD units). */
    private void placeholder(GuiGraphics ctx, HudElementModule el) {
        int x = el.resolveX(width) + el.layoutDx, y = el.resolveY(height) + el.layoutDy;
        Theme.round(ctx, x, y, x + el.scaledWidth(), y + el.scaledHeight(), Theme.alpha(Tokens.N100, 0.45f), 3);
        var name = net.minecraft.network.chat.Component.literal(net.evadeclient.hud.HudDraw.trim(el.getName(), Math.max(8, el.scaledWidth() - 6), false));
        ctx.drawString(font, name, x + (el.scaledWidth() - font.width(name)) / 2, y + (el.scaledHeight() - 8) / 2, Tokens.N700, false);
    }

    private boolean overChrome(double gx, double gy) {
        return (gx >= dockX1 && gx < dockX2 && gy >= dockY1 && gy < dockY2)
                || (pop != Pop.NONE && gx >= popX1 && gx < popX2 && gy >= popY1 && gy < popY2);
    }

    // ---- drawing: the chrome pass (GUI px) ---------------------------------------------------------------

    private void renderChrome(GuiGraphics ctx, int mx, int my) {
        kit.begin(ctx, mx, my);
        float f = Theme.fade;
        float in = Motion.level() == Motion.Level.OFF ? 1f : Motion.standard(Motion.clamp01((System.currentTimeMillis() - openedAt) / (float) Motion.DUR_BASE));
        Theme.fade = f * in;
        try {
            if (minecraft.player != null) {
                drawStacks(ctx);
                drawOutlines(ctx);
            }
            float kk = k;
            if (guiding && dragging != null) {
                guide(ctx, snapAcross, true);
                guide(ctx, snapDown, false);
            }
            if (dragging != null && dragFrom.size() == 1) measures(ctx, dragging);
            if (resizing != null) measures(ctx, resizing);
            if (minecraft.player != null && dragging == null && !boxing && pop == Pop.NONE && noWidgets()) emptyHint(ctx);
            if (minecraft.player == null && pop == Pop.NONE) noWorldHint(ctx);
            if (boxing) {
                float x1 = (float) Math.min(boxX0, boxX1) * kk, y1 = (float) Math.min(boxY0, boxY1) * kk;
                float x2 = (float) Math.max(boxX0, boxX1) * kk, y2 = (float) Math.max(boxY0, boxY1) * kk;
                net.evadeclient.gui.kit.Paint.rect(ctx, x1, y1, x2, y2, 2, Theme.alpha(Tokens.A500, 0.10f));
                net.evadeclient.gui.kit.Paint.ring(ctx, x1, y1, x2, y2, 2, Theme.alpha(Tokens.A400, 0.9f), 1);
            }
            // The dock gets out of the way while dragging.
            if (dragging == null && !boxing && resizing == null && minecraft.player != null) drawDock(ctx, mx, my);
            else dockX1 = dockY1 = dockX2 = dockY2 = 0;
            drawPopover(ctx, mx, my);
            kit.end();
        } finally {
            Theme.fade = f;
        }
    }

    private static boolean noWidgets() {
        for (HudElementModule el : EvadeClient.modules.hudElements()) if (el.isEnabled()) return false;
        return true;
    }

    /**
     * Opened with no world (from the title screen's Evade menu): the widgets need a game to draw, so say so instead
     * of an empty black screen.
     */
    private void noWorldHint(GuiGraphics ctx) {
        int cxm = this.width / 2, cym = this.height / 2 - 40;
        net.evadeclient.gui.kit.Paint.circle(ctx, cxm, cym, 64, Theme.alpha(Tokens.N200, 0.92f));
        Icons.draw(ctx, "hud", cxm - 16, cym - 16, 32, Tokens.N700);
        String t = "Your HUD shows in a world", l = "Join a world or a server, then open HUD layout to move your widgets.";
        kit.textCentredY(t, cxm - kit.width(t, Role.TITLE) / 2, cym + 48, Tokens.N950, Role.TITLE);
        kit.textCentredY(l, cxm - kit.width(l, Role.SMALL) / 2, cym + 66, Tokens.N800, Role.SMALL);
        int bw = net.evadeclient.gui.kit.Button.width(kit, "Back", net.evadeclient.gui.kit.Button.Size.MD, null, false);
        net.evadeclient.gui.kit.Button.draw(kit, "noworld#back", cxm - bw / 2, cym + 80, bw, net.evadeclient.gui.kit.Button.Size.MD,
                net.evadeclient.gui.kit.Button.Variant.PRIMARY, "Back", null, true, this::onClose);
    }

    /** No widget on at all: say so in the middle, with the way to add one. */
    private void emptyHint(GuiGraphics ctx) {
        int cxm = this.width / 2, cym = this.height / 2 - 40;
        net.evadeclient.gui.kit.Paint.circle(ctx, cxm, cym, 64, Theme.alpha(Tokens.N200, 0.92f));
        Icons.draw(ctx, "hud", cxm - 16, cym - 16, 32, Tokens.N700);
        String t = "Your HUD is empty", l = "Add a widget, or pick a layout to start from.";
        kit.textCentredY(t, cxm - kit.width(t, Role.TITLE) / 2, cym + 48, Tokens.N950, Role.TITLE);
        kit.textCentredY(l, cxm - kit.width(l, Role.SMALL) / 2, cym + 66, Tokens.N800, Role.SMALL);
        int bw = net.evadeclient.gui.kit.Button.width(kit, "Add widget", net.evadeclient.gui.kit.Button.Size.MD, "plus", false);
        net.evadeclient.gui.kit.Button.draw(kit, "empty#add", cxm - bw / 2, cym + 80, bw, net.evadeclient.gui.kit.Button.Size.MD,
                net.evadeclient.gui.kit.Button.Variant.PRIMARY, "Add widget", "plus", true, () -> togglePop(Pop.ADD, -1, -1));
    }

    /**
     * While a widget moves or resizes: its distance to the nearer screen edge across and down, as 1 device px
     * measure lines with tabular number chips (HUD units, the numbers the readout and the arrows use).
     */
    private void measures(GuiGraphics ctx, HudElementModule el) {
        float kk = k;
        int hudW = Math.round(this.width / kk), hudH = Math.round(this.height / kk);
        int x = gx(el, hudW), y = gy(el, hudH), w = el.scaledWidth(), h = el.scaledHeight();
        boolean leftNear = x + w / 2 < hudW / 2, topNear = y + h / 2 < hudH / 2;
        int dxv = leftNear ? x : hudW - (x + w), dyv = topNear ? y : hudH - (y + h);
        float t = 1f / Theme.deviceScale(ctx);
        int col = Theme.alpha(Tokens.N950, 0.55f);
        float my = (y + h / 2f) * kk, mx = (x + w / 2f) * kk;
        if (dxv > 0) {
            float a = leftNear ? 0 : (x + w) * kk, b = leftNear ? x * kk : this.width;
            net.evadeclient.gui.kit.Paint.rect(ctx, a, my, b, my + t, 0, col);
            // Up against the edge there is no room for the number (the readout has it).
            if (b - a > 24) measureChip(ctx, String.valueOf(dxv), (a + b) / 2f, my);
        }
        if (dyv > 0) {
            float a = topNear ? 0 : (y + h) * kk, b = topNear ? y * kk : this.height;
            net.evadeclient.gui.kit.Paint.rect(ctx, mx, a, mx + t, b, 0, col);
            if (b - a > 18) measureChip(ctx, String.valueOf(dyv), mx, (a + b) / 2f);
        }
    }

    private void measureChip(GuiGraphics ctx, String n, float cxm, float cym) {
        int w = UiFont.tabularWidth(font, n, Role.TINY, kit.smooth) + 10;
        cxm = Math.max(w / 2f + 2, Math.min(this.width - w / 2f - 2, cxm));
        cym = Math.max(9, Math.min(this.height - 9, cym));
        float x1 = cxm - w / 2f, y1 = cym - 7;
        net.evadeclient.gui.kit.Paint.pill(ctx, x1, y1, x1 + w, y1 + 14, Theme.alpha(Tokens.N300, 0.95f));
        UiFont.drawTabular(ctx, font, n, Math.round(x1 + 5), Math.round(UiFont.centredY(Role.TINY, cym, kit.smooth)), Tokens.N950, Role.TINY, kit.smooth);
    }

    /**
     * What the dragged widget is lined up with: a 1 device px accent line, across the screen for its edges and centre,
     * else from one widget to the other with a dot at each end; two measured gaps when it is evenly spaced.
     */
    private void guide(GuiGraphics ctx, net.evadeclient.hud.HudSnap s, boolean across) {
        if (s.kind == net.evadeclient.hud.HudSnap.Kind.NONE) return;
        float kk = k, t = 1f / Theme.deviceScale(ctx), at = s.line * kk;
        int c = Theme.alpha(Tokens.A400, 0.9f);
        if (s.kind == net.evadeclient.hud.HudSnap.Kind.EVEN) {
            evenGap(ctx, s.gapA * kk, (s.gapA + s.gap) * kk, at, across, c, s.gap);
            evenGap(ctx, s.gapB * kk, (s.gapB + s.gap) * kk, at, across, c, s.gap);
            return;
        }
        boolean whole = s.from > s.to;
        float a = whole ? 0 : s.from * kk - 6, b = whole ? (across ? this.height : this.width) : s.to * kk + 6;
        if (across) net.evadeclient.gui.kit.Paint.rect(ctx, at, a, at + t, b, 0, c);
        else net.evadeclient.gui.kit.Paint.rect(ctx, a, at, b, at + t, 0, c);
        if (whole) return;
        net.evadeclient.gui.kit.Paint.circle(ctx, across ? at + t / 2 : a, across ? a : at + t / 2, 3, c);
        net.evadeclient.gui.kit.Paint.circle(ctx, across ? at + t / 2 : b, across ? b : at + t / 2, 3, c);
    }

    /** One of two equal gaps: a line with end ticks and its size. */
    private void evenGap(GuiGraphics ctx, float a, float b, float cross, boolean across, int c, int size) {
        float t = 1f / Theme.deviceScale(ctx);
        if (across) {
            net.evadeclient.gui.kit.Paint.rect(ctx, a, cross, b, cross + t, 0, c);
            net.evadeclient.gui.kit.Paint.rect(ctx, a, cross - 3, a + t, cross + 3, 0, c);
            net.evadeclient.gui.kit.Paint.rect(ctx, b - t, cross - 3, b, cross + 3, 0, c);
            if (b - a > 26) measureChip(ctx, String.valueOf(size), (a + b) / 2f, cross);
        } else {
            net.evadeclient.gui.kit.Paint.rect(ctx, cross, a, cross + t, b, 0, c);
            net.evadeclient.gui.kit.Paint.rect(ctx, cross - 3, a, cross + 3, a + t, 0, c);
            net.evadeclient.gui.kit.Paint.rect(ctx, cross - 3, b - t, cross + 3, b, 0, c);
            if (b - a > 18) measureChip(ctx, String.valueOf(size), cross, (a + b) / 2f);
        }
    }

    /** Outlines for every widget: a faint dashed frame at rest (so you can see what's editable), solid white under
     *  the mouse, accent with corner handles when picked; the lock glyph; and the readout chip. */
    private void drawOutlines(GuiGraphics ctx) {
        float kk = k;
        int sw = this.width, sh = this.height;
        int hudW = Math.round(sw / kk), hudH = Math.round(sh / kk);
        HudElementModule readout = resizing != null ? resizing : hoveredEl != null ? hoveredEl : selection.size() == 1 ? selection.iterator().next() : null;
        for (HudElementModule el : EvadeClient.modules.hudElements()) {
            if (!el.isEnabled()) continue;
            float x1 = gx(el, hudW) * kk, y1 = gy(el, hudH) * kk;
            float x2 = x1 + el.scaledWidth() * kk, y2 = y1 + el.scaledHeight() * kk;
            boolean sel = selection.contains(el) || (boxing && inBoxGui(el, hudW, hudH));
            boolean hov = el == hoveredEl;
            float o = 1.5f;
            if (sel) {
                net.evadeclient.gui.kit.Paint.ring(ctx, x1 - o, y1 - o, x2 + o, y2 + o, 1.5f, Tokens.A400, 1);
                if (!el.locked.get()) handles(ctx, x1 - o, y1 - o, x2 + o, y2 + o);
            } else if (hov) {
                net.evadeclient.gui.kit.Paint.ring(ctx, x1 - o, y1 - o, x2 + o, y2 + o, 1.5f, Theme.alpha(0xFFFFFFFF, 0.75f), 1);
            } else if (el.joinColumn > 0) {
                // Join Stacked Widgets: the column reads as the one panel it is in game, one frame around it all
                // with a faint tick where each widget starts (hover or select one to see its own box).
                float cy2 = y1 + el.joinColumn * kk;
                dashedRect(ctx, x1 - o, y1 - o, x2 + o, cy2 + o, Theme.alpha(0xFFFFFFFF, 0.28f));
            } else if (el.joinUp > 0) {
                net.evadeclient.gui.kit.Paint.rect(ctx, x1 - o, y1 - el.joinUp * kk, x1 - o + 4, y1 - el.joinUp * kk + 1f / Theme.deviceScale(ctx), 0, Theme.alpha(0xFFFFFFFF, 0.28f));
            } else {
                dashedRect(ctx, x1 - o, y1 - o, x2 + o, y2 + o, Theme.alpha(0xFFFFFFFF, 0.28f));
            }
            if (el.locked.get()) {
                float lx = x2 - 4, ly = y1 - 6;
                net.evadeclient.gui.kit.Paint.circle(ctx, lx, ly, 11, Tokens.N300);
                PanelGlyphs.draw(ctx, "lock", lx - 4, ly - 4, 8, sel || hov ? Tokens.A400 : Tokens.N900);
            }
        }
        // Under an open sheet (Add widget, Layouts, the shortcut sheet) the chip would be cut by its edge (CRITIQUE6).
        boolean sheet = pop != Pop.NONE;
        if (readout != null && readout.isEnabled() && !sheet) readoutChip(ctx, readout, hudW, hudH);
    }

    /** A 1 device px dashed frame (4 on, 3 off) with the dashes centred on each side. */
    private static void dashedRect(GuiGraphics ctx, float x1, float y1, float x2, float y2, int color) {
        float t = 1f / Theme.deviceScale(ctx), on = 4, off = 3;
        for (int side = 0; side < 4; side++) {
            boolean horiz = side < 2;
            float len = horiz ? x2 - x1 : y2 - y1;
            int n = Math.max(1, Math.round((len + off) / (on + off)));
            float step = (len + off) / n, dash = Math.max(1.5f, step - off);
            for (int i = 0; i < n; i++) {
                float a = (horiz ? x1 : y1) + i * step, b = Math.min(a + dash, horiz ? x2 : y2);
                if (side == 0) net.evadeclient.gui.kit.Paint.rect(ctx, a, y1, b, y1 + t, 0, color);
                else if (side == 1) net.evadeclient.gui.kit.Paint.rect(ctx, a, y2 - t, b, y2, 0, color);
                else if (side == 2) net.evadeclient.gui.kit.Paint.rect(ctx, x1, a, x1 + t, b, 0, color);
                else net.evadeclient.gui.kit.Paint.rect(ctx, x2 - t, a, x2, b, 0, color);
            }
        }
    }

    private boolean inBoxGui(HudElementModule el, int hudW, int hudH) {
        double x1 = Math.min(boxX0, boxX1), x2 = Math.max(boxX0, boxX1), y1 = Math.min(boxY0, boxY1), y2 = Math.max(boxY0, boxY1);
        int l = gx(el, hudW), t = gy(el, hudH);
        return l < x2 && l + el.scaledWidth() > x1 && t < y2 && t + el.scaledHeight() > y1;
    }

    /** Four white corner handles with a soft contact shadow. */
    private void handles(GuiGraphics ctx, float x1, float y1, float x2, float y2) {
        float s = 6;
        float[][] c = {{x1, y1}, {x2, y1}, {x1, y2}, {x2, y2}};
        for (float[] p : c) {
            // kept whole on the screen (2 px inset), even for a widget pushed against an edge
            p[0] = Math.max(2 + s / 2, Math.min(this.width - 2 - s / 2, p[0]));
            p[1] = Math.max(2 + s / 2, Math.min(this.height - 2 - s / 2, p[1]));
            if (net.evadeclient.gui.kit.Paint.gpu())
                net.evadeclient.render.ui.UiShape.shape(p[0] - s / 2, p[1] - s / 2, p[0] + s / 2, p[1] + s / 2).radius(1.2f)
                        .fill(Theme.alpha(0xFF000000, 0.5f)).asShadow(1.2f, 0.6f, false).draw(ctx);
            net.evadeclient.gui.kit.Paint.rect(ctx, p[0] - s / 2, p[1] - s / 2, p[0] + s / 2, p[1] + s / 2, 1.2f, 0xFFFFFFFF);
            net.evadeclient.gui.kit.Paint.ring(ctx, p[0] - s / 2, p[1] - s / 2, p[0] + s / 2, p[1] + s / 2, 1.2f, Tokens.A500, 1);
        }
    }

    /**
     * "FPS  x 8  y 6  92×18  100%": 6 above the widget; when that hits the screen edge, another widget or the dock,
     * below it, then to its right, then its left (the first spot that's clear; failing that, the one covering least).
     */
    private void readoutChip(GuiGraphics ctx, HudElementModule el, int hudW, int hudH) {
        int x = gx(el, hudW), y = gy(el, hudH), w = el.scaledWidth(), h = el.scaledHeight();
        // The name in the text face, then the live numbers in the mono one: place, size, scale.
        String name = el.getName(), at = "x " + x + "  y " + y, size = w + "×" + h, pct = Math.round(el.scale.get() * 100) + "%";
        String note = (el.locked.get() ? net.evadeclient.util.Lang.tr("Locked") : "")
                + (selection.size() > 1 && selection.contains(el) ? (el.locked.get() ? "  " : "") + "+" + (selection.size() - 1) : "");
        int gap = 10, nameW = kit.width(name, Role.TINY), atW = tab(at), sizeW = tab(size), pctW = tab(pct), noteW = note.isEmpty() ? 0 : kit.width(note, Role.TINY) + gap;
        int tw = 16 + nameW + gap + atW + gap + sizeW + gap + pctW + noteW + 8, th = 18; // the dot before, 8 after
        float kk = k;
        float gx1 = x * kk, gy1 = y * kk, gx2 = (x + w) * kk, gy2 = (y + h) * kk;
        float[][] spots = {
                {gx1, gy1 - 6 - th}, {gx1, gy2 + 6},
                {gx2 + 8, (gy1 + gy2) / 2f - th / 2f}, {gx1 - 8 - tw, (gy1 + gy2) / 2f - th / 2f}};
        float cx1 = spots[1][0], cy1 = spots[1][1], best = Float.MAX_VALUE;
        for (float[] sp : spots) {
            float sx = Math.max(4, Math.min(sp[0], this.width - tw - 4)), sy = Math.max(4, Math.min(sp[1], this.height - th - 4));
            // clear of every widget (this one included) and the dock wins outright; otherwise the spot that covers least
            float cover = chipCover(sx, sy, tw, th, hudW, hudH);
            if (cover < best) { best = cover; cx1 = sx; cy1 = sy; }
            if (cover <= 0) break;
        }
        cx1 = Math.max(4, Math.min(cx1, this.width - tw - 4));
        cy1 = Math.max(4, Math.min(cy1, this.height - th - 4));
        net.evadeclient.gui.kit.Paint.surface(ctx, cx1, cy1, cx1 + tw, cy1 + th, th / 2f, Tokens.E4.withFill(Theme.alpha(Tokens.N200, 0.97f)), 0, Float.NaN);
        net.evadeclient.gui.kit.Paint.circle(ctx, cx1 + 9, cy1 + th / 2f, 5, el.locked.get() ? Tokens.N600 : Tokens.A500);
        float my = cy1 + th / 2f;
        int tx = Math.round(cx1 + 16), ty = Math.round(UiFont.centredY(Role.TINY, my, kit.smooth));
        kit.textCentredY(name, tx, my, Tokens.N950, Role.TINY);
        tx += nameW + gap;
        // The numbers being changed right now are the bright ones.
        UiFont.drawTabular(ctx, font, at, tx, ty, resizing == null ? Tokens.N950 : Tokens.N800, Role.TINY, kit.smooth);
        tx += atW + gap;
        UiFont.drawTabular(ctx, font, size, tx, ty, Tokens.N800, Role.TINY, kit.smooth);
        tx += sizeW + gap;
        UiFont.drawTabular(ctx, font, pct, tx, ty, resizing != null ? Tokens.N950 : Tokens.N800, Role.TINY, kit.smooth);
        if (!note.isEmpty()) kit.textCentredY(note, tx + pctW + gap, my, Tokens.N700, Role.TINY);
    }

    private int tab(String s) { return UiFont.tabularWidth(font, s, Role.TINY, kit.smooth); }

    /** How much of the widgets and the dock a chip at (x, y) w x h (GUI px) would cover (0 = clear). */
    private float chipCover(float x, float y, float w, float h, int hudW, int hudH) {
        return ovl(x, y, w, h, dockX1, dockY1, dockX2, dockY2) * 4 // covering the dock is worst
                + widgetCover(x, y, w, h, hudW, hudH);
    }

    /** How much of the widgets a box at (x, y) w x h (GUI px) would cover (0 = clear). */
    private float widgetCover(float x, float y, float w, float h, int hudW, int hudH) {
        float kk = k, sum = 0;
        for (HudElementModule o : EvadeClient.modules.hudElements()) {
            if (!o.isEnabled()) continue;
            float ox1 = gx(o, hudW) * kk - 2, oy1 = gy(o, hudH) * kk - 2;
            sum += ovl(x, y, w, h, ox1, oy1, ox1 + o.scaledWidth() * kk + 4, oy1 + o.scaledHeight() * kk + 4);
        }
        return sum;
    }

    private static float ovl(float x, float y, float w, float h, float x1, float y1, float x2, float y2) {
        return Math.max(0, Math.min(x + w, x2) - Math.max(x, x1)) * Math.max(0, Math.min(y + h, y2) - Math.max(y, y1));
    }

    // ---- the dock ----------------------------------------------------------------------------------------

    private static final int DOCK_H = 36, BTN = 26;

    /** One dock entry: an icon button, a labelled button, a divider or the primary Done. */
    private record DockItem(String id, String glyph, String label, String tip, boolean enabled, boolean on, Runnable run) {}

    private List<DockItem> dockItems() {
        List<DockItem> out = new ArrayList<>();
        out.add(new DockItem("undo", "undo", null, "Undo (Ctrl+Z)", !undo.isEmpty(), false, this::undo));
        out.add(new DockItem("redo", "redo", null, "Redo (Ctrl+Y)", !redo.isEmpty(), false, this::redo));
        out.add(null);
        out.add(new DockItem("add", "plus", "Add widget", null, true, pop == Pop.ADD, () -> togglePop(Pop.ADD, -1, -1)));
        out.add(new DockItem("layouts", "hud", "Layouts", null, true, pop == Pop.LAYOUTS, () -> togglePop(Pop.LAYOUTS, -1, -1)));
        pruneSelection();
        if (selection.size() >= 2) {
            out.add(null);
            String[][] al = {{"Left", "align_left"}, {"Center", "align_hcenter"}, {"Right", "align_right"},
                    {"Top", "align_top"}, {"Middle", "align_vcenter"}, {"Bottom", "align_bottom"}};
            for (String[] a : al) out.add(new DockItem("align:" + a[0], a[1], null, "Align " + a[0].toLowerCase(java.util.Locale.ROOT), true, false, () -> align(a[0])));
            if (selection.size() >= 3) {
                out.add(new DockItem("space:h", "dist_h", null, "Space evenly across", true, false, () -> distribute(true)));
                out.add(new DockItem("space:v", "dist_v", null, "Space evenly down", true, false, () -> distribute(false)));
            }
        }
        if (!selection.isEmpty()) {
            out.add(null);
            boolean allLocked = selection.stream().allMatch(e -> e.locked.get());
            out.add(new DockItem("lock", allLocked ? "lock" : "unlock", null, allLocked ? "Unlock (L)" : "Lock in place (L)", true, allLocked,
                    () -> toggleLock(new ArrayList<>(selection))));
            out.add(new DockItem("hide", "eye_off", null, "Hide (Delete)", true, false, () -> hide(new ArrayList<>(selection))));
            if (selection.stream().anyMatch(net.evadeclient.hud.HudStacks::inStack))
                out.add(new DockItem("unstack", "layers", null, "Unstack: move them on their own again", true, true, this::unstackSelection));
            else if (selection.size() >= 2)
                out.add(new DockItem("stack", "layers", null, "Stack: they move together, one under another", true, false, this::stackSelection));
        }
        out.add(null);
        out.add(new DockItem("sample", "flask", null, sample ? "Sample combat data on (P)" : "Showing live data. Preview with samples (P)", true, sample,
                () -> sample = !sample));
        out.add(new DockItem("grid", "grid", null, grid() ? "Grid on (G)" : "Snap to a grid (G)", true, grid(), () -> settings().hudGrid.set(!grid())));
        out.add(new DockItem("help", "help", null, "Shortcuts (?)", true, pop == Pop.HELP, () -> togglePop(Pop.HELP, -1, -1)));
        return out;
    }

    /** Dock labels: LABEL, one step up where GUI scale 1 would make it too small to read (the legibility floor). */
    private static Role dockRole() { return UiFont.floorRole(Role.LABEL, Theme.gs()); }

    /** On a narrow screen the dock drops its labels (icons with tooltips). */
    private boolean compactDock() { return this.width < 640; }

    private int itemWidth(DockItem d) {
        if (d == null) return 9;
        if (d.label() != null && compactDock()) return BTN;
        if (d.label() != null) return Math.max(net.evadeclient.gui.kit.Button.width(kit, d.label(), net.evadeclient.gui.kit.Button.Size.SM, null, false) + 14,
                25 + kit.width(d.label(), dockRole()) + 10);
        return BTN;
    }

    /** The dock's spot: just above the hotbar, or the nearest spot (never over the crosshair) where it covers no widget. */
    private int dockHome(int w) {
        int sw = this.width, sh = this.height, home = Math.max(sh / 2, sh - 74 - DOCK_H);
        int hudW = Math.round(sw / k), hudH = Math.round(sh / k);
        int best = home;
        float least = Float.MAX_VALUE;
        for (int y = home; y >= Math.min(home, sh / 2 + 12); y -= 2) {
            float c = widgetCover((sw - w) / 2f, y - 2, w, DOCK_H + 4, hudW, hudH);
            if (c < least) { least = c; best = y; }
            if (c == 0) return y;
        }
        // No room up there on a small window: over the hotbar.
        for (int y = home + 2; y <= sh - DOCK_H - 6; y += 2) {
            float c = widgetCover((sw - w) / 2f, y - 2, w, DOCK_H + 4, hudW, hudH);
            if (c < least) { least = c; best = y; }
            if (c == 0) break;
        }
        return best;
    }

    /** Test hook: how much of the widgets the dock and its hint covered last frame (GUI px squared). */
    public float dockCoverForTest() { return dockCover; }
    private float dockCover;
    public void showHintForTest() { showHint = true; openedAt = System.currentTimeMillis(); }

    private void drawDock(GuiGraphics ctx, int mx, int my) {
        List<DockItem> items = dockItems();
        int doneW = net.evadeclient.gui.kit.Button.width(kit, "Done", net.evadeclient.gui.kit.Button.Size.MD, null, false);
        int w = 10 + doneW;
        for (DockItem d : items) w += itemWidth(d) + 2;
        w += 6;
        int sw = this.width, sh = this.height;
        // Above the hotbar, hearts and action-bar text, clear of the widgets; at the top while the widget under the
        // mouse is down there.
        int y = dockHome(w), home = Math.max(sh / 2, sh - 74 - DOCK_H);
        HudElementModule over = hoveredEl;
        if (over != null) {
            int hudH = Math.round(sh / k);
            float ob = (gy(over, hudH) + over.scaledHeight()) * k;
            if (y == home && ob > y - 6) y = 10;
        }
        float wa = kit.anim("dock#w", w, Motion.SMOOTH);
        float ya = kit.anim("dock#y", y, Motion.SMOOTH);
        int x1 = Math.round((sw - wa) / 2f), y1 = Math.round(ya);
        int x2 = x1 + Math.round(wa), y2 = y1 + DOCK_H;
        dockX1 = x1; dockY1 = y1; dockX2 = x2; dockY2 = y2;
        // A sheet opened from the dock takes the focus: the dock steps back to 40% under it.
        float dockFade = Theme.fade;
        Theme.fade = dockFade * (1f - 0.6f * kit.anim("dock#dim", pop != Pop.NONE ? 1f : 0f, Motion.SMOOTH));
        try {
        // Evade Glass (DOCK): the live game bends through the dock's lip (the editor is a screen, not the HUD).
        if (net.evadeclient.render.ui.Glass.on())
            net.evadeclient.gui.kit.Paint.glass(ctx, x1, y1, x2, y2, 12, net.evadeclient.gui.kit.GlassStyle.DOCK, 0, mx, my, 0, 0);
        else net.evadeclient.gui.kit.Paint.surface(ctx, x1, y1, x2, y2, 12, Tokens.E4, 0, mx - x1);
        kit.barrier("dock", x1, y1, x2, y2, null);
        int x = x1 + 6, cy = y1 + DOCK_H / 2;
        var m = ctx.pose();
        ctx.enableScissor(x1, y1, x2, y2);
        try {
            for (DockItem d : items) {
                if (d == null) {
                    net.evadeclient.gui.kit.Paint.rect(ctx, x + 4, cy - 9, x + 5, cy + 9, 0, Theme.alpha(Tokens.LINE, 0.08f));
                    x += 9 + 2;
                    continue;
                }
                if (d.label() != null && !compactDock()) {
                    int bw = itemWidth(d);
                    if (d.id().equals("add")) addBtnCx = x + bw / 2;
                    if (d.id().equals("layouts")) layoutsBtnCx = x + bw / 2;
                    dockLabelButton(ctx, d, x, cy - 13, bw, 26);
                    x += bw + 2;
                } else {
                    if (d.id().equals("add")) addBtnCx = x + BTN / 2;
                    if (d.id().equals("layouts")) layoutsBtnCx = x + BTN / 2;
                    PanelGlyphs.button(kit, "dock:" + d.id(), x, cy - BTN / 2, BTN, d.glyph(), d.tip() != null ? d.tip() : d.label(), d.enabled(), d.on(),
                            b -> { if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) d.run().run(); });
                    x += BTN + 2;
                }
            }
            int dx = x2 - 6 - doneW;
            net.evadeclient.gui.kit.Button.draw(kit, "dock:done", dx, cy - 12, doneW, net.evadeclient.gui.kit.Button.Size.MD,
                    net.evadeclient.gui.kit.Button.Variant.SECONDARY, "Done", null, true, this::onClose);
        } finally {
            ctx.disableScissor();
        }
        } finally {
            Theme.fade = dockFade;
        }
        // A one-time hint for the shortcuts, fading after a few seconds.
        long age = System.currentTimeMillis() - openedAt;
        dockCover = widgetCover(x1 + 2, y1 + 2, x2 - x1 - 4, DOCK_H - 4, Math.round(sw / k), Math.round(sh / k));
        if (showHint && age < 7000 && pop == Pop.NONE) {
            float a = age < 5500 ? 1f : 1f - (age - 5500) / 1500f;
            float fd = Theme.fade;
            Theme.fade = fd * a;
            String hint = "Press ? for every shortcut";
            int hw = kit.width(hint, Role.SMALL) + 18;
            int hx = (sw - hw) / 2, hy = y1 < sh / 2 ? y2 + 6 : y1 - 22;
            // Above the dock, or under it (over the hotbar) when a widget is up there.
            int hudW = Math.round(sw / k), hudH = Math.round(sh / k);
            if (y1 >= sh / 2 && widgetCover(hx, hy, hw, 16, hudW, hudH) > widgetCover(hx, y2 + 6, hw, 16, hudW, hudH)) hy = y2 + 6;
            dockCover += widgetCover(hx + 2, hy + 2, hw - 4, 12, hudW, hudH);
            net.evadeclient.gui.kit.Paint.pill(ctx, hx, hy, hx + hw, hy + 16, Theme.alpha(Tokens.N300, 0.92f));
            kit.textCentredY(hint, hx + 9, hy + 8, Tokens.N900, Role.SMALL);
            Theme.fade = fd;
        }
    }

    /** A ghost button with a glyph and a label (Add widget, Layouts), lit while its popover is open. */
    private void dockLabelButton(GuiGraphics ctx, DockItem d, int x, int y, int w, int h) {
        String id = "dock:" + d.id();
        int st = kit.state(id, x, y, x + w, y + h, true);
        float hov = kit.anim(id + "#h", (st & net.evadeclient.gui.kit.Kit.HOVER) != 0 ? 1f : 0f);
        if (d.on()) net.evadeclient.gui.kit.Paint.rect(ctx, x, y, x + w, y + h, Tokens.R_SM, Tokens.N350);
        else if (hov > 0.01f) net.evadeclient.gui.kit.Paint.rect(ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.N250, 0.8f * hov));
        int col = d.on() ? Tokens.N950 : Theme.lerpColor(Tokens.N800, Tokens.N950, hov);
        PanelGlyphs.draw(ctx, d.glyph(), x + 8, y + h / 2f - 6, 12, col);
        kit.textCentredY(d.label(), x + 25, y + h / 2f, col, dockRole());
        if ((st & net.evadeclient.gui.kit.Kit.FOCUSED) != 0)
            net.evadeclient.gui.kit.Paint.focusRing(kit, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        kit.hit(id, x, y, x + w, y + h, d.run());
    }

    // ---- popovers ----------------------------------------------------------------------------------------

    /** Open {@code p} (or close it when it is open). From a right-click, (hx, hy) is where a new widget goes. */
    private void togglePop(Pop p, int hx, int hy) {
        if (pop == p && hx < 0) { pop = Pop.NONE; return; }
        pop = p;
        popAt = System.currentTimeMillis();
        addScroll = 0;
        addAtX = hx;
        addAtY = hy;
        net.evadeclient.gui.kit.SearchField.set(kit, "add#q", "");
        if (p == Pop.ADD) kit.focus("add#q", false);
        addTab = "All";
        if (hx >= 0) { popX = Math.round(hx * k / cs); popY = Math.round(hy * k / cs); popAbove = false; }
        popFromDock = hx < 0;
        if (popFromDock) anchorToDock();
    }

    private boolean popFromDock;

    /** Anchor the open popover to the dock button that opened it: centred on it, 8 off the dock (every frame, so it
     *  follows the dock when it moves). */
    private void anchorToDock() {
        int bcx = pop == Pop.ADD ? addBtnCx : pop == Pop.LAYOUTS ? layoutsBtnCx : -1;
        popX = bcx > 0 ? bcx : (dockX1 + dockX2) / 2;
        popY = dockY1 < this.height / 2 ? dockY2 + 8 : dockY1 - 8;
        popAbove = dockY1 >= this.height / 2;
    }

    private void closePop() {
        pop = Pop.NONE;
        if (kit.isFocused("add#q")) kit.focus(null, false);
    }

    private void drawPopover(GuiGraphics ctx, int mx, int my) {
        if (pop == Pop.NONE) { popX1 = popY1 = popX2 = popY2 = 0; return; }
        if (popFromDock && dockY2 > 0) anchorToDock();
        float t = Motion.level() == Motion.Level.OFF ? 1f : Motion.standard(Motion.clamp01((System.currentTimeMillis() - popAt) / (float) Motion.DUR_QUICK));
        float fd = Theme.fade;
        Theme.fade = fd * t;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            if (Motion.decorative()) m.translate(0, (1 - t) * (popAbove ? 4 : -4));
            switch (pop) {
                case ADD -> drawAdd(ctx, mx, my);
                case LAYOUTS -> drawLayouts(ctx, mx, my);
                case HELP -> drawHelp(ctx);
                case MENU -> drawMenu(ctx);
                default -> { }
            }
        } finally {
            m.popMatrix();
            Theme.fade = fd;
        }
    }

    /** Places a w x h popover at the anchor, kept on screen; registers the outside-click barrier. */
    private int[] placePop(int w, int h, boolean centred) {
        int sw = this.width, sh = this.height;
        kit.barrier("pop#outside", 0, 0, sw, sh, this::closePop);
        // Anchored to the dock: the whole sheet stays on its side of the dock (8 off it), shortened to fit.
        if (popFromDock && dockY2 > 0) h = Math.max(120, Math.min(h, popAbove ? popY - 6 : sh - popY - 6));
        int x = centred ? popX - w / 2 : popX;
        int y = popAbove ? popY - h : popY;
        x = Math.max(6, Math.min(sw - w - 6, x));
        y = Math.max(6, Math.min(sh - h - 6, y));
        // Opened at the mouse: never over the dock (above it when there is room, else below it).
        if (!popFromDock && dockY2 > 0 && x < dockX2 && x + w > dockX1 && y < dockY2 && y + h > dockY1) {
            if (dockY1 - 14 >= 160) { h = Math.min(h, dockY1 - 14); y = dockY1 - 8 - h; }
            else y = Math.min(sh - h - 6, dockY2 + 8);
        }
        popX1 = x; popY1 = y; popX2 = x + w; popY2 = y + h;
        net.evadeclient.gui.kit.Paint.surface(kit.ctx, x, y, x + w, y + h, Tokens.R_MD, Tokens.E4.withFill(Theme.alpha(Tokens.N200, 0.98f)), 0, Float.NaN);
        kit.barrier("pop#body", x, y, x + w, y + h, null);
        return new int[]{x, y};
    }

    // ---- Add widget: categories, a glyph per widget, a live preview -------------------------------------------

    private static final List<String> CATEGORIES = List.of("All", "Info", "Combat", "Movement", "World", "Social", "Custom");

    /** The widget's category and glyph, from its name: {category, glyph}. */
    public static String[] kind(HudElementModule el) {
        String n = el.getName().toLowerCase(java.util.Locale.ROOT);
        String[][] table = {
                {"custom", "Custom", "text"}, {"example", "Custom", "hud"}, {"text", "Custom", "text"},
                {"keystroke", "Combat", "keyboard"}, {"cps", "Combat", "controls"}, {"combo", "Combat", "sword"},
                {"reach", "Combat", "sword"}, {"hit", "Combat", "sword"}, {"armor", "Combat", "shield"}, {"armour", "Combat", "shield"},
                {"potion", "Combat", "flask"}, {"effect", "Combat", "flask"}, {"totem", "Combat", "heart"}, {"arrow", "Combat", "sword"},
                {"cooldown", "Combat", "clock"}, {"pearl", "Combat", "clock"},
                {"speed", "Movement", "bolt"}, {"sprint", "Movement", "bolt"}, {"jump", "Movement", "bolt"}, {"velocity", "Movement", "bolt"},
                {"coord", "World", "pin"}, {"compass", "World", "compass"}, {"direction", "World", "compass"}, {"minimap", "World", "map"},
                {"map", "World", "map"}, {"biome", "World", "map"}, {"clock", "World", "clock"}, {"day", "World", "clock"},
                {"time", "World", "clock"}, {"weather", "World", "visuals"}, {"light", "World", "visuals"},
                {"saturation", "World", "heart"}, {"food", "World", "heart"}, {"tnt", "World", "warn"}, {"schematic", "World", "schematic"},
                {"bedwars", "Combat", "bed"}, {"bed wars", "Combat", "bed"}, {"party", "Social", "users"}, {"friend", "Social", "users"},
                {"hypixel", "Social", "server"}, {"player", "Social", "users"}, {"chat", "Social", "chat"}, {"server", "Info", "server"},
                {"fps", "Info", "gauge"}, {"ping", "Info", "server"}, {"memory", "Info", "layers"}, {"tps", "Info", "gauge"},
                {"connection", "Info", "server"}, {"list", "Info", "list"}, {"scoreboard", "Info", "list"},
        };
        String glyph = GLYPHS.getOrDefault(el.getName().replaceAll(" \\d+$", ""), null);
        for (String[] t : table) if (n.contains(t[0])) return new String[]{t[1], glyph != null ? glyph : t[2]};
        return new String[]{"Info", glyph != null ? glyph : "hud"};
    }

    /** One glyph per widget, so no two rows in Add widget look alike. */
    private static final Map<String, String> GLYPHS = Map.ofEntries(
            Map.entry("AFK Timer", "hub:face"), Map.entry("Action Bar", "hub:bar"), Map.entry("Armor HUD", "hub:armor"), Map.entry("BedWars Helper", "hub:bed"),
            Map.entry("CPS", "hub:mouse"), Map.entry("Clock", "hub:clock"), Map.entry("Combo Counter", "hub:sword"),
            Map.entry("Connection Watch", "hub:wifi"), Map.entry("Cooldowns", "hub:hourglass"), Map.entry("Coordinates", "pin"),
            Map.entry("Custom Text", "hub:text"), Map.entry("Day Counter", "hub:sun"), Map.entry("Direction HUD", "hub:compass"),
            Map.entry("FPS", "hub:gauge"), Map.entry("Frame Profiler", "hub:bars"), Map.entry("Frame Time Graph", "hub:graph"),
            Map.entry("Inventory Viewer", "hub:grid"), Map.entry("Item Counter", "hub:hash"), Map.entry("Jump Timing", "hub:trophy"), Map.entry("Keystrokes", "keyboard"),
            Map.entry("Look Info", "hub:highlight"), Map.entry("Memory", "hub:chip"), Map.entry("Minimap", "map"),
            Map.entry("Module List", "hub:list_ordered"), Map.entry("Network", "hub:broadcast"), Map.entry("Pack Display", "hub:cube"),
            Map.entry("Paper Doll", "hub:person"), Map.entry("Ping Graph", "hub:lines"), Map.entry("Ping", "hub:ping"),
            Map.entry("Playtime", "hub:play"), Map.entry("Potion Effects", "hub:potion"), Map.entry("Reach Display", "hub:ruler"),
            Map.entry("Saturation", "hub:apple"), Map.entry("Schematic Materials", "schematic"), Map.entry("Scoreboard", "hub:table"),
            Map.entry("Server Address", "server"), Map.entry("Server TPS", "hub:orbit"), Map.entry("Speed", "hub:motion"), Map.entry("Target HUD", "hub:sword"), Map.entry("Team HUD", "hub:heart"), Map.entry("Energy Bar", "hub:chart"),
            Map.entry("Stopwatch", "hub:stopwatch"), Map.entry("Subtitles", "hub:speaker"), Map.entry("Tech Info", "hub:brackets"),
            Map.entry("Titles", "hub:tooltip"), Map.entry("Toggle Sprint", "hub:sprint"), Map.entry("Totem Counter", "hub:heart"),
            Map.entry("Watermark", "hub:watermark"));

    /** Custom Text 1, 2, 3 show as one row ("Custom text", with how many are free); this is how many. */
    private int customFree;

    private static boolean customText(HudElementModule el) { return el.getName().startsWith("Custom Text"); }

    /** Widgets left out of Add widget (the screenshot runs hide the gametest's example add-ons). */
    public static java.util.function.Predicate<HudElementModule> hideFromAdd = el -> false;

    private List<HudElementModule> addable() {
        String q = net.evadeclient.gui.kit.SearchField.text(kit, "add#q").strip().toLowerCase(java.util.Locale.ROOT);
        List<HudElementModule> off = new ArrayList<>();
        for (HudElementModule el : EvadeClient.modules.hudElements())
            if (!el.isEnabled() && HudLayout.ownsVisibility(el) && !hideFromAdd.test(el)
                    && (addTab.equals("All") || kind(el)[0].equals(addTab))
                    && (q.isEmpty() || el.getName().toLowerCase(java.util.Locale.ROOT).contains(q)
                    || el.getDescription().toLowerCase(java.util.Locale.ROOT).contains(q))) off.add(el);
        off.sort(Comparator.comparing(HudElementModule::getName, String.CASE_INSENSITIVE_ORDER));
        // The numbered Custom Text widgets are one row: adding takes the first free one.
        customFree = (int) off.stream().filter(HudEditorScreen::customText).count();
        boolean[] seen = {false};
        off.removeIf(el -> customText(el) && (seen[0] || !(seen[0] = true)));
        return off;
    }

    private static final int ADD_W = 560, ADD_H = 420, ADD_ROW = 34;
    /** The row the mouse was last over (its widget is previewed on the right). */
    private HudElementModule addHover;

    private void drawAdd(GuiGraphics ctx, int mx, int my) {
        List<HudElementModule> list = addable();
        int[] p = placePop(Math.min(ADD_W, this.width - 24), ADD_H, addAtX < 0);
        int px0 = p[0], py0 = p[1], addW = popX2 - popX1, addH = popY2 - popY1;
        int previewW = addW >= 480 ? 184 : addW >= 380 ? 128 : 0;
        int x = px0 + 12, y = py0 + 12, w = addW - 24;
        kit.text("Add widget", x, y + 1, Tokens.N950, Role.STRONG);
        String n = net.evadeclient.util.Lang.fmt("{0} to add", list.size());
        kit.text(n, x + w - kit.width(n, Role.SMALL), y + 2, Tokens.N700, Role.SMALL);
        y += 18;
        net.evadeclient.gui.kit.SearchField.draw(kit, "add#q", x, y, w, "Search widgets", null, true);
        y += net.evadeclient.gui.kit.SearchField.H + 6;
        net.evadeclient.gui.kit.Tabs.draw(kit, "add#tabs", x, y, w, CATEGORIES, addTab, t -> { addTab = t; addScroll = 0; });
        y += net.evadeclient.gui.kit.Tabs.H + 6;
        // The list on the left, the live preview of the hovered (or first) widget on the right.
        int listW = previewW > 0 ? w - previewW - 10 : w, listH = py0 + addH - 12 - y;
        int max = Math.max(0, list.size() * ADD_ROW - listH);
        addScroll = Math.max(0, Math.min(max, addScroll));
        float sc = kit.anim("add#scroll", addScroll, Motion.SMOOTH);
        HudElementModule hov = null;
        ctx.enableScissor(x - 4, y, x + listW + 4, y + listH);
        kit.clipHits(x - 4, y, x + listW + 4, y + listH);
        try {
            if (list.isEmpty()) {
                boolean blank = net.evadeclient.gui.kit.SearchField.text(kit, "add#q").isBlank();
                String msg = blank ? (addTab.equals("All") ? "Every widget is already on" : net.evadeclient.util.Lang.fmt("All {0} widgets are on", net.evadeclient.util.Lang.tr(addTab).toLowerCase(java.util.Locale.ROOT))) : "Nothing matches";
                net.evadeclient.gui.kit.Paint.circle(ctx, x + listW / 2f, y + 40, 40, Tokens.N250);
                Icons.draw(ctx, blank ? "check" : "search", x + listW / 2 - 9, y + 31, 18, Tokens.N700);
                kit.textCentredY(msg, x + (listW - kit.width(msg, Role.SMALL)) / 2, y + 74, Tokens.N800, Role.SMALL);
            }
            // Pick the previewed row before drawing, so it's marked on the first frame too.
            if (addHover == null || !list.contains(addHover)) addHover = list.isEmpty() ? null : list.get(0);
            for (int i = 0; i < list.size(); i++) {
                int ry = y + i * ADD_ROW - Math.round(sc);
                if (ry + ADD_ROW < y || ry > y + listH) continue;
                HudElementModule el = list.get(i);
                String id = "add:" + el.getName();
                int st = kit.state(id, x, ry, x + listW, ry + ADD_ROW - 2, true);
                boolean over = (st & net.evadeclient.gui.kit.Kit.HOVER) != 0;
                if (over) hov = el;
                float hv = kit.anim(id + "#h", over ? 1f : 0f);
                // The previewed row keeps a soft fill so the preview on the right says which row it shows (CRITIQUE11).
                float shown = previewW > 0 && el == addHover ? 0.7f : 0f;
                float fill = Math.max(hv, shown);
                if (fill > 0.01f) net.evadeclient.gui.kit.Paint.rect(ctx, x, ry, x + listW, ry + ADD_ROW - 2, Tokens.R_SM, Theme.alpha(Tokens.N350, fill));
                String[] kd = kind(el);
                net.evadeclient.gui.kit.Paint.rect(ctx, x + 4, ry + 5, x + 26, ry + 27, Tokens.R_XS, Theme.lerpColor(Tokens.N250, Tokens.N400, hv));
                PanelGlyphs.draw(ctx, kd[1], x + 8, ry + 9, 14, Theme.lerpColor(Tokens.N800, Tokens.N950, hv));
                String name = customText(el) ? "Custom text" : el.getName();
                kit.textCentredY(kit.ellipsize(name, Role.STRONG, listW - 60), x + 34, ry + 11, Tokens.N950, Role.STRONG);
                if (customText(el) && customFree > 1) {
                    String c = net.evadeclient.util.Lang.fmt("{0} free", customFree);
                    int nx = x + 34 + kit.width(name, Role.STRONG) + 6;
                    int cw0 = kit.width(c, Role.TINY) + 10;
                    net.evadeclient.gui.kit.Paint.pill(ctx, nx, ry + 5, nx + cw0, ry + 17, Tokens.N250);
                    kit.textCentredY(c, nx + 5, ry + 11, Tokens.N800, Role.TINY);
                }
                String about = kit.ellipsize(el.getDescription(), Role.SMALL, listW - 40);
                kit.textCentredY(about, x + 34, ry + 23, Tokens.N700, Role.SMALL);
                // Cut short in the narrow list: the whole description on hover.
                if (!about.equals(el.getDescription())) kit.tooltip(id, el.getDescription(), null, x, ry, x + listW, ry + ADD_ROW - 2);
                if (hv > 0.01f) PanelGlyphs.draw(ctx, "plus", x + listW - 18, ry + 10, 12, Tokens.N900);
                if ((st & net.evadeclient.gui.kit.Kit.FOCUSED) != 0)
                    net.evadeclient.gui.kit.Paint.focusRing(kit, x, ry, x + listW, ry + ADD_ROW - 2, Tokens.R_SM, Tokens.FOCUS_RING);
                int ax = addAtX, ay = addAtY;
                kit.hit(id, x, ry, x + listW, ry + ADD_ROW - 2, () -> { closePop(); addWidget(el, ax, ay); });
            }
        } finally {
            kit.unclipHits();
            ctx.disableScissor();
        }
        if (max > 0) {
            net.evadeclient.gui.kit.Scrollbar.edgeFades(kit, x - 4, y, x + listW + 4, y + listH, Theme.alpha(Tokens.N200, 0.98f), sc > 1, sc < max - 1);
            net.evadeclient.gui.kit.Scrollbar.draw(kit, "add#bar", x + listW + 6, y, y + listH, sc, max, v -> { addScroll = v; kit.snapAnim("add#scroll", v); });
        }
        if (hov != null) addHover = hov;
        if (addHover == null || !list.contains(addHover)) addHover = list.isEmpty() ? null : list.get(0);
        if (previewW > 0) preview(ctx, addHover, x + listW + 10, y, previewW, listH);
    }

    /** A live preview of {@code el} (drawn with sample content, as the editor does) in a sunken box, with its name. */
    private void preview(GuiGraphics ctx, HudElementModule el, int x, int y, int w, int h) {
        if (el != null) {
            // The pane is as tall as what it shows (+12), not the whole list's height.
            int bw0 = w - 12, bh0 = Math.max(48, Math.min(h - 110, Math.round(bw0 * 0.62f)));
            int names = kit.wrap(customText(el) ? "Custom text" : el.getName(), Role.STRONG, bw0, 2).size();
            int descs = kit.wrap(el.getDescription(), Role.SMALL, bw0, 8).size();
            h = Math.min(h, 24 + bh0 + 10 + names * 13 + 16 + descs * 11 + 12);
        }
        net.evadeclient.gui.kit.Paint.surface(ctx, x, y, x + w, y + h, Tokens.R_SM, Tokens.SUNKEN.withFill(Tokens.N100), 0, Float.NaN);
        UiFont.caps(ctx, font, "PREVIEW", x + 8, y + 8, Tokens.N600, Role.CAPS, 0.9f, kit.smooth);
        if (el == null) return;
        int bx = x + 6, by = y + 24, bw = w - 12, bh = Math.max(48, Math.min(h - 110, Math.round(bw * 0.62f)));
        net.evadeclient.gui.kit.Paint.vgradient(ctx, bx, by, bx + bw, by + bh, Tokens.R_XS, 0xFF6F8FB8, 0xFF4E6B3A); // a sky-to-grass backdrop
        float kk = k;
        int hudW = Math.round(this.width / kk), hudH = Math.round(this.height / kk);
        int ew = Math.max(8, el.scaledWidth()), eh = Math.max(8, el.scaledHeight());
        float f = Math.min(0.75f * kk, Math.min((bw - 8) / (float) ew, (bh - 8) / (float) eh));
        var m = ctx.pose();
        ctx.enableScissor(bx, by, bx + bw, by + bh);
        m.pushMatrix();
        try {
            m.translate(bx + (bw - ew * f) / 2f, by + (bh - eh * f) / 2f);
            m.scale(f, f);
            m.translate(-el.resolveX(hudW), -el.resolveY(hudH));
            el.renderScaled(ctx, hudW, hudH, true);
        } catch (Throwable t) {
            // no preview for this one
        } finally {
            m.popMatrix();
            ctx.disableScissor();
        }
        int ty = by + bh + 10;
        for (String l : kit.wrap(customText(el) ? "Custom text" : el.getName(), Role.STRONG, bw, 2)) { kit.text(l, bx, ty, Tokens.N950, Role.STRONG); ty += 13; }
        kit.text(kind(el)[0], bx, ty, Tokens.N600, Role.SMALL);
        ty += 16;
        // What it shows, so the pane is never half empty: as many lines as fit.
        int lines = Math.max(0, (y + h - 8 - ty) / 11);
        if (lines > 0) for (String l : kit.wrap(el.getDescription(), Role.SMALL, bw, lines)) { kit.text(l, bx, ty, Tokens.N800, Role.SMALL); ty += 11; }
    }

    // ---- right-click menu ------------------------------------------------------------------------------------

    private void drawMenu(GuiGraphics ctx) {
        HudElementModule el = menuEl;
        if (el == null || !el.isEnabled()) { closePop(); return; }
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"settings", "Settings…", "settings"});
        rows.add(new String[]{"lock", el.locked.get() ? "Unlock" : "Lock in place", el.locked.get() ? "unlock" : "lock", "L"});
        rows.add(new String[]{"reset", "Reset position", "reset", "R"});
        rows.add(new String[]{"scale", "Size", "gauge"});
        rows.add(new String[]{"size", "Reset size", "reset"});
        rows.add(null);
        rows.add(new String[]{"hide", "Hide", "eye_off", "Del"});
        int w = 210, h = 12 + 18 + 4 + 8;
        for (String[] r : rows) h += r == null ? 9 : 24;
        // Beside the widget, not over it (CRITIQUE6): right of it when there is room, else left, else below.
        float f = k / cs;
        int ex1 = Math.round(left(el) * f), ey1 = Math.round(top(el) * f);
        int ex2 = Math.round((left(el) + el.scaledWidth()) * f), ey2 = Math.round((top(el) + el.scaledHeight()) * f);
        popAbove = false;
        if (ex2 + 10 + w <= width - 6) { popX = ex2 + 10; popY = ey1; }
        else if (ex1 - 10 - w >= 6) { popX = ex1 - 10 - w; popY = ey1; }
        else { popX = ex1; popY = ey2 + 10; }
        int[] p = placePop(w, h, false);
        int x = p[0] + 6, y = p[1] + 10;
        kit.text(kit.ellipsize(el.getName(), Role.STRONG, w - 24), x + 6, y, Tokens.N950, Role.STRONG);
        y += 22;
        for (String[] r : rows) {
            if (r == null) {
                net.evadeclient.gui.kit.Paint.rect(ctx, x + 6, y + 4, x + w - 18, y + 5, 0, Theme.alpha(Tokens.LINE, 0.06f));
                y += 9;
                continue;
            }
            if (r[0].equals("scale")) { sizeRow(ctx, el, x, y, w); y += 24; continue; }
            String id = "menu:" + r[0];
            int st = kit.state(id, x, y, x + w - 12, y + 22, true);
            float hov = kit.anim(id + "#h", (st & net.evadeclient.gui.kit.Kit.HOVER) != 0 ? 1f : 0f);
            boolean danger = r[0].equals("hide");
            if (hov > 0.01f) net.evadeclient.gui.kit.Paint.rect(ctx, x, y, x + w - 12, y + 22, Tokens.R_SM,
                    danger ? Theme.alpha(Tokens.DANGER, 0.14f * hov) : Theme.alpha(Tokens.N350, hov));
            int col = danger ? Theme.lerpColor(Tokens.N900, Tokens.DANGER, hov) : Theme.lerpColor(Tokens.N800, Tokens.N950, hov);
            PanelGlyphs.draw(ctx, r[2], x + 8, y + 5, 12, col);
            kit.textCentredY(r[1], x + 28, y + 11, col, Role.BODY);
            if (r.length > 3) {
                String chip = r[3];
                int cw = kit.width(chip, Role.TINY) + 10;
                net.evadeclient.gui.kit.Paint.rect(ctx, x + w - 18 - cw, y + 4, x + w - 18, y + 18, Tokens.R_XS, Tokens.N150);
                kit.textCentredY(chip, x + w - 18 - cw + 5, y + 11, Tokens.N700, Role.TINY);
            }
            if ((st & net.evadeclient.gui.kit.Kit.FOCUSED) != 0)
                net.evadeclient.gui.kit.Paint.focusRing(kit, x, y, x + w - 12, y + 22, Tokens.R_SM, Tokens.FOCUS_RING);
            kit.hit(id, x, y, x + w - 12, y + 22, () -> {
                closePop();
                List<HudElementModule> els = selection.contains(el) ? new ArrayList<>(selection) : List.of(el);
                switch (r[0]) {
                    case "settings" -> minecraft.setScreen(EvadeMenu.open(el, this));
                    case "lock" -> toggleLock(els);
                    case "reset" -> change(() -> { for (HudElementModule e : els) if (!e.locked.get()) e.resetPosition(); });
                    case "size" -> change(() -> { for (HudElementModule e : els) if (!e.locked.get()) e.scale.reset(); });
                    default -> hide(els);
                }
            });
            y += 24;
        }
    }

    /**
     * The widget menu's Size row: − / + step the scale 10% (the selection with it) without leaving the editor, so
     * the corner handles aren't the only way to resize. One undo step per run of clicks.
     */
    private void sizeRow(GuiGraphics ctx, HudElementModule el, int x, int y, int w) {
        PanelGlyphs.draw(ctx, "gauge", x + 8, y + 5, 12, Tokens.N800);
        kit.textCentredY("Size", x + 28, y + 11, Tokens.N800, Role.BODY);
        int bx2 = x + w - 18, bw = 22;
        String pct = Math.round(el.scale.get() * 100) + "%";
        int pw = Math.max(kit.width("250%", Role.BODY) + 8, 40);
        int minusX = bx2 - bw - pw - bw;
        for (int i = 0; i < 2; i++) {
            boolean plus = i == 1;
            int bx = plus ? bx2 - bw : minusX;
            double next = Math.round((el.scale.get() + (plus ? 0.1 : -0.1)) * 20) / 20.0;
            boolean can = !el.locked.get() && (plus ? el.scale.get() < el.scale.getMax() - 1e-6 : el.scale.get() > el.scale.getMin() + 1e-6);
            String id = "menu:scale" + (plus ? "+" : "-");
            int st = kit.state(id, bx, y + 1, bx + bw, y + 21, can);
            float hov = kit.anim(id + "#h", (st & net.evadeclient.gui.kit.Kit.HOVER) != 0 ? 1f : 0f);
            net.evadeclient.gui.kit.Paint.rect(ctx, bx, y + 1, bx + bw, y + 21, Tokens.R_SM, Theme.lerpColor(Tokens.N150, Tokens.N350, hov));
            kit.textCentredY(plus ? "+" : "−", bx + bw / 2 - kit.width(plus ? "+" : "−", Role.STRONG) / 2, y + 11,
                    can ? Tokens.N950 : Tokens.N600, Role.STRONG);
            if ((st & net.evadeclient.gui.kit.Kit.FOCUSED) != 0)
                net.evadeclient.gui.kit.Paint.focusRing(kit, bx, y + 1, bx + bw, y + 21, Tokens.R_SM, Tokens.FOCUS_RING);
            if (can) kit.hit(id, bx, y + 1, bx + bw, y + 21, () -> stepScale(el, next - el.scale.get()));
        }
        kit.textCentredY(pct, minusX + bw + pw / 2 - kit.width(pct, Role.BODY) / 2, y + 11, Tokens.N950, Role.BODY);
    }

    /** Scale the widget (and the rest of its selection) by {@code delta}, clamped, as one merged undo step. */
    void stepScale(HudElementModule el, double delta) {
        List<HudElementModule> els = selection.contains(el) ? new ArrayList<>(selection) : List.of(el);
        enterHudSpace();
        try { mergedChange("menu-scale", () -> {
            for (HudElementModule e : els) {
                if (e.locked.get()) continue;
                rescale(e, Math.max(e.scale.getMin(), Math.round((e.scale.get() + delta) * 20) / 20.0));
            }
        }); } finally { leaveHudSpace(); }
    }

    /** Test hook: the Size row's + / − without the mouse. */
    public void stepScaleForTest(HudElementModule el, double delta) { stepScale(el, delta); }

    private void drawLayouts(GuiGraphics ctx, int mx, int my) {
        List<String[]> rows = new ArrayList<>();
        for (String p : HudLayout.PRESETS) rows.add(new String[]{"preset", p});
        rows.add(null);
        rows.add(new String[]{"cards", "Every widget: glass card", "layers", null});
        rows.add(new String[]{"text", "Every widget: text only", "list", null});
        rows.add(null);
        rows.add(new String[]{"copy", "Copy HUD code", "copy", "Ctrl C"});
        rows.add(new String[]{"paste", "Paste HUD code", "list", "Ctrl V"});
        rows.add(null);
        rows.add(new String[]{"reset", "Reset all positions", "reset", null});
        int w = 236, h = 12 + 18 + 4;
        for (String[] r : rows) h += r == null ? 9 : 24;
        h += 8;
        int[] p = placePop(w, h, true);
        int x = p[0] + 6, y = p[1] + 10;
        kit.text("Layouts", x + 6, y, Tokens.N950, Role.STRONG);
        y += 22;
        for (String[] r : rows) {
            if (r == null) {
                net.evadeclient.gui.kit.Paint.rect(ctx, x + 6, y + 4, x + w - 18, y + 5, 0, Theme.alpha(Tokens.LINE, 0.06f));
                y += 9;
                continue;
            }
            String id = "lay:" + r[1];
            int st = kit.state(id, x, y, x + w - 12, y + 22, true);
            float hov = kit.anim(id + "#h", (st & net.evadeclient.gui.kit.Kit.HOVER) != 0 ? 1f : 0f);
            boolean danger = r[0].equals("reset");
            if (hov > 0.01f) net.evadeclient.gui.kit.Paint.rect(ctx, x, y, x + w - 12, y + 22, Tokens.R_SM,
                    danger ? Theme.alpha(Tokens.DANGER, 0.14f * hov) : Theme.alpha(Tokens.N350, hov));
            String glyph = r[0].equals("preset") ? "hud" : r[2];
            int col = danger ? Tokens.DANGER : Theme.lerpColor(Tokens.N800, Tokens.N950, hov);
            PanelGlyphs.draw(ctx, glyph, x + 8, y + 5, 12, danger ? Tokens.DANGER : Tokens.N700);
            kit.textCentredY(r[1], x + 28, y + 11, col, Role.BODY);
            if (r.length > 3 && r[3] != null) {
                String chip = r[3];
                int cw = kit.width(chip, Role.TINY) + 10;
                net.evadeclient.gui.kit.Paint.rect(ctx, x + w - 18 - cw, y + 4, x + w - 18, y + 18, Tokens.R_XS, Tokens.N150);
                kit.textCentredY(chip, x + w - 18 - cw + 5, y + 11, Tokens.N700, Role.TINY);
            }
            if ((st & net.evadeclient.gui.kit.Kit.FOCUSED) != 0)
                net.evadeclient.gui.kit.Paint.focusRing(kit, x, y, x + w - 12, y + 22, Tokens.R_SM, Tokens.FOCUS_RING);
            kit.hit(id, x, y, x + w - 12, y + 22, () -> {
                closePop();
                switch (r[0]) {
                    case "preset" -> applyPreset(r[1]);
                    case "cards", "text" -> applyLook(r[0].equals("cards"));
                    case "copy" -> copyCode();
                    case "paste" -> pasteCode();
                    default -> change(() -> {
                        for (HudElementModule el : EvadeClient.modules.hudElements()) { el.resetPosition(); el.scale.reset(); }
                    });
                }
            });
            y += 24;
        }
    }

    /** The shortcut sheet: a modal with the editor's keys in two columns of key chips. */
    private void drawHelp(GuiGraphics ctx) {
        int sw = this.width, sh = this.height;
        kit.barrier("help#scrim", 0, 0, sw, sh, this::closePop);
        Theme.fill(ctx, 0, 0, sw, sh, Theme.alpha(Tokens.N0, 0.55f));
        String[][] keys = {
                {"Drag", "Move (snaps to edges, widgets and even gaps)"}, {"Shift-click", "Pick several"},
                {"Drag on empty", "Box-pick widgets"}, {"Ctrl A", "Pick every widget"},
                {"Scroll", "Resize"}, {"Drag a corner", "Resize from the opposite corner"},
                {"Arrows", "Nudge 1 (Shift: 10)"}, {"Right-click", "Widget menu, or add one on empty space"},
                {"Alt-drag", "Move without snapping"}, {"L", "Lock in place"},
                {"Delete", "Hide"}, {"R", "Reset position"},
                {"G", "Snap to a grid"}, {"P", "Sample combat data on or off"}, {"Ctrl Z", "Undo (Ctrl Y redo)"},
                {"Ctrl C", "Copy the HUD as a code"}, {"Ctrl V", "Paste a HUD code"},
                {"?", "This sheet"},
        };
        // The key column is as wide as the widest chip plus 16.
        int keyW = 0;
        for (String[] kk : keys) keyW = Math.max(keyW, net.evadeclient.gui.kit.KeyChip.width(kit, net.evadeclient.gui.kit.KeyChip.Mode.BOUND, kk[0]));
        keyW += 16;
        int descW = 0;
        for (String[] kk : keys) descW = Math.max(descW, kit.width(kk[1], Role.SMALL));
        int colW = keyW + Math.min(descW, 250) + 4, rowH = 26, cols = sw >= 2 * colW + 100 ? 2 : 1;
        int rowsN = (keys.length + cols - 1) / cols;
        int w = cols * colW + 40 + (cols - 1) * 24, h = 56 + 14 + rowsN * rowH + 56;
        int x = (sw - w) / 2, y = (sh - h) / 2;
        popX1 = x; popY1 = y; popX2 = x + w; popY2 = y + h;
        net.evadeclient.gui.kit.Paint.surface(ctx, x, y, x + w, y + h, Tokens.R_LG, Tokens.E5.withFill(Theme.alpha(Tokens.N200, 0.98f)), 0, Float.NaN);
        kit.barrier("help#body", x, y, x + w, y + h, null);
        // The dialog chrome: a 56 header with an icon tile, HEADLINE and the close x, a divider, and a 56 footer.
        net.evadeclient.gui.kit.Paint.surface(ctx, x + 20, y + 12, x + 52, y + 44, Tokens.R_SM, Tokens.E3.noAmbient(), 0, Float.NaN);
        PanelGlyphs.draw(ctx, "keyboard", x + 28, y + 20, 16, Tokens.N900);
        kit.textCentredY("HUD editor shortcuts", x + 64, y + 28, Tokens.N950, Role.HEADLINE);
        net.evadeclient.gui.kit.Button.icon(kit, "help#close", x + w - 20 + 4 - 24, y + 16, 24, "close", "Close (Esc)", true, this::closePop);
        net.evadeclient.gui.kit.Paint.fadeLine(ctx, x + 10, y + 56, x + w - 10, Theme.alpha(Tokens.LINE, 0.06f));
        net.evadeclient.gui.kit.Paint.fadeLine(ctx, x + 10, y + h - 56, x + w - 10, Theme.alpha(Tokens.LINE, 0.06f));
        int ty = y + 70;
        for (int i = 0; i < keys.length; i++) {
            int c = cols == 2 ? i % 2 : 0, r = cols == 2 ? i / 2 : i;
            int cx0 = x + 20 + c * (colW + 24), cy0 = ty + r * rowH;
            int kw = net.evadeclient.gui.kit.KeyChip.draw(kit, "help:" + i, cx0, cy0, net.evadeclient.gui.kit.KeyChip.Mode.BOUND, keys[i][0], null, () -> {});
            kit.textCentredY(kit.ellipsize(keys[i][1], Role.SMALL, colW - Math.max(kw, keyW)), cx0 + Math.max(kw, keyW),
                    cy0 + net.evadeclient.gui.kit.KeyChip.H / 2f, Tokens.N800, Role.SMALL);
        }
        int bw = net.evadeclient.gui.kit.Button.width(kit, "Got it", net.evadeclient.gui.kit.Button.Size.MD, null, false);
        net.evadeclient.gui.kit.Button.draw(kit, "help#ok", x + w - 20 - bw, y + h - 40, bw, net.evadeclient.gui.kit.Button.Size.MD,
                net.evadeclient.gui.kit.Button.Variant.SECONDARY, "Got it", null, true, this::closePop);
    }

    /** A faint frame around each stack, so grouped widgets read as one (GUI px, a slanted edge light on the left). */
    private void drawStacks(GuiGraphics ctx) {
        float kk = k;
        int hudW = Math.round(this.width / kk), hudH = Math.round(this.height / kk);
        for (List<HudElementModule> stack : net.evadeclient.hud.HudStacks.stacks().values()) {
            int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, x2 = Integer.MIN_VALUE, y2 = Integer.MIN_VALUE, n = 0;
            for (HudElementModule el : stack) {
                if (!el.isEnabled()) continue;
                n++;
                x1 = Math.min(x1, gx(el, hudW)); y1 = Math.min(y1, gy(el, hudH));
                x2 = Math.max(x2, gx(el, hudW) + el.scaledWidth()); y2 = Math.max(y2, gy(el, hudH) + el.scaledHeight());
            }
            if (n < 2) continue;
            float gx1 = x1 * kk - 4, gy1 = y1 * kk - 4, gx2 = x2 * kk + 4, gy2 = y2 * kk + 4;
            net.evadeclient.gui.kit.Paint.ring(ctx, gx1, gy1, gx2, gy2, 4, Theme.alpha(Tokens.A500, 0.4f), 1);
            net.evadeclient.gui.kit.Paint.pill(ctx, gx1 - 1, gy1 + 4, gx1 + 1, gy2 - 4, Theme.alpha(Tokens.A500, 0.8f));
        }
    }

    /** Turn {@code el} on; with (x, y) >= 0, put it there (else at its default spot). Selects it. */
    public void addWidget(HudElementModule el, int x, int y) {
        change(() -> {
            el.setEnabled(true);
            if (x >= 0 && y >= 0) place(el, x, y, false);
        });
        selection.clear();
        selection.add(el);
    }

    public void applyPreset(String name) {
        change(() -> HudLayout.applyPreset(name));
        selection.clear();
        Notifications.push("HUD layout", net.evadeclient.util.Lang.fmt("{0} applied. Ctrl+Z puts yours back.", name), true);
    }

    /** Every widget as a frosted card, or as bare text with a shadow. One undo step. */
    public void applyLook(boolean cards) {
        change(() -> {
            for (HudElementModule el : EvadeClient.modules.hudElements()) {
                if (el.locked.get()) continue;
                el.background.set(cards);
                if (cards) el.backgroundStyle.set("Glass");
            }
        });
        Notifications.push("HUD look", cards ? "Glass cards on every widget. Ctrl+Z puts yours back." : "Text only on every widget. Ctrl+Z puts yours back.", true);
    }

    private void copyCode() {
        String code = HudLayout.shareCode();
        minecraft.keyboardHandler.setClipboard(code);
        Notifications.push("HUD code copied", "Positions, sizes and which widgets show. Paste it in the HUD editor.", true);
    }

    private void pasteCode() {
        String text = minecraft.keyboardHandler.getClipboard();
        String before = HudLayout.snapshot();
        HudLayout.ImportResult r = HudLayout.importCode(text);
        if (!r.ok()) {
            Notifications.push("Couldn’t paste HUD code", r.error(), false);
            return;
        }
        remember(before);
        selection.clear();
        Notifications.push("HUD code pasted", net.evadeclient.util.Lang.fmt("{0} widgets placed. Ctrl+Z puts yours back.", r.applied()), true);
    }

    // ---- actions on the selection -----------------------------------------------------------------------

    private void toggleLock(List<HudElementModule> els) {
        if (els.isEmpty()) return;
        boolean lock = !els.stream().allMatch(e -> e.locked.get());
        change(() -> { for (HudElementModule e : els) e.locked.set(lock); });
    }

    private void hide(List<HudElementModule> els) {
        if (els.isEmpty()) return;
        List<String> kept = new ArrayList<>();
        change(() -> {
            for (HudElementModule e : els) {
                if (HudLayout.ownsVisibility(e)) e.setEnabled(false);
                else kept.add(e.getName());
            }
        });
        selection.removeIf(e -> !e.isEnabled());
        if (!kept.isEmpty())
            Notifications.push("Not hidden", String.join(", ", kept) + ": turn it off in its own settings.", false);
    }

    /** Align the unlocked widgets of the selection: Left, Center, Right, Top, Middle or Bottom. */
    public void align(String how) {
        List<HudElementModule> els = movable();
        if (els.size() < 2) return;
        int minL = Integer.MAX_VALUE, maxR = Integer.MIN_VALUE, minT = Integer.MAX_VALUE, maxB = Integer.MIN_VALUE;
        for (HudElementModule e : els) {
            minL = Math.min(minL, rawL(e)); maxR = Math.max(maxR, rawL(e) + e.scaledWidth());
            minT = Math.min(minT, rawT(e)); maxB = Math.max(maxB, rawT(e) + e.scaledHeight());
        }
        int fl = minL, fr = maxR, ft = minT, fb = maxB;
        change(() -> {
            for (HudElementModule e : els) {
                int x = rawL(e), y = rawT(e), w = e.scaledWidth(), h = e.scaledHeight();
                switch (how) {
                    case "Left" -> x = fl;
                    case "Right" -> x = fr - w;
                    case "Center" -> x = (fl + fr) / 2 - w / 2;
                    case "Top" -> y = ft;
                    case "Bottom" -> y = fb - h;
                    case "Middle" -> y = (ft + fb) / 2 - h / 2;
                    default -> { }
                }
                boolean vertical = how.equals("Top") || how.equals("Bottom") || how.equals("Middle");
                place(e, x, y, vertical && e.x == HudElementModule.CENTER);
            }
        });
    }

    /** Spread the unlocked widgets of the selection out evenly, across ({@code horizontal}) or down. */
    public void distribute(boolean horizontal) {
        if (hudSpace == 0) { // called from outside a click (a test, a shortcut): positions are in HUD units
            enterHudSpace();
            try { distribute(horizontal); } finally { leaveHudSpace(); }
            return;
        }
        List<HudElementModule> els = movable();
        if (els.size() < 3) return;
        els.sort(Comparator.comparingInt(e -> horizontal ? rawL(e) : rawT(e)));
        int first = horizontal ? rawL(els.getFirst()) : rawT(els.getFirst());
        HudElementModule lastEl = els.getLast();
        int end = horizontal ? rawL(lastEl) + lastEl.scaledWidth() : rawT(lastEl) + lastEl.scaledHeight();
        int sizes = 0;
        for (HudElementModule e : els) sizes += horizontal ? e.scaledWidth() : e.scaledHeight();
        float gap = (end - first - sizes) / (float) (els.size() - 1);
        change(() -> {
            float pos = first;
            for (HudElementModule e : els) {
                int p = Math.round(pos);
                if (horizontal) place(e, p, rawT(e), false);
                else place(e, rawL(e), p, e.x == HudElementModule.CENTER);
                pos += (horizontal ? e.scaledWidth() : e.scaledHeight()) + gap;
            }
        });
    }

    /** Groups the selection into a stack: they move together and sit one under another (top to bottom as now). */
    public void stackSelection() {
        pruneSelection();
        if (selection.size() < 2) return;
        List<HudElementModule> els = new ArrayList<>(selection);
        change(() -> net.evadeclient.hud.HudStacks.group(els, width, height));
        Notifications.push("HUD stack", net.evadeclient.util.Lang.fmt("{0} widgets stacked: they move together. Unstack to separate them.", els.size()), true);
    }

    /** Takes the selected widgets' stacks apart (the widgets stay where they are). */
    public void unstackSelection() {
        List<HudElementModule> els = new ArrayList<>(selection);
        change(() -> net.evadeclient.hud.HudStacks.ungroup(els));
    }

    private List<HudElementModule> movable() {
        pruneSelection();
        List<HudElementModule> out = new ArrayList<>();
        for (HudElementModule e : selection) if (!e.locked.get()) out.add(e);
        return out;
    }

    // ---- mouse ------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        // The chrome (dock, popovers, sheet) first, in GUI px; then the HUD, in HUD units.
        if (kit.mouseClicked(click.x() / cs, click.y() / cs, click.button())) return true;
        if (pop != Pop.NONE) { closePop(); return true; }
        enterHudSpace();
        try { return clicked(hud(click), doubled); } finally { leaveHudSpace(); }
    }

    private boolean clicked(MouseButtonEvent click, boolean doubled) {
        double mx = click.x(), my = click.y();
        int button = click.button();
        boolean shift = (click.buttonInfo().modifiers() & InputConstants.MOD_SHIFT) != 0 || minecraft.hasShiftDown();
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && startResize(mx, my)) return true;
        HudElementModule el = at(mx, my);
        if (el != null) {
            if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
                if (!selection.contains(el)) { selection.clear(); selection.add(el); }
                menuEl = el;
                togglePop(Pop.MENU, (int) Math.round(mx), (int) Math.round(my));
                return true;
            }
            if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return true;
            if (shift) {
                if (!selection.remove(el)) selection.add(el);
                return true;
            }
            if (!selection.contains(el)) {
                selection.clear();
                // A stacked widget brings its whole stack (Shift+click picks one on its own).
                for (HudElementModule m : net.evadeclient.hud.HudStacks.members(el)) if (m.isEnabled()) selection.add(m);
                selection.add(el);
            }
            if (el.locked.get()) return true; // picked, but stays put
            dragging = el;
            dragBefore = HudLayout.snapshot();
            centred = el.x == HudElementModule.CENTER;
            grabX = mx;
            grabY = my;
            dragFrom.clear();
            for (HudElementModule s : selection) dragFrom.put(s, new int[]{left(s), top(s)});
            snapAcross.release();
            snapDown.release();
            // Locked ones stay where they are; the magnets see them like any other widget.
            dragFrom.keySet().removeIf(s -> s.locked.get());
            return true;
        }
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) { togglePop(Pop.ADD, (int) Math.round(mx), (int) Math.round(my)); return true; }
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            boxing = true;
            boxX0 = boxX1 = mx;
            boxY0 = boxY1 = my;
            boxBase = shift ? new LinkedHashSet<>(selection) : Set.of();
            if (!shift) selection.clear();
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    /** A press on a picked, unlocked widget's corner handle starts a resize from the opposite corner. */
    private boolean startResize(double mx, double my) {
        double tol = 7 * cs / k; // the handle is 6 across: a little more to grab
        for (HudElementModule el : selection) {
            if (!el.isEnabled() || el.locked.get()) continue;
            double x1 = left(el), y1 = top(el), x2 = x1 + el.scaledWidth(), y2 = y1 + el.scaledHeight();
            double[][] c = {{x1, y1}, {x2, y1}, {x1, y2}, {x2, y2}};
            for (int i = 0; i < 4; i++) {
                if (Math.abs(mx - c[i][0]) <= tol && Math.abs(my - c[i][1]) <= tol) {
                    resizing = el;
                    resizeCorner = i;
                    anchorX = c[3 - i][0];
                    anchorY = c[3 - i][1];
                    resizeW0 = Math.max(1, el.scaledWidth());
                    resizeH0 = Math.max(1, el.scaledHeight());
                    resizeS0 = el.scale.get();
                    resizeBefore = HudLayout.snapshot();
                    return true;
                }
            }
        }
        return false;
    }

    /** Follow the mouse while resizing: the scale grows with the distance from the fixed corner (0.05 steps). */
    private void resizeTo(double mx, double my) {
        HudElementModule el = resizing;
        double f = Math.max(Math.abs(mx - anchorX) / resizeW0, Math.abs(my - anchorY) / resizeH0);
        double sMin = el.scale.getMin(), sMax = el.scale.getMax();
        boolean leftSide = resizeCorner == 0 || resizeCorner == 2, topSide = resizeCorner < 2;
        // No further than the screen's margins, measured from the corner that stays put.
        double roomX = leftSide ? anchorX - EDGE : width - EDGE - anchorX, roomY = topSide ? anchorY - EDGE : height - EDGE - anchorY;
        double most = Math.floor(resizeS0 * Math.min(roomX / resizeW0, roomY / resizeH0) * 20 + 1e-6) / 20.0;
        double sc = Math.max(sMin, Math.min(Math.min(sMax, Math.max(resizeS0, most)), Math.round(resizeS0 * f * 20) / 20.0));
        el.scale.set(sc);
        int w = el.scaledWidth(), h = el.scaledHeight();
        int x = (int) Math.round(leftSide ? anchorX - w : anchorX), y = (int) Math.round(topSide ? anchorY - h : anchorY);
        place(el, x, y, false);
    }

    private boolean inBox(HudElementModule el) {
        double x1 = Math.min(boxX0, boxX1), x2 = Math.max(boxX0, boxX1), y1 = Math.min(boxY0, boxY1), y2 = Math.max(boxY0, boxY1);
        int l = left(el), t = top(el);
        return l < x2 && l + el.scaledWidth() > x1 && t < y2 && t + el.scaledHeight() > y1;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (kit.mouseDragged(click.x() / cs, click.y() / cs, click.button())) return true;
        enterHudSpace();
        try { return dragged(hud(click)); } finally { leaveHudSpace(); }
    }

    private boolean dragged(MouseButtonEvent click) {
        if (resizing != null) {
            resizeTo(click.x(), click.y());
            return true;
        }
        if (boxing) {
            boxX1 = click.x();
            boxY1 = click.y();
            return true;
        }
        if (dragging == null) return false;
        int[] from = dragFrom.get(dragging);
        int x = (int) Math.round(from[0] + click.x() - grabX), y = (int) Math.round(from[1] + click.y() - grabY);
        int w = dragging.scaledWidth(), h = dragging.scaledHeight();
        centred = false;
        if (grid()) { // snap to the grid; the magnets below still win when close
            x = Math.round(x / (float) GRID) * GRID;
            y = Math.round(y / (float) GRID) * GRID;
        }
        guiding = !minecraft.hasAltDown(); // Alt: place it freely
        if (guiding) {
            snapAcross.clear();
            snapDown.clear();
            for (HudElementModule o : EvadeClient.modules.hudElements()) {
                if (!o.isEnabled() || dragFrom.containsKey(o)) continue;
                int ol = left(o), ot = top(o), ow = o.scaledWidth(), oh = o.scaledHeight();
                snapAcross.add(ol, ow, ot, oh);
                snapDown.add(ot, oh, ol, ow);
            }
            x = snapAcross.solve(x, w, width, y, h, EDGE, net.evadeclient.hud.HudFlow.GAP);
            y = snapDown.solve(y, h, height, x, w, EDGE, net.evadeclient.hud.HudFlow.GAP);
            centred = snapAcross.kind == net.evadeclient.hud.HudSnap.Kind.CENTRE;
        }
        // The whole selection stops at the screen's edge together, so it keeps its shape.
        int ddx = x - from[0], ddy = y - from[1];
        int loX = Integer.MIN_VALUE, hiX = Integer.MAX_VALUE, loY = Integer.MIN_VALUE, hiY = Integer.MAX_VALUE;
        for (var e : dragFrom.entrySet()) {
            HudElementModule el = e.getKey();
            loX = Math.max(loX, EDGE - e.getValue()[0]);
            hiX = Math.min(hiX, width - EDGE - el.scaledWidth() - e.getValue()[0]);
            loY = Math.max(loY, EDGE - e.getValue()[1]);
            hiY = Math.min(hiY, height - EDGE - el.scaledHeight() - e.getValue()[1]);
        }
        ddx = Math.max(loX, Math.min(Math.max(loX, hiX), ddx));
        ddy = Math.max(loY, Math.min(Math.max(loY, hiY), ddy));
        for (var e : dragFrom.entrySet()) {
            HudElementModule el = e.getKey();
            el.moveTo(e.getValue()[0] + ddx, e.getValue()[1] + ddy, width, height, el == dragging && centred);
        }
        return true;
    }

    /** How near a screen edge a widget may sit: the game's own safe margin, so it stays where it is dropped. */
    private static final int EDGE = net.evadeclient.hud.HudFlow.MARGIN;

    /** The biggest scale at which {@code el} still fits between the margins (never under its smallest). */
    private double fitScale(HudElementModule el) {
        double s = Math.max(0.01, el.scale.get());
        double room = Math.min((width - 2.0 * EDGE) / Math.max(1, el.scaledWidth()), (height - 2.0 * EDGE) / Math.max(1, el.scaledHeight()));
        return Math.max(el.scale.getMin(), Math.min(el.scale.getMax(), Math.floor(s * room * 20 + 1e-6) / 20.0));
    }

    /** Set {@code el}'s scale, no bigger than the screen, and bring it back inside the margins if it grew past one. */
    private void rescale(HudElementModule el, double to) {
        boolean centre = el.x == HudElementModule.CENTER;
        el.scale.set(Math.min(to, fitScale(el)));
        int x = el.resolveX(width), y = el.resolveY(height), w = el.scaledWidth(), h = el.scaledHeight();
        int nx = Math.max(EDGE, Math.min(width - EDGE - w, x)), ny = Math.max(EDGE, Math.min(height - EDGE - h, y));
        // Only what grew past an edge is moved: a widget at its default spot keeps following it.
        if (x + w > width || y + h > height) el.moveTo(nx, ny, width, height, centre);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        kit.mouseReleased(click.x() / cs, click.y() / cs, click.button());
        if (resizing != null) {
            remember(resizeBefore);
            resizing = null;
            resizeBefore = null;
        }
        if (boxing) {
            boxing = false;
            enterHudSpace();
            try {
                selection.clear();
                selection.addAll(boxBase);
                for (HudElementModule el : EvadeClient.modules.hudElements()) if (el.isEnabled() && inBox(el)) selection.add(el);
            } finally {
                leaveHudSpace();
            }
        }
        if (dragging != null) remember(dragBefore);
        dragging = null;
        dragBefore = null;
        dragFrom.clear();
        guiding = false;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        enterHudSpace();
        try { return scrolled(mx / k, my / k, v); } finally { leaveHudSpace(); }
    }

    private boolean scrolled(double mx, double my, double v) {
        if (pop != Pop.NONE) {
            if (pop == Pop.ADD && overChrome(mx * k / cs, my * k / cs)) addScroll -= (float) v * ADD_ROW;
            return true;
        }
        HudElementModule el = at(mx, my);
        if (el == null) return false;
        List<HudElementModule> els = selection.contains(el) ? new ArrayList<>(selection) : List.of(el);
        mergedChange("scale", () -> {
            for (HudElementModule e : els) if (!e.locked.get()) rescale(e, e.scale.get() + (v > 0 ? 0.05 : -0.05));
        });
        return true;
    }

    // ---- keys -------------------------------------------------------------------------------------------

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (pop != Pop.NONE) { closePop(); return true; }
            onClose();
            return true;
        }
        // The Add widget search takes typing while it has the keyboard.
        if (pop == Pop.ADD && kit.isFocused("add#q") && kit.keyPressed(key, input.modifiers())) return true;
        if (pop != Pop.NONE && (key == InputConstants.KEY_TAB || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER)
                && kit.keyPressed(key, input.modifiers())) return true;
        if (key == InputConstants.KEY_SLASH || key == InputConstants.KEY_F1) { togglePop(Pop.HELP, -1, -1); return true; }
        if (dragging != null || boxing || resizing != null) return true;
        enterHudSpace();
        try {
            boolean shiftDown = input.hasShiftDown() || minecraft.hasShiftDown();
            if (input.hasControlDownWithQuirk() || minecraft.hasControlDown()) {
                if (key == InputConstants.KEY_Z) { if (shiftDown) redo(); else undo(); return true; }
                if (key == InputConstants.KEY_C) { copyCode(); return true; }
                if (key == InputConstants.KEY_V) { pasteCode(); return true; }
                if (key == InputConstants.KEY_Y) { redo(); return true; }
                if (key == InputConstants.KEY_A) {
                    selection.clear();
                    for (HudElementModule el : EvadeClient.modules.hudElements()) if (el.isEnabled()) selection.add(el);
                    return true;
                }
            }
            if (input.isCopy()) { copyCode(); return true; }
            if (input.isPaste()) { pasteCode(); return true; }
            switch (key) {
                case InputConstants.KEY_P -> { sample = !sample; return true; }
                case InputConstants.KEY_G -> { settings().hudGrid.set(!grid()); return true; }
                case InputConstants.KEY_L -> { toggleLock(targets()); return true; }
                case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> { hide(targets()); return true; }
                case InputConstants.KEY_R -> {
                    List<HudElementModule> els = targets();
                    change(() -> { for (HudElementModule e : els) if (!e.locked.get()) e.resetPosition(); });
                    return true;
                }
                case InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT, InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                    List<HudElementModule> els = targets();
                    if (els.isEmpty()) return super.keyPressed(input);
                    if (selection.isEmpty()) selection.addAll(els);
                    int step = shiftDown ? 10 : 1;
                    int dx = key == InputConstants.KEY_LEFT ? -step : key == InputConstants.KEY_RIGHT ? step : 0;
                    int dy = key == InputConstants.KEY_UP ? -step : key == InputConstants.KEY_DOWN ? step : 0;
                    nudge(els, dx, dy);
                    return true;
                }
                default -> { }
            }
        } finally {
            leaveHudSpace();
        }
        return super.keyPressed(input);
    }

    /** Move widgets by (dx, dy) HUD units; a centred widget stays centred when only moved up or down. */
    private void nudge(List<HudElementModule> els, int dx, int dy) {
        mergedChange("nudge", () -> {
            for (HudElementModule el : els) {
                if (el.locked.get()) continue;
                boolean keepCentre = dx == 0 && el.x == HudElementModule.CENTER;
                // From the stored spot (not where the layout pass shows it), so a nudge is exactly the step.
                // The edge margin stops a nudge; a widget already inside the margin moves from there, never jumps.
                int cx = el.resolveX(width), cy = el.resolveY(height), nx = cx + dx, ny = cy + dy;
                if (dx != 0) nx = Math.max(Math.min(EDGE, cx), Math.min(Math.max(width - EDGE - el.scaledWidth(), cx), nx));
                if (dy != 0) ny = Math.max(Math.min(EDGE, cy), Math.min(Math.max(height - EDGE - el.scaledHeight(), cy), ny));
                el.moveTo(nx, ny, width, height, keepCentre);
            }
        });
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent input) {
        if (pop == Pop.ADD && kit.charTyped(input.codepoint())) return true;
        return super.charTyped(input);
    }

    @Override
    public void onClose() {
        EvadeClient.config.save();
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private static net.evadeclient.module.client.ClientSettings settings() {
        return EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
    }

    private static boolean grid() { return settings().hudGrid.get(); }
}
