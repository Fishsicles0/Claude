package net.evadeclient.gui.kit;

import net.evadeclient.util.Lang;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.Motion;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The kit's per-screen state: one {@code Kit} per screen, owned by it. Components are immediate-mode static helpers
 * (see {@code gui/kit/README.md}) that draw themselves and register a {@link Hit} here; the screen forwards its input
 * events to the kit, which runs the right action. The kit also owns springs per id, keyboard focus (Tab, Shift+Tab,
 * Enter / Space, arrow keys to the focused control), text-field state, deferred overlays (dropdown menus, colour
 * popovers, tooltips) and the per-frame glow budget.
 *
 * <p>Frame: {@code kit.begin(ctx, mx, my)} → draw components → {@code kit.end()}. Input:
 * {@code mouseClicked / mouseReleased / mouseDragged / mouseScrolled / keyPressed / charTyped} return true when the
 * kit used the event. Hit testing uses the hits of the frame just drawn, topmost (last registered) first, so a
 * popover drawn in {@code end()} covers what is under it. Render thread only.
 */
public final class Kit {
    /** Component states (also usable with {@link #force} to pin a state for screenshots). */
    public static final int HOVER = 1, PRESSED = 2, FOCUSED = 4, DISABLED = 8, SELECTED = 16;

    /** A clickable region. {@code focusable} hits join the Tab order. */
    public record Hit(String id, int x1, int y1, int x2, int y2, ClickAction action, boolean focusable) {
        boolean contains(double x, double y) { return x >= x1 && x < x2 && y >= y1 && y < y2; }
    }

    /** What a click does: the mouse button and the click position. */
    @FunctionalInterface
    public interface ClickAction { void click(int button, double x, double y); }

    /** Follows the mouse while a control is dragged (sliders, colour areas, scrollbars). */
    @FunctionalInterface
    public interface DragAction { void drag(double x, double y); }

    /** Keys sent to the focused control: return true when used. */
    @FunctionalInterface
    public interface KeyAction { boolean key(int key, int modifiers); }

    /** Text-field state: the text and the caret. */
    public static final class TextState {
        public final StringBuilder text = new StringBuilder();
        public int caret;
        public long lastEdit;
        /** Everything is selected (Ctrl+A, Ctrl+F on a filled search): the next key or character replaces it all. */
        public boolean all;
    }

    /** Selects all of field {@code id}'s text (nothing happens to an empty field). */
    public void selectAll(String id) {
        TextState t = text(id);
        t.all = t.text.length() > 0;
        t.caret = t.text.length();
    }

    private final Map<String, Motion.Spring> springs = new HashMap<>();
    private final Map<String, Object> memory = new HashMap<>();
    private final Map<String, TextState> texts = new HashMap<>();
    /** Test hook: the centre of control {@code id} as last drawn (design px), or null. */
    public double[] centreForTest(String id) {
        for (Hit h : lastHits.isEmpty() ? hits : lastHits) if (h.id().equals(id)) return new double[]{(h.x1() + h.x2()) / 2.0, (h.y1() + h.y2()) / 2.0};
        for (Hit h : hits) if (h.id().equals(id)) return new double[]{(h.x1() + h.x2()) / 2.0, (h.y1() + h.y2()) / 2.0};
        return null;
    }

    /** This frame's hits while it is drawn; after {@link #end()} the frame's complete list. */
    private List<Hit> hits = new ArrayList<>(), lastHits = new ArrayList<>();
    private boolean frameOpen;
    private final Map<String, KeyAction> keys = new HashMap<>();
    private final Map<String, DragAction> drags = new HashMap<>();
    private final List<Runnable> overlays = new ArrayList<>();
    private String hovered, focused, pressed, dragging, openPopup;

    /** The id of the control being dragged (a slider knob), or null. */
    public String draggingId() { return dragging; }
    private boolean focusVisible;
    private int force, lastForced;
    private long lastNanos;
    private int glows;

    // tooltip candidate of this frame and the one showing
    private String tipId, tipText, tipSub, shownTip;
    private int tx1, ty1, tx2, ty2;
    private long tipSince;

    public GuiGraphics ctx;
    public Font tr;
    public int mx, my;
    /** Seconds since the last frame (at most 0.1). */
    public float dt;
    /** Smooth font (Client Settings) and not the Classic theme. */
    public boolean smooth = true;
    /** Milliseconds now (tests can pin it for stable screenshots). */
    public long now;
    /** When set, tooltips show without their 450 ms delay (screenshots). */
    public boolean instantTooltips;

    // ------------------------------------------------------------------ frame

    /** Start a frame: refresh the tokens, pick the hovered hit from the last frame, clear this frame's registry. */
    public void begin(GuiGraphics ctx, int mx, int my) {
        Tokens.refresh();
        UiFont.menuText = true;
        this.ctx = ctx;
        this.tr = Minecraft.getInstance().font;
        this.mx = mx;
        this.my = my;
        Paint.keyLight(true, mx, my); // the cursor key light on e1-e3 surfaces drawn this frame
        long t = System.nanoTime();
        dt = lastNanos == 0 ? 0f : Math.min(0.1f, (t - lastNanos) / 1e9f);
        lastNanos = t;
        now = System.currentTimeMillis();
        ClientSettings cs = EvadeClient.modules == null ? null : EvadeClient.modules.get(ClientSettings.class);
        smooth = (cs == null || cs.smoothFont.get()) && !Theme.square;
        hovered = topHit(hits, mx, my); // the frame just drawn decides what is on top
        List<Hit> swap = lastHits;
        lastHits = hits;
        hits = swap;
        hits.clear();
        frameOpen = true;
        keys.clear();
        overlays.clear();
        tipId = null;
        glows = 0;
        force = 0;
        truncatedHeadlines.clear();
        clipping = false;
    }

    // ------------------------------------------------------------------ narration

    /** What the keyboard-focused control says this frame (its tooltip, then its state), for the narrator. */
    private String speech, speechState, lastSaid;

    /** Whether {@code id} has keyboard focus (so its words are worth building for {@link #describe}). */
    public boolean speaking(String id) { return focusVisible && id.equals(focused); }

    /**
     * The state of control {@code id} in words ("on", "Hold", "4.0"), read out after its name when the narrator is
     * on and keyboard focus lands on it. Cheap: it only keeps the text for the focused control.
     */
    public void describe(String id, String state) {
        if (focusVisible && id.equals(focused) && state != null) speechState = state;
    }

    /**
     * Narrator support: when keyboard focus moves (Tab, arrows) and Minecraft's narrator is on, read the focused
     * control's name, help and state aloud, once per change. Kit screens draw their own controls, so without this
     * the narrator only reads a screen's title.
     */
    private void narrate() {
        String say = speech;
        if (speechState != null) say = say == null ? speechState : say + ", " + speechState;
        speech = null;
        speechState = null;
        if (!focusVisible || focused == null || say == null) return;
        String key = focused + "|" + say;
        if (key.equals(lastSaid)) return;
        lastSaid = key;
        lastSpoken = say;
        try {
            var n = net.minecraft.client.Minecraft.getInstance().getNarrator();
            if (n != null && n.isActive()) n.saySystemNow(say);
        } catch (RuntimeException ignored) {
        }
    }

    /** Test hook: the last text sent to the narrator (whether or not it is on). */
    public static String lastSpoken;

    /** End the frame: draw the deferred overlays (popovers, dropdown menus) and the tooltip, on top of everything. */
    public void end() {
        narrate();
        for (int i = 0; i < overlays.size(); i++) overlays.get(i).run(); // overlays may add overlays
        overlays.clear();
        frameOpen = false;
        UiFont.menuText = false;
        LAST = this;
        Paint.keyLight(false, 0, 0);
        if (tipId != null) {
            if (!tipId.equals(shownTip)) { shownTip = tipId; tipSince = now; }
            long delay = instantTooltips ? 0 : 450;
            float a = Motion.standard((now - tipSince - delay) / (float) Math.max(1, Motion.duration(Motion.DUR_QUICK)));
            if (Motion.level() == Motion.Level.OFF && now - tipSince >= delay) a = 1f;
            Tooltip.boundsW = boundsW; Tooltip.boundsH = boundsH;
            try { if (a > 0) Tooltip.draw(this, net.evadeclient.util.Lang.tr(tipText), tipSub == null ? null : net.evadeclient.util.Lang.tr(tipSub), tx1, ty1, tx2, ty2, a); } finally { Tooltip.boundsW = Tooltip.boundsH = 0; }
        } else {
            shownTip = null;
        }
        // Hits registered after this frame's topHit: the next begin() resolves hover against them.
    }

    // ------------------------------------------------------------------ registry

    /** Register a clickable, focusable region. Later registrations are on top. */
    /**
     * The bounds of the innermost hit region (this frame's so far, else last frame's) that encloses (x1, y1)-(x2, y2)
     * and is wider than it: the row or card a control sits in. Null when there is none.
     */
    public int[] container(int x1, int y1, int x2, int y2) {
        for (List<Hit> list : List.of(hits, lastHits)) {
            Hit best = null;
            for (Hit h : list)
                if (h.x1() <= x1 && h.y1() <= y1 && h.x2() >= x2 && h.y2() >= y2 && h.x2() - h.x1() > x2 - x1 + 8
                        && (best == null || (h.x2() - h.x1()) * (h.y2() - h.y1()) < (best.x2() - best.x1()) * (best.y2() - best.y1())))
                    best = h;
            if (best != null) return new int[]{best.x1(), best.y1(), best.x2(), best.y2()};
        }
        return null;
    }

    public void hit(String id, int x1, int y1, int x2, int y2, Runnable onClick) {
        add(new Hit(id, x1, y1, x2, y2, onClick == null ? null : (b, x, y) -> { if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) onClick.run(); }, true));
    }

    /** Register a region with a full click handler (any button, the click position). */
    public void hit(String id, int x1, int y1, int x2, int y2, ClickAction action, boolean focusable) {
        add(new Hit(id, x1, y1, x2, y2, action, focusable));
    }

    /** A region that swallows clicks and hover beneath it (a modal's scrim, an open popover's backdrop). */
    public void barrier(String id, int x1, int y1, int x2, int y2, Runnable onClick) {
        add(new Hit(id, x1, y1, x2, y2, (b, x, y) -> { if (onClick != null) onClick.run(); }, false));
    }

    // Hits registered between clipHits and unclipHits are cut to the clip (a scrolling region's view), and dropped
    // when nothing of them is inside it: a control scrolled out of sight is never clicked through the header.
    private boolean clipping;
    private int clipX1, clipY1, clipX2, clipY2;

    /** Clip the hits registered from now on to (x1, y1)-(x2, y2) (a scrolling view), until {@link #unclipHits}. */
    public void clipHits(int x1, int y1, int x2, int y2) {
        clipping = true;
        clipX1 = x1; clipY1 = y1; clipX2 = x2; clipY2 = y2;
    }

    /** Stop clipping hits (see {@link #clipHits}). */
    public void unclipHits() { clipping = false; }

    private void add(Hit h) {
        if (clipping) {
            int x1 = Math.max(h.x1(), clipX1), y1 = Math.max(h.y1(), clipY1), x2 = Math.min(h.x2(), clipX2), y2 = Math.min(h.y2(), clipY2);
            if (x2 <= x1 || y2 <= y1) return;
            if (x1 != h.x1() || y1 != h.y1() || x2 != h.x2() || y2 != h.y2()) h = new Hit(h.id(), x1, y1, x2, y2, h.action(), h.focusable());
        }
        hits.add(h);
    }

    /** Follow the mouse while {@code id} is pressed (registered with {@link #hit}). */
    public void onDrag(String id, DragAction action) { drags.put(id, action); }

    /** Keys for {@code id} while it is focused. */
    public void onKey(String id, KeyAction action) { keys.put(id, action); }

    /**
     * A modal is opening over the page: close the open popover (dropdown, colour picker) and drop the overlays and
     * tooltip queued so far this frame, so nothing from the page draws above the modal.
     */
    public void modal() {
        openPopup = null;
        overlays.clear();
        tipId = null;
    }

    /** Draw {@code r} after every component this frame (popovers, menus). */
    public void overlay(Runnable r) { overlays.add(r); }

    /** Show {@code text} (and an optional second paragraph) as the kit tooltip while (x1, y1)-(x2, y2) is hovered. */
    public void tooltip(String id, String text, String sub, int x1, int y1, int x2, int y2) {
        if (text == null || text.isEmpty()) return;
        if (focusVisible && id.equals(focused)) speech = sub == null || sub.isEmpty() ? text : text + ". " + sub;
        if (!id.equals(hovered) && (lastForced & HOVER) == 0) return;
        tipId = id; tipText = text; tipSub = sub;
        tx1 = x1; ty1 = y1; tx2 = x2; ty2 = y2;
    }

    /** Pin states (bits) for the next component only: the gallery shows every state at once this way. */
    public void force(int bits) { force = bits; }

    /** The state bits of {@code id} at (x1, y1)-(x2, y2) this frame (hover from the topmost hit, press, focus,
     *  disabled), plus any {@link #force forced} bits, which are consumed. */
    public int state(String id, int x1, int y1, int x2, int y2, boolean enabled) {
        int s = force;
        lastForced = force;
        force = 0;
        if (!enabled) return s | DISABLED;
        boolean over = id.equals(hovered);
        if (over) s |= HOVER;
        if (over && id.equals(pressed)) s |= PRESSED;
        if (id.equals(dragging)) s |= PRESSED | HOVER;
        if (focusVisible && id.equals(focused)) s |= FOCUSED;
        return s;
    }

    // ------------------------------------------------------------------ springs and memory

    /** A spring per id, chasing {@code target} with the {@link Motion#SNAPPY} preset (motion level honoured). */
    public float anim(String id, float target) { return anim(id, target, Motion.SNAPPY); }

    /** A spring per id with any preset. */
    public float anim(String id, float target, Motion.SpringToken t) {
        Motion.Spring s = springs.computeIfAbsent(id, k -> new Motion.Spring());
        return Motion.spring(s, target, t, dt);
    }

    /** Jump {@code id}'s spring to {@code v}. */
    public void snapAnim(String id, float v) { springs.computeIfAbsent(id, k -> new Motion.Spring()).set(v); }

    /** Arbitrary per-id memory for components (open state, scroll, last value). */
    @SuppressWarnings("unchecked")
    public <T> T mem(String id, T fallback) { return (T) memory.getOrDefault(id, fallback); }

    /** Remember {@code value} for {@code id} (read back with {@link #mem}). */
    public void remember(String id, Object value) { memory.put(id, value); }

    /** The text state of field {@code id}. */
    public TextState text(String id) { return texts.computeIfAbsent(id, k -> new TextState()); }

    /** The id of the open popover (dropdown, colour picker), or null. Only one is open at a time. */
    public String popup() { return openPopup; }

    public void popup(String id) { openPopup = id; }

    /** Use one of the frame's glows (at most {@link Tokens#MAX_GLOWS}): false when the budget is spent or glows are
     *  off (High Contrast, Reduce Transparency). */
    public boolean glow() {
        if (!Tokens.glows() || glows >= Tokens.MAX_GLOWS) return false;
        glows++;
        return true;
    }

    // ------------------------------------------------------------------ focus

    public String focused() { return focused; }

    /** Focus {@code id} (null clears). {@code visible}: show the ring (keyboard focus). */
    public void focus(String id, boolean visible) { focused = id; focusVisible = visible && id != null; }

    public boolean isFocused(String id) { return id.equals(focused); }

    // ------------------------------------------------------------------ input

    private static String topHit(List<Hit> list, double x, double y) {
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).contains(x, y)) return list.get(i).id();
        return null;
    }

    /** The last complete frame's hits (input arrives between frames). */
    private List<Hit> done() { return frameOpen ? lastHits : hits; }

    private Hit topHitObj(double x, double y) {
        List<Hit> list = done();
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).contains(x, y)) return list.get(i);
        return null;
    }

    /** Whether {@code id} was hovered (topmost) when this frame began. */
    public boolean hovered(String id) { return id.equals(hovered); }

    /** Tests: the ids of the last complete frame's hits. */
    public List<String> hitIdsForTest() {
        List<String> out = new ArrayList<>();
        for (Hit h : frameOpen ? lastHits : hits) out.add(h.id());
        return out;
    }

    /** Tests: the last complete frame's hit with this id (menu units), or null. */
    public Hit hitForTest(String id) {
        for (Hit h : frameOpen ? lastHits : hits) if (h.id().equals(id)) return h;
        return null;
    }

    /** A mouse press: runs the topmost hit's action. A press outside an open popover closes it. */
    public boolean mouseClicked(double x, double y, int button) {
        Hit h = topHitObj(x, y);
        if (h == null) {
            if (openPopup != null) { openPopup = null; return true; }
            if (focused != null && texts.containsKey(focused)) focused = null;
            return false;
        }
        // A press anywhere but on the open popover (or its trigger) closes it, and does nothing else.
        if (openPopup != null && !h.id().startsWith(openPopup)) { openPopup = null; return true; }
        pressed = h.id();
        if (h.focusable()) focus(h.id(), false);
        if (drags.containsKey(h.id()) && button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = h.id();
            drags.get(h.id()).drag(x, y);
        }
        if (h.action() != null) h.action().click(button, x, y);
        return true;
    }

    public boolean mouseReleased(double x, double y, int button) {
        boolean was = pressed != null || dragging != null;
        pressed = null;
        dragging = null;
        return was;
    }

    public boolean mouseDragged(double x, double y, int button) {
        if (dragging == null) return false;
        DragAction d = drags.get(dragging);
        if (d != null) d.drag(x, y);
        return true;
    }

    /** Scroll over a hit that registered a key action for scrolling (dropdown triggers cycle on the wheel). */
    public boolean mouseScrolled(double x, double y, double amount) {
        Hit h = topHitObj(x, y);
        if (h == null) return false;
        KeyAction k = keys.get(h.id() + "#wheel");
        return k != null && k.key(amount > 0 ? InputConstants.KEY_UP : InputConstants.KEY_DOWN, 0);
    }

    /** Keys: Tab / Shift+Tab move focus, Escape closes a popover, Enter / Space press the focused control, anything
     *  else goes to the focused control's key action. */
    public boolean keyPressed(int key, int modifiers) {
        if (focused != null) {
            KeyAction k = keys.get(focused);
            if (k != null && k.key(key, modifiers)) return true;
        }
        if (key == InputConstants.KEY_TAB) {
            // Focus is trapped above the last modal scrim (a dialog's own buttons).
            List<Hit> all = done(), order = new ArrayList<>();
            int from = 0;
            for (int j = 0; j < all.size(); j++) if (all.get(j).id().endsWith("#scrim")) from = j + 1;
            for (int j = from; j < all.size(); j++) if (all.get(j).focusable() && all.get(j).action() != null) order.add(all.get(j));
            if (order.isEmpty()) return false;
            int i = -1;
            for (int j = 0; j < order.size(); j++) if (order.get(j).id().equals(focused)) i = j;
            boolean back = (modifiers & InputConstants.MOD_SHIFT) != 0;
            int n = order.size();
            focus(order.get(((back ? i - 1 : i + 1) % n + n) % n).id(), true);
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE && openPopup != null) { openPopup = null; return true; }
        if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) && focused != null) {
            for (Hit h : done()) if (h.id().equals(focused) && h.action() != null) {
                h.action().click(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, (h.x1() + h.x2()) / 2.0, (h.y1() + h.y2()) / 2.0);
                focusVisible = true;
                return true;
            }
        }
        return false;
    }

    /** Typed characters go to the focused text field. */
    public boolean charTyped(int codePoint) {
        if (focused == null || !texts.containsKey(focused) || codePoint < 32) return false;
        TextState t = texts.get(focused);
        if (t.all) { t.text.setLength(0); t.caret = 0; t.all = false; }
        t.text.insert(Math.min(t.caret, t.text.length()), Character.toChars(codePoint));
        t.caret = Math.min(t.text.length(), t.caret + Character.charCount(codePoint));
        t.lastEdit = now;
        return true;
    }

    // ------------------------------------------------------------------ text

    /**
     * The legibility floor for screens drawn at a small device scale (the kit gallery, design-unit fits): every role
     * steps up until its capitals are at least 9 device px (11 for BODY) — see {@link UiFont#floorRole}. Off by
     * default (a screen opts in, because bigger roles take more room).
     */
    public boolean legibleFloor;

    /**
     * The compact step: on a panel drawn at one device px per design px (the compact tier) the small roles move one
     * step up (TINY to SMALL, SMALL to LABEL, CAPS_SM to CAPS), so footnotes stay readable at 854 x 480 (CRITIQUE7).
     * Set by the panel each frame.
     */
    public boolean stepSmall;

    /** {@code r}, or the role that meets the legibility floor at this frame's device scale when that is on. */
    public Role role(Role r) {
        if (stepSmall) r = switch (r) {
            case TINY -> Role.SMALL;
            case SMALL -> Role.LABEL;
            case CAPS_SM -> Role.CAPS;
            default -> r;
        };
        return legibleFloor ? UiFont.floorRole(r, net.evadeclient.util.Theme.deviceScale(ctx)) : r;
    }

    public void text(String s, int x, int y, int color, Role r) { UiFont.draw(ctx, tr, Lang.tr(s), x, y, color, role(r), smooth); }

    /** {@code s} with its caps optically centred on {@code centreY}. */
    public void textCentredY(String s, int x, float centreY, int color, Role r) {
        s = Lang.tr(s);
        r = role(r);
        float y = UiFont.centredY(r, centreY, smooth);
        int iy = (int) Math.floor(y);
        if (y == iy) { UiFont.draw(ctx, tr, s, x, iy, color, r, smooth); return; }
        var m = ctx.pose();
        m.pushMatrix();
        try { m.translate(0, y - iy); UiFont.draw(ctx, tr, s, x, iy, color, r, smooth); } finally { m.popMatrix(); }
    }

    public int width(String s, Role r) { return UiFont.width(ctx, tr, Lang.tr(s), role(r), smooth); }

    /** Width of text that is already in the menu language (no second lookup: a translated line can't be re-translated). */
    private int rawWidth(String s, Role r) { return UiFont.width(ctx, tr, s, role(r), smooth); }

    /** {@code s} cut to {@code max} px with an ellipsis. Cutting a headline (TITLE and up) is recorded: the
     *  responsive gametest fails on it. */
    public String ellipsize(String s, Role r, int max) {
        if (s == null) return "";
        s = Lang.tr(s);
        if (rawWidth(s, r) <= max) return s;
        if (r == Role.TITLE || r == Role.HEADLINE || r == Role.DISPLAY) truncatedHeadlines.add(s);
        String e = "…";
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (rawWidth(s.substring(0, mid).stripTrailing() + e, r) <= max) lo = mid; else hi = mid - 1;
        }
        return s.substring(0, lo).stripTrailing() + e;
    }

    /** {@code s} word-wrapped to {@code max} px (at most {@code maxLines}, the last one ellipsized). */
    public List<String> wrap(String s, Role r, int max, int maxLines) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        s = Lang.tr(s);
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String trial = line.isEmpty() ? word : line + " " + word;
            if (rawWidth(trial, r) <= max || line.isEmpty()) { line.setLength(0); line.append(trial); continue; }
            out.add(line.toString());
            line.setLength(0);
            line.append(word);
        }
        if (!line.isEmpty()) out.add(line.toString());
        if (out.size() > maxLines) {
            List<String> cut = new ArrayList<>(out.subList(0, maxLines));
            StringBuilder rest = new StringBuilder(cut.get(maxLines - 1));
            for (int i = maxLines; i < out.size(); i++) rest.append(' ').append(out.get(i));
            cut.set(maxLines - 1, ellipsize(rest.toString(), r, max));
            return cut;
        }
        return out;
    }

    // ------------------------------------------------------------------ responsive checks (gametests)

    /** The kit that finished a frame most recently (tests read its hits). */
    public static Kit LAST;
    /** Headlines (TITLE, HEADLINE, DISPLAY) that had to be ellipsized this frame. */
    public final List<String> truncatedHeadlines = new ArrayList<>();

    /**
     * Pairs of interactive regions of the last complete frame that partly overlap (one fully inside another, like a
     * toggle inside its row, is fine; touching edges are fine; modal scrims and popover backdrops are skipped).
     */
    public List<String> overlaps() {
        List<Hit> all = new ArrayList<>();
        for (Hit h : done()) if (isControl(h)) all.add(h);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++)
            for (int j = i + 1; j < all.size(); j++) {
                Hit a = all.get(i), b = all.get(j);
                boolean meet = a.x1() < b.x2() && b.x1() < a.x2() && a.y1() < b.y2() && b.y1() < a.y2();
                if (!meet || inside(a, b) || inside(b, a)) continue;
                out.add(a.id() + " x " + b.id());
            }
        return out;
    }

    private static boolean isControl(Hit h) {
        return h.action() != null && h.x2() > h.x1() && h.y2() > h.y1() && !h.id().endsWith("#scrim") && !h.id().endsWith("#menu")
                && !h.id().endsWith("#bg");
    }

    private static boolean inside(Hit in, Hit out) {
        return in.x1() >= out.x1() && in.x2() <= out.x2() && in.y1() >= out.y1() && in.y2() <= out.y2();
    }

    /** The scaled screen size. */
    public int screenW() { return boundsW > 0 ? boundsW : ctx.guiWidth(); }

    /** A screen drawn in design units (scaled) sets its own width and height here, in the units it passes to the
     *  kit, so popovers and tooltips flip and clamp against the real edges; 0 = the scaled window. */
    public int boundsW, boundsH;

    public int screenH() { return boundsH > 0 ? boundsH : ctx.guiHeight(); }
}
