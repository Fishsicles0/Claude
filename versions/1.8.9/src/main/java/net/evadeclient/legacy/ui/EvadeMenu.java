package net.evadeclient.legacy.ui;

import net.evadeclient.legacy.Evade;
import net.evadeclient.legacy.module.HudModule;
import net.evadeclient.legacy.module.Keys;
import net.evadeclient.legacy.module.Module;
import net.evadeclient.legacy.module.Setting;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Evade menu: categories on the left, mods on the right, a mod's options behind its row. Laid out on a 960 x 540
 * canvas that always fits the window, so it looks the same at every GUI scale.
 */
public final class EvadeMenu extends Screen {
    private static final int WINDOW = 0xF50E1015, CARD = 0xFF15171D, HOVER = 0xFF1B1E25, LINE = 0xFF262A33,
            TEXT = 0xFFF4F5F7, SOFT = 0xFFB4B8C1, DIM = 0xFF8C919C, FAINT = 0xFF636976, RED = 0xFFE11D2E, RED_TEXT = 0xFFFF5566;
    private static final float X = 40, Y = 10, W = 880, H = 520, SIDE_W = 184, CX = X + SIDE_W + 20, CW = W - SIDE_W - 40;

    private final Screen parent;
    private static Module.Category category;
    private static String search = "";
    private Module open;
    private boolean searching;
    private Setting.Key binding;
    private Setting.Str typing;
    private Setting.Num sliding;
    private float slideX, slideW;
    private float scroll, scrollTarget, listScroll, content, viewTop, viewH;
    private float mx, my, base = 1, zoom = 1, left, top;
    private final long openedAt = System.nanoTime();
    private long lastFrame = openedAt;
    private float dt;
    private final Map<Object, Float> anim = new HashMap<Object, Float>();

    private interface Action { void run(); }
    private static final class Hit { float x, y, w, h, pad; Action left; Setting.Num slider; boolean inList; }
    private List<Hit> hits = new ArrayList<Hit>(), building = new ArrayList<Hit>();
    private boolean inList;

    public EvadeMenu(Screen parent) { this.parent = parent; }

    @Override public void init() { Keyboard.enableRepeatEvents(true); }
    @Override public void removed() { Keyboard.enableRepeatEvents(false); if (Evade.config != null) Evade.config.save(); }
    @Override public boolean shouldPauseGame() { return false; }

    /** Open a mod's options (tests and the HUD layout use this). */
    public EvadeMenu show(Module m) { open = m; listScroll = scroll; scroll = scrollTarget = 0; return this; }
    public static void filter(Module.Category c, String text) { category = c; search = text; }

    // ---- drawing helpers ---------------------------------------------------------------------------------------

    private boolean over(float x, float y, float w, float h) { return mx >= x && my >= y && mx < x + w && my < y + h && (!inList || my >= viewTop && my < viewTop + viewH); }

    private Hit hit(float x, float y, float w, float h, Action a) {
        Hit t = new Hit();
        t.x = x; t.y = y; t.w = w; t.h = h; t.left = a; t.inList = inList;
        building.add(t);
        return t;
    }

    /** Eases the value kept under {@code key} toward {@code target}. */
    private float ease(Object key, float target, float speed) {
        Float v = anim.get(key);
        float n = v == null || !Evade.client.animations.on() ? target : v + (target - v) * (1 - (float) Math.exp(-dt * speed));
        if (Math.abs(n - target) < 0.004f) n = target;
        anim.put(key, n);
        return n;
    }

    private void toggle(Object key, float x, float y, boolean on, final Action flip) {
        float t = ease(key, on ? 1 : 0, 18);
        boolean h = over(x - 4, y - 4, 36, 22);
        Gfx.rect(x, y, 28, 14, 7, Gfx.mix(h ? 0xFF2E323B : 0xFF20232B, h ? 0xFFF42A3D : RED, t), Gfx.mix(0xFF444955, 0x00E11D2E, t));
        if (t > 0.5f) Gfx.rect(x + 6.5f, y + 4.5f, 1, 5, 0.5f, Gfx.alpha(0xFFFFFFFF, t * 2 - 1));
        else Gfx.ring(x + 21, y + 7, 1.8f, 0.9f, Gfx.alpha(FAINT, 1 - t * 2));
        Gfx.rect(x + 1.5f + 14 * t, y + 1.5f, 11, 11, 5.5f, Gfx.mix(0xFFDADDE3, 0xFFFFFFFF, t));
        hit(x - 4, y - 4, 36, 22, flip);
    }

    private void button(String label, float x, float y, float w, float h, boolean primary, Action a) {
        boolean o = over(x, y, w, h);
        Gfx.rect(x, y, w, h, 5, primary ? (o ? 0xFFF42A3D : RED) : (o ? 0xFF262A33 : HOVER), primary ? 0 : 0xFF2E323B);
        Type.BODY.centered(label, x + w / 2, y + h / 2, 9, TEXT);
        hit(x, y, w, h, a);
    }

    private static int onCount(Module.Category c) { int n = 0; for (Module m : Evade.MODULES) if ((c == null || m.category == c) && m.on()) n++; return n; }
    private static int count(Module.Category c) { int n = 0; for (Module m : Evade.MODULES) if (c == null || m.category == c) n++; return n; }

    // ---- frame --------------------------------------------------------------------------------------------------

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        long t = System.nanoTime();
        dt = Math.min(0.1f, (t - lastFrame) / 1e9f);
        lastFrame = t;
        net.minecraft.client.util.Window win = new net.minecraft.client.util.Window(client);
        base = win.getScaleFactor();
        float px = Math.min(client.width / 960f, client.height / 540f);
        Gfx.begin(base);
        if (client.world == null) Gfx.rect(0, 0, width + 1, height + 1, 0, 0xFF07080B);
        float in = Evade.client.animations.on() ? Math.min(1, (t - openedAt) / 1.6e8f) : 1;
        in = 1 - (1 - in) * (1 - in) * (1 - in);
        Gfx.rect(0, 0, width + 1, height + 1, 0, Gfx.alpha(0x99040507, in));
        float s = px / base * (0.98f + 0.02f * in);
        zoom = s;
        left = (client.width / base - 960 * s) / 2;
        top = (client.height / base - 540 * s) / 2;
        Gfx.fade = in;
        Gfx.push(left, top, s);
        pointer(Mouse.getX(), Mouse.getY());
        building = new ArrayList<Hit>();
        if (sliding != null) { if (Mouse.isButtonDown(0)) slide(); else sliding = null; }

        Gfx.shadow(X, Y + 6, W, H, 12, 22, 0x90000000);
        Gfx.rect(X, Y, W, H, 12, WINDOW, LINE);
        sidebar();
        if (open != null) options(); else list();
        Gfx.pop();
        Gfx.end();
        hits = building;
    }

    private void sidebar() {
        Gfx.rect(X + SIDE_W, Y + 1, 1, H - 2, 0, 0xFF1B1E25);
        Images.draw("logo_mark_brand", X + 18, Y + 15, 26, 0xFFFFFFFF);
        Images.draw("logo_word", X + 46, Y + 15, 21, 0xFFFFFFFF);
        Type.BODY.draw("MINECRAFT 1.8.9", X + 47, Y + 39, 5.8f, DIM, 1.1f);
        float y = Y + 62;
        y = nav(null, "All mods", "nav/all", y) + 8;
        Type.STRONG.draw("CATEGORIES", X + 22, y + 6, 6.5f, FAINT, 1);
        y += 18;
        for (Module.Category c : Module.Category.values()) y = nav(c, c.title, c.icon, y);
        y += 8;
        Type.STRONG.draw("TOOLS", X + 22, y + 6, 6.5f, FAINT, 1);
        y += 18;
        final Screen self = this;
        tool("HUD layout", "nav/edit", y, new Action() { @Override public void run() { client.setScreen(new HudEditor(self)); } });
        tool("Game options", "nav/settings", y + 30, new Action() { @Override public void run() { client.setScreen(new net.minecraft.client.gui.screen.SettingsScreen(self, client.options)); } });
        Gfx.rect(X + 16, Y + H - 50, SIDE_W - 32, 1, 0, 0xFF1B1E25);
        String name = client.getSession().getUsername();
        Type.BODY.draw(Type.BODY.fit(Evade.on(Evade.nick) ? Evade.nick.apply(name) : name, SIDE_W - 44, 9), X + 22, Y + H - 33, 9, TEXT);
        Type.BODY.draw("Evade " + Evade.version, X + 22, Y + H - 20, 7.5f, DIM);
    }

    private float nav(final Module.Category c, String label, String icon, float y) {
        boolean sel = open == null && category == c && search.isEmpty() || open != null && open.category == c, h = over(X + 12, y, SIDE_W - 24, 28);
        if (sel) Gfx.rect(X + 12, y, SIDE_W - 24, 28, 5, 0xFF33050D, RED);
        else if (h) Gfx.rect(X + 12, y, SIDE_W - 24, 28, 5, CARD);
        Images.icon(icon, X + 30, y + 14, 15, sel ? RED_TEXT : DIM);
        Type.BODY.draw(label, X + 46, y + 14, 9.5f, sel ? RED_TEXT : h ? TEXT : SOFT);
        if (c != null) {
            String n = String.valueOf(count(c));
            float w = Type.BODY.width(n, 7) + 11;
            Gfx.rect(X + SIDE_W - 20 - w, y + 7.5f, w, 13, 6.5f, HOVER);
            Type.BODY.centered(n, X + SIDE_W - 20 - w / 2, y + 14, 7, SOFT);
        }
        hit(X + 12, y, SIDE_W - 24, 28, new Action() { @Override public void run() { category = c; search = ""; searching = false; back(); scroll = scrollTarget = 0; } });
        return y + 30;
    }

    private void tool(String label, String icon, float y, Action a) {
        boolean h = over(X + 12, y, SIDE_W - 24, 28);
        if (h) Gfx.rect(X + 12, y, SIDE_W - 24, 28, 5, CARD);
        Images.icon(icon, X + 30, y + 14, 14, DIM);
        Type.BODY.draw(label, X + 46, y + 14, 9.5f, h ? TEXT : SOFT);
        hit(X + 12, y, SIDE_W - 24, 28, a);
    }

    private void closeButton() {
        boolean h = over(X + W - 40, Y + 18, 24, 24);
        if (h) Gfx.rect(X + W - 40, Y + 18, 24, 24, 5, HOVER);
        Images.icon("nav/close", X + W - 28, Y + 30, 13, h ? TEXT : SOFT);
        hit(X + W - 40, Y + 18, 24, 24, new Action() { @Override public void run() { client.setScreen(parent); } });
    }

    private void startList(float top) {
        viewTop = top; viewH = Y + H - 10 - top;
        scroll = ease("scroll", scrollTarget, 22);
        Gfx.clip(X + SIDE_W + 1, viewTop, W - SIDE_W - 2, viewH);
        inList = true;
    }

    private void endList(float bottom) {
        inList = false;
        Gfx.unclip();
        content = bottom + scroll - viewTop + 6;
        float max = Math.max(0, content - viewH);
        scrollTarget = Math.max(0, Math.min(max, scrollTarget));
        if (max <= 0) return;
        float h = Math.max(24, viewH * viewH / content), y = viewTop + (viewH - h) * Math.min(1, scroll / max);
        Gfx.rect(X + W - 9, y, 3, h, 1.5f, 0xFF2E323B);
    }

    private void list() {
        closeButton();
        Type.DISPLAY.draw(category == null ? "All mods" : category.title, CX, Y + 30, 18, TEXT);
        float tw = Type.DISPLAY.width(category == null ? "All mods" : category.title, 18);
        String n = onCount(category) + "/" + count(category) + " on";
        float nw = Type.BODY.width(n, 7) + 12;
        Gfx.rect(CX + tw + 10, Y + 24, nw, 14, 7, HOVER);
        Type.BODY.centered(n, CX + tw + 10 + nw / 2, Y + 31, 7, SOFT);
        float sx = X + W - 306, sw = 256;
        Gfx.rect(sx, Y + 18, sw, 24, 5, 0xFF0B0C10, searching ? RED : 0xFF262A33);
        Images.icon("nav/search", sx + 13, Y + 30, 11, DIM);
        if (search.isEmpty() && !searching) Type.BODY.draw("Search mods and settings", sx + 25, Y + 30, 9, FAINT);
        else {
            Type.BODY.draw(search, sx + 25, Y + 30, 9, TEXT);
            if (searching && System.currentTimeMillis() / 500 % 2 == 0) Gfx.rect(sx + 26 + Type.BODY.width(search, 9), Y + 24, 1, 12, 0, RED_TEXT);
        }
        hit(sx, Y + 18, sw, 24, new Action() { @Override public void run() { searching = true; } });
        Gfx.rect(CX, Y + 54, CW, 1, 0, 0xFF1B1E25);

        startList(Y + 56);
        float y = viewTop + 8 - scroll;
        String q = search.trim().toLowerCase(Locale.ROOT);
        boolean any = false;
        for (Module.Category c : Module.Category.values()) {
            if (category != null && category != c && q.isEmpty()) continue;
            boolean head = false;
            for (Module m : Evade.MODULES) {
                if (m.category != c || !matches(m, q)) continue;
                if (!head && (category == null || !q.isEmpty())) {
                    Type.STRONG.draw(c.title.toUpperCase(Locale.ROOT), CX, y + 8, 7, DIM, 1);
                    y += 20;
                }
                head = any = true;
                if (y + 40 > viewTop && y < viewTop + viewH) row(m, y);
                y += 46;
            }
            if (head) y += 8;
        }
        if (!any) Type.BODY.centered("Nothing matches \u201c" + search + "\u201d.", CX + CW / 2, viewTop + 70, 10, DIM);
        endList(y);
    }

    private static boolean matches(Module m, String q) {
        if (q.isEmpty()) return true;
        if (m.name.toLowerCase(Locale.ROOT).contains(q) || m.description.toLowerCase(Locale.ROOT).contains(q)) return true;
        for (Setting<?> s : m.settings) if (s.name.toLowerCase(Locale.ROOT).contains(q)) return true;
        return false;
    }

    private void row(final Module m, float y) {
        boolean fixed = m == Evade.client, on = m.on() && !fixed, h = over(CX, y, CW, 40);
        float t = ease(m, on ? 1 : 0, 16);
        Gfx.rect(CX, y, CW, 40, 7, Gfx.mix(h ? HOVER : CARD, h ? 0xFF34101A : 0xFF290D15, t), Gfx.mix(LINE, 0xFFB8142A, t));
        if (t > 0) Gfx.line(CX + 4, y + 28, CX + 7, y + 12, 1.8f, Gfx.alpha(RED, t));
        Images.icon(m.icon, CX + 24, y + 20, 15, Gfx.mix(DIM, RED_TEXT, t));
        Type.STRONG.draw(m.name, CX + 46, y + 14, 9.5f, TEXT);
        Type.BODY.draw(Type.BODY.fit(m.description, CW - 140, 7.5f), CX + 46, y + 27, 7.5f, DIM);
        hit(CX, y, CW, 40, new Action() { @Override public void run() { show(m); } });
        Images.icon("nav/settings", CX + CW - 56, y + 20, 12, h ? SOFT : FAINT);
        if (!fixed) toggle(m.name, CX + CW - 40, y + 13, on, new Action() { @Override public void run() { m.setOn(!m.on()); } });
    }

    // ---- one mod's options -------------------------------------------------------------------------------------

    private void back() {
        if (open == null) return;
        open = null;
        binding = null; typing = null;
        scroll = scrollTarget = listScroll;
        anim.put("scroll", scroll);
    }

    private void options() {
        final Module m = open;
        closeButton();
        boolean h = over(CX - 4, Y + 18, 24, 24);
        if (h) Gfx.rect(CX - 4, Y + 18, 24, 24, 5, HOVER);
        Images.icon("nav/chevron_l", CX + 8, Y + 30, 13, h ? TEXT : SOFT);
        hit(CX - 4, Y + 18, 24, 24, new Action() { @Override public void run() { back(); } });
        Images.icon(m.icon, CX + 38, Y + 30, 17, RED_TEXT);
        Type.DISPLAY.draw(m.name, CX + 54, Y + 25, 14, TEXT);
        Type.BODY.draw(Type.BODY.fit(m.description, CW - 190, 8), CX + 54, Y + 40, 8, DIM);
        if (m != Evade.client) toggle(m.name, X + W - 82, Y + 23, m.on(), new Action() { @Override public void run() { m.setOn(!m.on()); } });
        Gfx.rect(CX, Y + 54, CW, 1, 0, 0xFF1B1E25);

        startList(Y + 56);
        float y = viewTop + 10 - scroll;
        for (Setting<?> s : m.settings) y = setting(s, y);
        if (m != Evade.client) y = setting(m.toggleKey, y);
        y += 6;
        button("Reset options", CX, y, 92, 24, false, new Action() { @Override public void run() {
            for (Setting<?> s : m.settings) s.reset();
            m.toggleKey.reset();
        } });
        if (m instanceof HudModule) {
            final Screen self = this;
            button("Move on screen", CX + 100, y, 100, 24, true, new Action() { @Override public void run() { m.setOn(true); client.setScreen(new HudEditor(self)); } });
        }
        endList(y + 30);
    }

    private float setting(final Setting<?> s, float y) {
        boolean colour = s instanceof Setting.Colour;
        float h = colour ? 58 : 34, r = CX + CW - 14, cy = y + (colour ? 15 : 17);
        Gfx.rect(CX, y, CW, h, 6, CARD, LINE);
        Type.BODY.draw(s.name, CX + 14, cy, 9, TEXT);
        if (s.changed()) {
            float w = CX + 20 + Type.BODY.width(s.name, 9);
            boolean o = over(w, cy - 8, 16, 16);
            Images.icon("nav/reset", w + 8, cy, 9, o ? TEXT : FAINT);
            hit(w, cy - 8, 16, 16, new Action() { @Override public void run() { s.reset(); } });
        }
        if (s instanceof Setting.Bool) {
            final Setting.Bool b = (Setting.Bool) s;
            toggle(s, r - 28, y + 10, b.on(), new Action() { @Override public void run() { b.set(!b.on()); } });
        } else if (s instanceof Setting.Num) slider((Setting.Num) s, r - 230, cy);
        else if (s instanceof Setting.Mode) modes((Setting.Mode) s, r, cy);
        else if (s instanceof Setting.Key) keyBox((Setting.Key) s, r, cy);
        else if (s instanceof Setting.Str) textBox((Setting.Str) s, r, cy);
        else colours((Setting.Colour) s, r, y);
        return y + h + 6;
    }

    private void slider(Setting.Num n, float x, float cy) {
        float w = 170, t = ease(n, (float) ((n.get() - n.min) / (n.max - n.min)), sliding == n ? 60 : 20);
        boolean h = over(x - 6, cy - 9, w + 12, 18) || sliding == n;
        Gfx.rect(x, cy - 1.5f, w, 3, 1.5f, 0xFF2E323B);
        Gfx.rect(x, cy - 1.5f, Math.max(3, w * t), 3, 1.5f, RED);
        float k = h ? 6 : 5;
        Gfx.rect(x + w * t - k, cy - k, k * 2, k * 2, k, 0xFFFFFFFF);
        Type.BODY.right(n.text(), x + 230, cy, 9, SOFT);
        Hit t2 = hit(x - 6, cy - 9, w + 12, 18, null);
        t2.slider = n;
        t2.pad = 6;
    }

    private void slide() { sliding.set(sliding.min + (sliding.max - sliding.min) * Math.max(0, Math.min(1, (mx - slideX) / slideW))); }

    private void modes(final Setting.Mode m, float right, float cy) {
        float total = 4;
        for (String o : m.options) total += Type.BODY.width(o, 8.5f) + 18;
        float x = right - total;
        Gfx.rect(x, cy - 10, total, 20, 10, 0xFF0B0C10, LINE);
        x += 2;
        for (final String o : m.options) {
            float w = Type.BODY.width(o, 8.5f) + 18;
            boolean sel = m.is(o), h = over(x, cy - 8, w, 16);
            if (sel) Gfx.rect(x, cy - 8, w, 16, 8, RED);
            Type.BODY.centered(o, x + w / 2, cy, 8.5f, sel || h ? TEXT : DIM);
            hit(x, cy - 8, w, 16, new Action() { @Override public void run() { m.set(o); } });
            x += w;
        }
    }

    private void keyBox(final Setting.Key k, float right, float cy) {
        String s = binding == k ? "Press a key\u2026" : Keys.name(k.get());
        float w = Math.max(60, Type.BODY.width(s, 8.5f) + 20);
        boolean h = over(right - w, cy - 10, w, 20);
        Gfx.rect(right - w, cy - 10, w, 20, 5, h ? 0xFF262A33 : HOVER, binding == k ? RED : 0xFF2E323B);
        Type.BODY.centered(s, right - w / 2, cy, 8.5f, binding == k ? RED_TEXT : k.get() == 0 ? FAINT : TEXT);
        hit(right - w, cy - 10, w, 20, new Action() { @Override public void run() { binding = binding == k ? null : k; } });
    }

    private void textBox(final Setting.Str s, float right, float cy) {
        float w = 200;
        Gfx.rect(right - w, cy - 10, w, 20, 5, 0xFF0B0C10, typing == s ? RED : LINE);
        Type.BODY.draw(s.get(), right - w + 9, cy, 9, TEXT);
        if (typing == s && System.currentTimeMillis() / 500 % 2 == 0) Gfx.rect(right - w + 10 + Type.BODY.width(s.get(), 9), cy - 6, 1, 12, 0, RED_TEXT);
        hit(right - w, cy - 10, w, 20, new Action() { @Override public void run() { typing = s; } });
    }

    private void colours(final Setting.Colour c, float right, float y) {
        Gfx.rect(right - 40, y + 7, 40, 16, 4, c.get(), 0xFF444955);
        Type.BODY.right(String.format("#%06X", c.get() & 0xFFFFFF), right - 48, y + 15, 8.5f, SOFT);
        float x = CX + 14;
        for (final int p : Setting.Colour.PALETTE) {
            boolean sel = (c.get() & 0xFFFFFF) == (p & 0xFFFFFF);
            if (sel) Gfx.ring(x + 9, y + 41, 10.5f, 1.4f, TEXT);
            Gfx.rect(x + 1, y + 33, 16, 16, 8, p);
            hit(x - 2, y + 30, 22, 22, new Action() { @Override public void run() { c.set(c.get() & 0xFF000000 | p & 0xFFFFFF); } });
            x += 24;
        }
        // Any other colour: a hue strip and an opacity strip.
        x += 12;
        strip(c, x, y + 38, 150, true);
        strip(c, x + 172, y + 38, right - x - 172, false);
    }

    private void strip(final Setting.Colour c, final float x, float y, final float w, final boolean hue) {
        int rgb = c.get() & 0xFFFFFF;
        float at;
        if (hue) {
            for (int i = 0; i < 6; i++) Gfx.sideGradient(x + w * i / 6, y, w / 6, 6, 0xFF000000 | java.awt.Color.HSBtoRGB(i / 6f, 0.85f, 0.95f), 0xFF000000 | java.awt.Color.HSBtoRGB((i + 1) / 6f, 0.85f, 0.95f));
            at = java.awt.Color.RGBtoHSB(rgb >> 16, rgb >> 8 & 255, rgb & 255, null)[0];
        } else {
            Gfx.rect(x, y, w, 6, 0, 0xFF20232B);
            Gfx.sideGradient(x, y, w, 6, rgb, 0xFF000000 | rgb);
            at = (c.get() >>> 24) / 255f;
        }
        Gfx.rect(x + w * at - 2, y - 3, 4, 12, 2, 0xFFFFFFFF, 0xFF0E1015);
        Hit h = hit(x - 3, y - 6, w + 6, 18, null);
        h.pad = 3;
        h.slider = new Setting.Num("", 0, 0, 1, 0.004, "") {
            @Override public void set(Double v) {
                super.set(v);
                if (hue) c.set(c.get() & 0xFF000000 | java.awt.Color.HSBtoRGB(value.floatValue(), 0.85f, 0.95f) & 0xFFFFFF);
                else c.set((int) Math.round(Math.max(0.05, value) * 255) << 24 | c.get() & 0xFFFFFF);
            }
        };
    }

    // ---- input --------------------------------------------------------------------------------------------------

    private void pointer(int x, int y) {
        mx = (x / base - left) / zoom;
        my = ((client.height - y - 1) / base - top) / zoom;
    }

    /** Where the mouse was when it happened, not where the last frame drew it: quick clicks at a low frame rate still land. */
    @Override
    protected void mouseDragged(int x, int y, int button, long time) {
        pointer(Mouse.getEventX(), Mouse.getEventY());
        if (sliding != null) slide();
    }

    @Override
    protected void mouseReleased(int x, int y, int button) {
        pointer(Mouse.getEventX(), Mouse.getEventY());
        if (sliding != null && button == 0) { slide(); sliding = null; }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        pointer(Mouse.getEventX(), Mouse.getEventY());
        if (binding != null && button > 1) { binding.set(button - 100); binding = null; return; }
        searching = false;
        typing = null;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (mx < h.x || my < h.y || mx >= h.x + h.w || my >= h.y + h.h || h.inList && (my < viewTop || my >= viewTop + viewH)) continue;
            if (button != 0) return;
            if (h.slider != null) { sliding = h.slider; slideX = h.x + h.pad; slideW = h.w - h.pad * 2; slide(); }
            else {
                client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(new net.minecraft.util.Identifier("gui.button.press"), 1));
                h.left.run();
            }
            return;
        }
        binding = null;
    }

    @Override
    public void handleMouse() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollTarget = Math.max(0, Math.min(Math.max(0, content - viewH), scrollTarget - Math.signum(wheel) * 56));
        super.handleMouse();
    }

    @Override
    protected void keyPressed(char c, int code) {
        if (binding != null) {
            binding.set(code == Keyboard.KEY_ESCAPE || code == Keyboard.KEY_BACK ? 0 : code);
            if (binding == Evade.client.menu && binding.get() == 0) binding.reset(); // the menu must stay reachable
            binding = null;
            return;
        }
        if (typing != null) {
            if (code == Keyboard.KEY_ESCAPE || code == Keyboard.KEY_RETURN) typing = null;
            else if (code == Keyboard.KEY_BACK) { if (!typing.get().isEmpty()) typing.set(typing.get().substring(0, typing.get().length() - 1)); }
            else if (c >= 32 && c != 127 && c != '\u00a7' && typing.get().length() < typing.max) typing.set(typing.get() + c);
            return;
        }
        if (code == Keyboard.KEY_ESCAPE) {
            if (searching || !search.isEmpty()) { search = ""; searching = false; }
            else if (open != null) back();
            else client.setScreen(parent);
            return;
        }
        if (code == Evade.client.menu.get() && !searching) { client.setScreen(parent); return; }
        if (open != null) return;
        if (code == Keyboard.KEY_BACK) { if (!search.isEmpty()) search = search.substring(0, search.length() - 1); }
        else if (code == Keyboard.KEY_F && hasControlDown()) searching = true;
        else if (c >= 32 && c != 127 && c != '\u00a7' && search.length() < 30 && !hasControlDown()) { searching = true; search += c; scrollTarget = 0; }
    }
}
