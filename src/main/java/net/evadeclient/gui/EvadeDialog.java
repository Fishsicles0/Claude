package net.evadeclient.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.SearchField;
import net.evadeclient.module.client.ClientSettings;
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

import java.util.ArrayList;
import java.util.List;

/**
 * The modal every small Evade window shares (spec 6.13): Open to Friends, player cards, cloud backup, server prompts,
 * the benchmark card, Safe Start, launcher joins, the Hypixel key. An e5 window (r12, 20 padding) over a dithered
 * scrim with the world blurred behind; an optional icon tile and the HEADLINE title; the body the subclass draws
 * ({@link #renderBody}); and the actions right-aligned in the footer (quiet ones first, the one primary last).
 * Everything is kit: buttons, text fields (with an optional mask for secrets), keyboard focus.
 *
 * <p>Esc cancels ({@link #onClose}); Enter runs the primary action unless a field or a focused control takes it.
 * Motion: a fade, a 0.97 to 1 scale and a 10 px rise (Full); a short fade (Reduced); nothing (Off).
 */
public abstract class EvadeDialog extends Screen {
    protected final Screen parent;
    protected final Kit kit = new Kit();
    /** The window; the content area starts at ({@link #bx}, {@link #by}) and is {@link #bw} wide. */
    protected int px, py, pw, ph, bx, by, bw;
    protected boolean smooth = true;
    private long openedAt;

    public static final int PAD = Tokens.S7, HEAD_H = 56, FOOT_H = 56, TITLE_H = HEAD_H;

    /** A footer action. */
    public static final class Act {
        String label, icon;
        Button.Variant variant;
        final Runnable run;
        public boolean active = true;
        /** Shown on the left side of the footer (a quiet extra like "Get a key"). */
        boolean left;

        Act(String label, Button.Variant v, Runnable run) { this.label = label; this.variant = v; this.run = run; }

        public void setLabel(String s) { label = s; }
        public Act icon(String i) { icon = i; return this; }
        public Act left() { left = true; return this; }
    }

    private final List<Act> acts = new ArrayList<>();

    protected EvadeDialog(String title, Screen parent) {
        super(Component.literal(title));
        this.parent = parent;
    }

    /** Window size wanted, the title and footer included (clamped to the screen). */
    protected int prefWidth() { return 400; }
    protected abstract int prefHeight();

    /** An icon in a tile before the title (null: none). */
    protected String titleIcon() { return null; }

    /** The title icon's colour (a status colour for a warning or error dialog). */
    protected int titleIconColor() { return Tokens.N900; }

    /** The title shown (default: the screen's title). */
    protected String heading() { return title.getString(); }

    /** Draw the body inside (bx, by)-(bx + bw, footer). Report how far it reaches with {@link #reach}. */
    protected void renderBody(GuiGraphics ctx, int mx, int my) {}

    /** Whether the window's height follows its body (default) or is always {@link #prefHeight}. */
    protected boolean autoHeight() { return true; }

    private int bodyBottom, frames;

    /** The body reaches down to {@code y} (the auto height is the lowest reach, then the footer). */
    protected void reach(int y) { bodyBottom = Math.max(bodyBottom, y); }

    /** Lays out the window and clears the actions; subclasses call this first in {@link #init} and then add actions. */
    protected void frame() {
        ClientSettings s = EvadeClient.modules == null ? null : EvadeClient.modules.get(ClientSettings.class);
        smooth = s == null || s.smoothFont.get();
        if (openedAt == 0) openedAt = System.currentTimeMillis();
        layout();
        acts.clear();
    }

    /** Size and place the window (auto height: the body's reach plus the footer, from the last frame). */
    private void layout() {
        pw = Math.min(prefWidth(), width - 20);
        int max = Math.min(prefHeight(), height - 20);
        if (autoHeight() && bodyBottom > 0) {
            int want = Math.min(height - 20, (bodyBottom - py) + 20 + (acts.isEmpty() ? 0 : FOOT_H));
            if (frames < 3) kit.snapAnim("dlg#h", want);
            ph = Math.round(kit.anim("dlg#h", want, Motion.SMOOTH));
        } else {
            ph = max;
        }
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        bx = px + PAD;
        bw = pw - 2 * PAD;
        by = py + HEAD_H + 14;
    }

    @Override
    protected void init() {
        frame();
    }

    /** Adds a footer action (in order: quiet ones first, the primary last). */
    protected Act action(String label, Button.Variant v, Runnable run) {
        Act a = new Act(label, v, run);
        acts.add(a);
        return a;
    }

    /** A secondary footer action (old signature: the position is laid out by the footer now). */
    protected Act button(String label, int x, int y, int w, Runnable run) {
        return action(label, Button.Variant.SECONDARY, run);
    }

    /** The primary action, run by Enter: the last enabled one with the primary variant. */
    private Act primary() {
        for (int i = acts.size() - 1; i >= 0; i--) if (acts.get(i).variant == Button.Variant.PRIMARY && acts.get(i).active) return acts.get(i);
        return null;
    }

    // ------------------------------------------------------------------ frame

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ClientSettings s = EvadeClient.modules == null ? null : EvadeClient.modules.get(ClientSettings.class);
        if (s != null) s.applyTheme();
        if (s == null || s.blur.get()) super.renderBackground(ctx, mouseX, mouseY, delta);
        Paint.scrim(ctx, width, height, fade());
    }

    private float fade() {
        Motion.Level l = Motion.level();
        if (l == Motion.Level.OFF) return 1f;
        int d = l == Motion.Level.REDUCED ? Motion.DUR_REDUCED_MAX : Motion.DUR_QUICK;
        return Motion.standard((System.currentTimeMillis() - openedAt) / (float) d);
    }

    /** GUI px per design px this frame, and whether the window is in the compact tier ({@link PanelFit}). */
    protected float vs = 1f;
    protected boolean compact;

    private MouseButtonEvent design(MouseButtonEvent c) { return vs == 1f ? c : new MouseButtonEvent(c.x() / vs, c.y() / vs, c.buttonInfo()); }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        // Design px at a whole number of device px each, like the panels and the menu (1 per design px on small
        // windows, where 2 would overflow).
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
            renderDialog(ctx, (int) Math.floor(mx / vs), (int) Math.floor(my / vs), delta);
        } finally {
            UiFont.designG = 0;
            mm.popMatrix();
            width = realW;
            height = realH;
        }
    }

    private void renderDialog(GuiGraphics ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        kit.begin(ctx, mx, my);
        layout();
        frames++;
        bodyBottom = 0;
        float base = Theme.fade;
        float a = fade();
        float rise = Motion.decorative() ? Motion.standard(Motion.clamp01((System.currentTimeMillis() - openedAt) / (float) Motion.DUR_SLOW)) : 1f;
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
            // One chrome dialect with the panels: e5 in the window family's hue, a 56 header with a 32 icon tile,
            // HEADLINE and the close x, a fading divider, and a 56 footer with the actions on the right.
            if (net.evadeclient.render.ui.Glass.on()) // Evade Glass shell (SHEET), over the page it belongs to
                Paint.glass(ctx, px, py, px + pw, py + ph, Tokens.R_LG, net.evadeclient.gui.kit.GlassStyle.SHEET, 0, mx, my, 0, 0);
            else Paint.surface(ctx, px, py, px + pw, py + ph, Tokens.R_LG, Tokens.E5.withFill(Theme.alpha(Tokens.N300, 0.98f)), 0, Float.NaN);
            int tx = px + PAD;
            float tcy = py + HEAD_H / 2f;
            String icon = titleIcon();
            if (icon != null) {
                Paint.surface(ctx, tx, tcy - 16, tx + 32, tcy + 16, Tokens.R_SM, Tokens.E3.noAmbient(), 0, Float.NaN);
                int ic = titleIconColor();
                if (ic != Tokens.N900) Paint.rect(ctx, tx, tcy - 16, tx + 32, tcy + 16, Tokens.R_SM, Theme.alpha(ic, 0.14f));
                PanelGlyphs.draw(ctx, icon, tx + 8, tcy - 8, 16, ic);
                tx += 32 + Tokens.S5;
            }
            int closeX = px + pw - PAD + 4 - 24;
            Button.icon(kit, "dlg#close", closeX, Math.round(tcy - 12), 24, "close", "Close (Esc)", true, this::onClose);
            String head = heading();
            if (head != null && !head.isEmpty())
                kit.textCentredY(kit.ellipsize(head, Role.HEADLINE, closeX - 8 - tx), tx, tcy, Tokens.N950, Role.HEADLINE);
            Paint.fadeLine(ctx, px + 10, py + HEAD_H, px + pw - 10, Theme.alpha(Tokens.LINE, 0.06f));
            renderBody(ctx, mx, my);
            if (!acts.isEmpty()) Paint.fadeLine(ctx, px + 10, py + ph - FOOT_H, px + pw - 10, Theme.alpha(Tokens.LINE, 0.06f));
            drawActions();
            kit.end();
        } finally {
            m.popMatrix();
            Theme.fade = base;
        }
    }

    private void drawActions() {
        if (acts.isEmpty()) return;
        int y = py + ph - (FOOT_H + Button.Size.MD.h) / 2;
        int right = px + pw - PAD, left = px + PAD;
        for (int i = acts.size() - 1; i >= 0; i--) {
            Act a = acts.get(i);
            if (a.left) continue;
            int w = Button.width(kit, a.label, Button.Size.MD, a.icon, false);
            right -= w;
            Button.draw(kit, "act" + i, right, y, w, Button.Size.MD, a.variant, a.label, a.icon, a.active, a.run);
            right -= Tokens.S3;
        }
        for (int i = 0; i < acts.size(); i++) {
            Act a = acts.get(i);
            if (!a.left) continue;
            int w = Button.width(kit, a.label, Button.Size.MD, a.icon, false);
            Button.draw(kit, "act" + i, left, y, w, Button.Size.MD, a.variant, a.label, a.icon, a.active, a.run);
            left += w + Tokens.S3;
        }
    }

    // ------------------------------------------------------------------ body helpers

    /** Old helper: the title is drawn by the frame now. */
    protected void title(GuiGraphics ctx, String text) {}

    protected void line(GuiGraphics ctx, String text, int x, int y, int color) {
        UiFont.draw(ctx, font, text, x, y, color, Role.SMALL, smooth);
    }

    /** Draws {@code text} (BODY) wrapped to the content width from {@code y}; returns the y below it. */
    protected int para(GuiGraphics ctx, String text, int y, int color) {
        return para(text, bx, y, bw, color, Role.BODY);
    }

    /** {@code text} wrapped to {@code w} in {@code role} from (x, y); returns the y below it. */
    protected int para(String text, int x, int y, int w, int color, Role role) {
        int lh = role == Role.BODY ? 12 : role == Role.SMALL ? 11 : 12;
        for (String para : text.split("\n")) {
            for (String l : kit.wrap(para, role, w, 20)) {
                kit.text(l, x, y, color, role);
                y += lh;
            }
        }
        reach(y);
        return y;
    }

    /** A note line with a status icon in front (never colour alone): {@code icon} info / warn / check / error. */
    protected int note(String icon, int color, String text, int y) {
        Icons.draw(kit.ctx, icon, bx, y, 11, color);
        return para(text, bx + 16, y, bw - 16, Tokens.N800, Role.SMALL);
    }

    protected List<String> wrap(String text, int w) {
        List<String> out = new ArrayList<>();
        for (String para : text.split("\n")) out.addAll(kit.wrap(para, Role.SMALL, w, 50));
        return out;
    }

    /**
     * A one-line kit text field (sunken, accent ring when focused). {@code masked} hides the text behind dots
     * (secrets). Returns the text.
     */
    protected String field(String id, int x, int y, int w, String placeholder, boolean masked, int max) {
        String s = SearchField.draw(kit, id, x, y, w, placeholder, null, false);
        reach(y + SearchField.H);
        if (s.length() > max) { s = s.substring(0, max); SearchField.set(kit, id, s); }
        if (masked && !s.isEmpty()) {
            // Paint over the text with dots (the field's editing stays the kit's).
            float cy = y + SearchField.H / 2f;
            int fill = kit.isFocused(id) ? Tokens.N150 : Theme.lerpColor(Tokens.N150, Tokens.N200, 0.5f * kit.anim(id + "#h", kit.hovered(id) ? 1f : 0f));
            Paint.rect(kit.ctx, x + 4, y + 3, x + w - 22, y + SearchField.H - 3, 2, fill);
            int n = Math.min(s.length(), (w - 40) / 6), dx = x + 10;
            for (int i = 0; i < n; i++) Paint.circle(kit.ctx, dx + i * 6, cy, 4, Tokens.N900);
            if (kit.isFocused(id) && (kit.now % 1000 < 550 || Motion.level() == Motion.Level.OFF))
                Theme.fill(kit.ctx, dx + n * 6 - 1, Math.round(cy - 5), dx + n * 6, Math.round(cy + 5), Tokens.A400);
        }
        return s;
    }

    /** A field's label above it. */
    protected void label(String text, int x, int y) { kit.text(text, x, y, Tokens.N800, Role.LABEL); reach(y + 11); }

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
        return kit.mouseScrolled(x / vs, y / vs, v) || super.mouseScrolled(x / vs, y / vs, h, v);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (key == InputConstants.KEY_ESCAPE) { onClose(); return true; }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            String f = kit.focused();
            boolean onButton = f != null && f.startsWith("act");
            if (!onButton) {
                Act p = primary();
                if (p != null) { p.run.run(); return true; }
            }
        }
        if (kit.keyPressed(key, input.modifiers())) return true;
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        return kit.charTyped(input.codepoint()) || super.charTyped(input);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
}
