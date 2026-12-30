package net.evadeclient.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.util.ColorHistory;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

import java.awt.Color;
import java.util.List;
import java.util.Locale;

/**
 * Evade's colour picker (spec 6.16): an e4 popover 232 px wide for any {@link ColorSetting}. A 200 x 120
 * saturation / value area with an inner hairline and a ring handle that carries the colour, horizontal hue and alpha
 * strips with the same handles, a before | after chip (click "before" to undo), the hex value in tabular digits
 * (click to type), the Chroma switch and Theme button where the colour has them, the 12 theme swatches and your 8
 * recent colours (empty slots dashed). Everything is drawn through the SDF shapes with dithered gradients.
 *
 * <p>The host screen draws it last and hands it input first, in GUI coordinates. It scales itself down on a small
 * window. Changes apply live; clicking outside, Enter or Escape closes it and remembers the colour.
 */
public final class ColorPicker {
    private static final int PW = 304, PAD = 16, SV_W = PW - 2 * PAD, SV_H = 136, STRIP = 10, SW = 16;
    private static final int TOP = 40, HUE_Y = TOP + SV_H + 12;
    /** The bottom row: [before | after 56 x 32][12][# hex, up to 120][16][Chroma][8][switch]. */
    private static final int CHIP_W = 56, ROW_H = 32, HEX_MAX = 120, TOGGLE_W = 28;
    private int hexW = HEX_MAX;

    /** The palette in display order: the brand red first, then the other colours by hue, then the neutrals light to dark. */
    private static final int[] ORDER = order(ColorSetting.PALETTE);

    private static int[] order(int[] pal) {
        java.util.List<Integer> chroma = new java.util.ArrayList<>(), grey = new java.util.ArrayList<>();
        Integer brand = null;
        for (int c : pal) {
            float[] h = Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
            if (brand == null && c == pal[0]) { brand = c; continue; }
            if (h[1] < 0.15f) grey.add(c); else chroma.add(c);
        }
        chroma.sort(java.util.Comparator.comparingDouble(c -> {
            float[] h = Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
            return (h[0] + 0.97f) % 1f; // reds that wrap past 1 stay with the reds
        }));
        grey.sort(java.util.Comparator.comparingDouble(c -> -Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null)[2]));
        int[] out = new int[pal.length];
        int i = 0;
        if (brand != null) out[i++] = brand;
        for (int c : chroma) out[i++] = c;
        for (int c : grey) out[i++] = c;
        return out;
    }

    /** UK spelling on screen ("Text Color" shows as "Text colour", "Armor Glint" as "Armour glint"), whatever the setting's id says. */
    public static String display(String name) {
        return name == null ? "" : name.replace("Color", "Colour").replace("color", "colour")
                .replace("Armor", "Armour").replace("armor", "armour");
    }

    private enum Part { NONE, SV, HUE, ALPHA }

    private ColorSetting target;
    private int initial;
    private float hue, sat, val, alpha = 1f;
    private String hex = "";
    private boolean hexFocused;
    private Part dragging = Part.NONE;
    private int px, py;
    private float k = 1f;
    private double anchorX, anchorY;
    private long openedAt;

    public boolean isOpen() { return target != null; }

    public ColorSetting target() { return target; }

    /** Open for {@code setting}, next to (anchorX, anchorY) in GUI pixels. */
    public void open(ColorSetting setting, double anchorX, double anchorY) {
        this.target = setting;
        this.initial = setting.get();
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.dragging = Part.NONE;
        this.hexFocused = false;
        this.openedAt = System.currentTimeMillis();
        load(setting.get());
    }

    /** Close, keeping the colour as picked; a changed colour joins the recent colours and the config is saved. */
    public void close() {
        if (target == null) return;
        int now = target.get();
        if (now != initial) {
            if (now >>> 24 != 0) ColorHistory.add(now);
            if (EvadeClient.config != null) EvadeClient.config.save();
        }
        target = null;
        dragging = Part.NONE;
        hexFocused = false;
    }

    /** Close and put the colour back to what it was when the picker opened. */
    public void cancel() {
        if (target != null) target.set(initial);
        target = null;
        dragging = Part.NONE;
        hexFocused = false;
    }

    // ---- colour state ----------------------------------------------------------------------------

    private void load(int argb) {
        boolean themed = target.followsTheme() && argb >>> 24 == 0;
        int rgb = themed ? Theme.RED & 0xFFFFFF : argb & 0xFFFFFF;
        float[] hsb = Color.RGBtoHSB(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, null);
        if (hsb[1] > 0.001f && hsb[2] > 0.001f) hue = hsb[0];
        sat = hsb[1];
        val = hsb[2];
        alpha = themed || !target.hasAlpha() ? 1f : (argb >>> 24) / 255f;
        hex = hexOf(current());
    }

    int current() {
        int rgb = Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF;
        int a = target != null && !target.hasAlpha() ? 255 : Math.round(alpha * 255);
        if (target != null && target.followsTheme()) a = Math.max(1, a);
        return a << 24 | rgb;
    }

    private void apply() {
        if (target == null) return;
        target.set(current());
        if (!hexFocused) hex = hexOf(target.get());
    }

    private static String hexOf(int argb) {
        return (argb >>> 24) == 0xFF ? String.format(Locale.ROOT, "%06X", argb & 0xFFFFFF) : String.format(Locale.ROOT, "%08X", argb);
    }

    /** {@code text} as a colour: RGB, RRGGBB or AARRGGBB (a # is optional). Null when it isn't one. */
    public static Integer parseHex(String text) {
        String h = text.strip();
        if (h.startsWith("#")) h = h.substring(1);
        if (h.length() == 3) h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
        if (h.length() != 6 && h.length() != 8) return null;
        try {
            long v = Long.parseLong(h, 16);
            return h.length() == 6 ? (int) (0xFF000000L | v) : (int) v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void set(int argb) {
        if (target == null) return;
        if (!target.hasAlpha()) argb |= 0xFF000000;
        target.set(argb);
        load(argb);
    }

    // ---- layout ----------------------------------------------------------------------------------

    private int alphaY() { return HUE_Y + STRIP + 10; }
    private int rowY() { return (target != null && target.hasAlpha() ? alphaY() + STRIP : HUE_Y + STRIP) + 14; }
    private int swatchY() { return rowY() + ROW_H + 30; }
    private int recentY() { return swatchY() + SW + 26; }
    private int height() { return ColorHistory.get().isEmpty() ? swatchY() + SW + PAD : recentY() + SW + PAD; }

    /** Handle travel inset: the 14 px ring handles stay inside the square and strips. */
    private static final int IN = 7;

    private static float hx(float t) { return PAD + IN + t * (SV_W - 2 * IN); }

    private static float sy(float t) { return TOP + IN + t * (SV_H - 2 * IN); }

    private float outScale = 1f;

    /** The host draws the picker scaled by {@code s} (design units): the test hooks report GUI px. */
    public void setScale(float s) { outScale = s > 0 ? s : 1f; }

    private static float swatchX(int i, int n) { return PAD + i * ((SV_W - SW) / (float) (n - 1)); }

    private void layout(int screenW, int screenH) {
        int ph = height();
        k = Math.min(1f, Math.min((screenW - 12) / (float) PW, (screenH - 12) / (float) ph));
        k = Math.max(0.4f, k);
        int w = Math.round(PW * k), h = Math.round(ph * k);
        // Anchored to the trigger (anchor = its left edge, vertical centre): 8 under it, right edges aligned; flipped
        // above when it would clip the bottom; beside it only when neither fits.
        int ax = (int) Math.round(anchorX), ay = (int) Math.round(anchorY);
        int x = ax + 26 - w, y;
        if (ay + 16 + h <= screenH - 6) y = ay + 16;
        else if (ay - 16 - h >= 6) y = ay - 16 - h;
        else { y = ay - h / 2; x = ax - w - 8 < 6 ? ax + 34 : ax - w - 8; }
        px = Math.max(6, Math.min(screenW - w - 6, x));
        py = Math.max(6, Math.min(screenH - h - 6, y));
    }

    private double lx(double mx) { return (mx - px) / k; }
    private double ly(double my) { return (my - py) / k; }

    private static boolean in(double x, double y, float x1, float y1, float x2, float y2) {
        return x >= x1 && x < x2 && y >= y1 && y < y2;
    }

    // ---- drawing ---------------------------------------------------------------------------------

    private static boolean smooth() {
        var cs = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
        return (cs == null || cs.smoothFont.get()) && !Theme.square;
    }

    private static void text(GuiGraphics ctx, String s, int x, float cy, int color, Role role) {
        UiFont.draw(ctx, Minecraft.getInstance().font, s, x, Math.round(UiFont.centredY(role, cy, smooth())), color, role, smooth());
    }

    private static int width(String s, Role role) {
        return UiFont.width(Minecraft.getInstance().font, s, role, smooth());
    }

    public void render(GuiGraphics ctx, int mouseX, int mouseY, int screenW, int screenH) {
        if (target == null) return;
        Tokens.refresh();
        layout(screenW, screenH);
        ctx.nextStratum();
        float a0 = Motion.standard((System.currentTimeMillis() - openedAt) / (float) Math.max(1, Motion.duration(Motion.DUR_QUICK)));
        if (Motion.level() == Motion.Level.OFF) a0 = 1f;
        // A soft dim behind the popover keeps the eye on it.
        Paint.rect(ctx, 0, 0, screenW, screenH, 0, Theme.alpha(Tokens.N0, 0.5f * a0)); // the e0 scrim, so the rows under it recede
        float a = Motion.standard(Motion.clamp01((System.currentTimeMillis() - openedAt) / (float) Math.max(1, Motion.duration(Motion.DUR_QUICK))));
        if (Motion.level() == Motion.Level.OFF) a = 1f;
        var m = ctx.pose();
        float base = Theme.fade;
        m.pushMatrix();
        try {
            Theme.fade = base * a;
            m.translate(px, py + (Motion.decorative() ? (1 - a) * -4 : 0));
            m.scale(k, k);
            draw(ctx, lx(mouseX), ly(mouseY));
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
    }

    private void draw(GuiGraphics ctx, double mx, double my) {
        int ph = height();
        // Opaque (CRITIQUE3: at e4 0.96 the controls under it ghosted through the header).
        Paint.surface(ctx, 0, 0, PW, ph, Tokens.R_MD, Tokens.E4.withFill(Tokens.N300), 0, Float.NaN);

        // Title and close.
        text(ctx, display(net.evadeclient.gui.menu.SettingsPage.sentence(target.getName())), PAD, 20, Tokens.N950, Role.STRONG);
        boolean hx = in(mx, my, PW - 32, 8, PW - 8, 32);
        if (hx) Paint.rect(ctx, PW - 32, 8, PW - 8, 32, Tokens.R_SM, Theme.alpha(Tokens.N350, 0.8f));
        Icons.draw(ctx, "close", PW - 26, 14, 12, hx ? Tokens.N950 : Tokens.N700);
        // "Theme" (follow the theme's colour) sits in the header, left of the close button.
        if (target.followsTheme()) {
            boolean on = target.get() >>> 24 == 0;
            int tw = width("Theme", Role.LABEL) + 14, tx2 = PW - 38;
            boolean ht = in(mx, my, tx2 - tw, 9, tx2, 31);
            Paint.surface(ctx, tx2 - tw, 9, tx2, 31, Tokens.R_SM, Tokens.E3.noAmbient().withFill(on ? Tokens.N350 : ht ? Tokens.N300 : Tokens.N250), 0, Float.NaN);
            text(ctx, "Theme", tx2 - tw + 7, 20, on ? Tokens.N950 : Tokens.N800, Role.LABEL);
        }

        // Saturation (left to right) and value (top to bottom).
        int pure = Color.HSBtoRGB(hue, 1f, 1f) | 0xFF000000;
        float x1 = PAD, y1 = TOP, x2 = PAD + SV_W, y2 = TOP + SV_H;
        if (Paint.gpu()) {
            UiShape.shape(x1, y1, x2, y2).radius(Tokens.R_SM).horizontal(0xFFFFFFFF, pure).draw(ctx);
            UiShape.shape(x1, y1, x2, y2).radius(Tokens.R_SM).vertical(0x00000000, 0xFF000000).draw(ctx);
            UiShape.shape(x1, y1, x2, y2).radius(Tokens.R_SM).border(Theme.alpha(0xFFFFFFFF, 0.08f), 1).shade(-0.4f).draw(ctx);
        } else {
            for (int i = 0; i < SV_W; i++) {
                int top = Color.HSBtoRGB(hue, i / (float) (SV_W - 1), 1f) | 0xFF000000;
                ctx.fillGradient(PAD + i, TOP, PAD + i + 1, TOP + SV_H, Theme.fa(top), Theme.fa(0xFF000000));
            }
        }
        handle(ctx, hx(sat), sy(1 - val), current() | 0xFF000000);

        // Hue strip: the six hue segments end to end, rounded at the ends.
        float seg = SV_W / 6f;
        for (int i = 0; i < 6; i++) {
            int c1 = Color.HSBtoRGB(i / 6f, 1f, 1f) | 0xFF000000, c2 = Color.HSBtoRGB((i + 1) / 6f, 1f, 1f) | 0xFF000000;
            float sx = PAD + i * seg;
            if (Paint.gpu()) {
                UiShape.shape(sx - (i > 0 ? 0.5f : 0), HUE_Y, sx + seg + (i < 5 ? 0.5f : 0), HUE_Y + STRIP)
                        .radii(i == 0 ? 5 : 0, i == 5 ? 5 : 0, i == 5 ? 5 : 0, i == 0 ? 5 : 0).horizontal(c1, c2).draw(ctx);
            } else {
                for (int j = 0; j < (int) seg; j++) Theme.fill(ctx, Math.round(sx) + j, HUE_Y, Math.round(sx) + j + 1, HUE_Y + STRIP,
                        Color.HSBtoRGB((i + j / seg) / 6f, 1f, 1f) | 0xFF000000);
            }
        }
        handle(ctx, hx(hue), HUE_Y + STRIP / 2f, pure);

        // Alpha strip over a checkerboard.
        if (target.hasAlpha()) {
            int ay = alphaY();
            checker(ctx, PAD + 5, ay, PAD + SV_W - 5, ay + STRIP);
            int rgb = current() & 0xFFFFFF;
            Paint.hgradient(ctx, PAD, ay, PAD + SV_W, ay + STRIP, STRIP / 2f, 0xFF000000 | rgb, rgb);
            Paint.ring(ctx, PAD, ay, PAD + SV_W, ay + STRIP, STRIP / 2f, Theme.alpha(0xFFFFFFFF, 0.08f), 1);
            handle(ctx, hx(alpha), ay + STRIP / 2f, current());
        }

        // Before | after (50/50, a 1 dpx divider), the hex value, then Chroma and its switch.
        int ry = rowY();
        float rc = ry + ROW_H / 2f;
        int before = target.followsTheme() && initial >>> 24 == 0 ? Theme.RED : initial;
        int after = target.followsTheme() && target.get() >>> 24 == 0 ? Theme.RED : target.get();
        int half = CHIP_W / 2;
        // The checkerboard only under a translucent colour (CRITIQUE5: its square corners showed round the swatch).
        if ((before >>> 24) != 0xFF || (after >>> 24) != 0xFF) checker(ctx, PAD, ry, PAD + CHIP_W, ry + ROW_H);
        boolean same = before == after;
        if (same) {
            // Unchanged: one swatch, no seam (CRITIQUE6: a divider between two equal halves read as a rendering flaw).
            Paint.rect(ctx, PAD, ry, PAD + CHIP_W, ry + ROW_H, Tokens.R_SM, after);
        } else if (Paint.gpu()) {
            UiShape.shape(PAD, ry, PAD + half, ry + ROW_H).radii(Tokens.R_SM, 0, 0, Tokens.R_SM).fill(before).draw(ctx);
            UiShape.shape(PAD + half, ry, PAD + CHIP_W, ry + ROW_H).radii(0, Tokens.R_SM, Tokens.R_SM, 0).fill(after).draw(ctx);
        } else {
            Theme.fill(ctx, PAD, ry, PAD + half, ry + ROW_H, before);
            Theme.fill(ctx, PAD + half, ry, PAD + CHIP_W, ry + ROW_H, after);
        }
        float dpx = 1f / Theme.deviceScale(ctx);
        if (!same) Paint.rect(ctx, PAD + half - dpx / 2, ry, PAD + half + dpx / 2, ry + ROW_H, 0, Theme.alpha(0xFFFFFFFF, 0.25f));
        Paint.ring(ctx, PAD, ry, PAD + CHIP_W, ry + ROW_H, Tokens.R_SM, Theme.alpha(0xFFFFFFFF, !same && in(mx, my, PAD, ry, PAD + half, ry + ROW_H) ? 0.4f : 0.12f), 1);

        BooleanSetting chroma = target.chromaSetting();
        int chromaW = chroma != null ? 16 + width("Chroma", Role.SMALL) + 8 + TOGGLE_W : 0;
        hexW = Math.min(HEX_MAX, SV_W - CHIP_W - 12 - chromaW);
        int hx1 = PAD + CHIP_W + 12;
        boolean hh = in(mx, my, hx1, ry, hx1 + hexW, ry + ROW_H);
        Paint.surface(ctx, hx1, ry, hx1 + hexW, ry + ROW_H, Tokens.R_SM, Tokens.SUNKEN.withFill(hh ? Tokens.N200 : Tokens.N150), 0, Float.NaN);
        if (hexFocused) Paint.ring(ctx, hx1, ry, hx1 + hexW, ry + ROW_H, Tokens.R_SM, Tokens.FOCUS_RING, 1);
        boolean caret = hexFocused && (System.currentTimeMillis() / 530) % 2 == 0;
        var tr = Minecraft.getInstance().font;
        int ty = Math.round(UiFont.centredY(Role.BODY, rc, smooth()));
        UiFont.draw(ctx, tr, "#", hx1 + 9, ty, Tokens.N600, Role.BODY, smooth());
        UiFont.drawTabular(ctx, tr, hex, hx1 + 9 + width("#", Role.BODY) + 2, ty, parseHex(hex) == null ? Tokens.WARN : Tokens.N950, Role.BODY, smooth());
        if (caret) {
            int cx = hx1 + 10 + width("#", Role.BODY) + 2 + UiFont.tabularWidth(tr, hex, Role.BODY, smooth());
            Theme.fill(ctx, cx, Math.round(rc - 6), cx + 1, Math.round(rc + 6), Tokens.N950);
        }

        if (chroma != null) {
            boolean on = chroma.get();
            int rx = PW - PAD;
            if (on) Paint.pill(ctx, rx - TOGGLE_W, rc - 8, rx, rc + 8, Tokens.A600);
            else Paint.surface(ctx, rx - TOGGLE_W, rc - 8, rx, rc + 8, 8, Tokens.SUNKEN, 0, Float.NaN);
            Paint.circle(ctx, on ? rx - 8 : rx - TOGGLE_W + 8, rc, 12, on ? 0xFFFFFFFF : Tokens.N800);
            int lw = width("Chroma", Role.SMALL);
            text(ctx, "Chroma", rx - TOGGLE_W - 8 - lw, rc, Tokens.N800, Role.SMALL);
        }

        // Theme swatches.
        int sy = swatchY();
        UiFont.caps(ctx, tr, "SWATCHES", PAD, sy - 13, Tokens.N600, Role.CAPS_SM, 1f, smooth());
        int[] pal = ORDER;
        for (int i = 0; i < pal.length; i++) swatch(ctx, swatchX(i, pal.length), sy, pal[i], mx, my);

        // Recent colours (once there are any): eight slots, the empty ones as small dashed squares.
        if (ColorHistory.get().isEmpty()) return;
        int ryy = recentY();
        UiFont.caps(ctx, tr, "RECENT", PAD, ryy - 13, Tokens.N600, Role.CAPS_SM, 1f, smooth());
        List<Integer> recent = ColorHistory.get();
        for (int i = 0; i < 8; i++) {
            float x = PAD + i * ((SV_W - SW) / 12f);
            if (i < recent.size()) swatch(ctx, x, ryy, recent.get(i), mx, my);
            else Paint.dashed(ctx, Math.round(x) + 3, ryy + 3, Math.round(x) + SW - 3, ryy + SW - 3, Theme.alpha(Tokens.N500, 0.7f));
        }
    }

    private void swatch(GuiGraphics ctx, float x, int y, int argb, double mx, double my) {
        boolean h = in(mx, my, x - 1, y - 1, x + SW + 1, y + SW + 1);
        float g = h ? 1f : 0f;
        if ((argb >>> 24) != 0xFF) checker(ctx, Math.round(x), y, Math.round(x) + SW, y + SW);
        Paint.rect(ctx, x - g, y - g, x + SW + g, y + SW + g, Tokens.R_XS, argb);
        Paint.ring(ctx, x - g, y - g, x + SW + g, y + SW + g, Tokens.R_XS, Theme.alpha(0xFFFFFFFF, 0.10f), 1);
        if (target.get() == argb) Paint.ring(ctx, x - 3, y - 3, x + SW + 3, y + SW + 3, Tokens.R_XS + 2, 0xFFFFFFFF, 2);
    }

    /** A 14 px ring handle centred on (x, y): 2 device px white over a 1 px dark outline, filled with {@code fill}. */
    private static void handle(GuiGraphics ctx, float x, float y, int fill) {
        float r = 7;
        if (Paint.gpu()) UiShape.shape(x - r, y - r, x + r, y + r).radius(r).fill(Theme.alpha(0xFF000000, 0.45f)).asShadow(1.2f, 0.8f, false).draw(ctx);
        Paint.circle(ctx, x, y, 2 * r, fill);
        Paint.ring(ctx, x - r, y - r, x + r, y + r, r, Theme.alpha(0xFF000000, 0.55f), 1);
        Paint.ring(ctx, x - r + 0.5f, y - r + 0.5f, x + r - 0.5f, y + r - 0.5f, r - 0.5f, 0xFFFFFFFF, 2);
    }

    private static void checker(GuiGraphics ctx, int x1, int y1, int x2, int y2) {
        int c = 4;
        for (int y = y1; y < y2; y += c)
            for (int x = x1; x < x2; x += c)
                Theme.fill(ctx, x, y, Math.min(x + c, x2), Math.min(y + c, y2), ((x - x1) / c + (y - y1) / c) % 2 == 0 ? 0xFF8A8D96 : 0xFF54575F);
    }

    // ---- input -----------------------------------------------------------------------------------

    /** A click anywhere while open: inside it edits, outside it closes (and is swallowed). */
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (target == null) return false;
        double mx = lx(mouseX), my = ly(mouseY);
        if (!in(mx, my, 0, 0, PW, height())) { close(); return true; }
        if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return true;
        if (in(mx, my, PW - 32, 8, PW - 8, 32)) { close(); return true; }
        hexFocused = false;
        if (in(mx, my, PAD - 4, TOP - 4, PAD + SV_W + 4, TOP + SV_H + 4)) { dragging = Part.SV; drag(mx, my); return true; }
        if (in(mx, my, PAD - 6, HUE_Y - 4, PAD + SV_W + 6, HUE_Y + STRIP + 4)) { dragging = Part.HUE; drag(mx, my); return true; }
        if (target.hasAlpha() && in(mx, my, PAD - 6, alphaY() - 4, PAD + SV_W + 6, alphaY() + STRIP + 4)) { dragging = Part.ALPHA; drag(mx, my); return true; }
        if (target.followsTheme()) {
            int tw = width("Theme", Role.LABEL) + 14, tx2 = PW - 38;
            if (in(mx, my, tx2 - tw, 9, tx2, 31)) { target.set(target.getDefault()); load(target.get()); return true; }
        }
        int ry = rowY();
        int hx1 = PAD + CHIP_W + 12;
        if (in(mx, my, hx1, ry, hx1 + hexW, ry + ROW_H)) { hexFocused = true; return true; }
        if (in(mx, my, PAD, ry, PAD + CHIP_W / 2, ry + ROW_H)) { set(initial); return true; } // the "before" half: undo
        BooleanSetting chroma = target.chromaSetting();
        if (chroma != null) {
            int lw = width("Chroma", Role.SMALL);
            if (in(mx, my, PW - PAD - TOGGLE_W - 8 - lw, ry, PW - PAD, ry + ROW_H)) { chroma.set(!chroma.get()); return true; }
        }
        int[] pal = ORDER;
        int sy = swatchY();
        for (int i = 0; i < pal.length; i++) {
            float x = swatchX(i, pal.length);
            if (in(mx, my, x - 1, sy - 1, x + SW + 1, sy + SW + 1)) {
                set(target.hasAlpha() && alpha < 1f ? (Math.round(alpha * 255) << 24) | (pal[i] & 0xFFFFFF) : pal[i]);
                return true;
            }
        }
        List<Integer> recent = ColorHistory.get();
        int ryy = recentY();
        for (int i = 0; i < Math.min(8, recent.size()); i++) {
            float x = PAD + i * ((SV_W - SW) / 12f);
            if (in(mx, my, x - 1, ryy - 1, x + SW + 1, ryy + SW + 1)) { set(recent.get(i)); return true; }
        }
        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY) {
        if (target == null) return false;
        if (dragging != Part.NONE) drag(lx(mouseX), ly(mouseY));
        return true;
    }

    public void mouseReleased() { dragging = Part.NONE; }

    private void drag(double mx, double my) {
        float fx = (float) Math.max(0, Math.min(1, (mx - PAD - IN) / (SV_W - 2 * IN)));
        switch (dragging) {
            case SV -> {
                sat = fx;
                val = 1f - (float) Math.max(0, Math.min(1, (my - TOP - IN) / (SV_H - 2 * IN)));
            }
            case HUE -> hue = Math.min(0.9999f, fx);
            case ALPHA -> alpha = fx;
            default -> { return; }
        }
        apply();
    }

    public boolean keyPressed(KeyEvent input) {
        if (target == null) return false;
        int key = input.key();
        if (hexFocused) {
            switch (key) {
                case InputConstants.KEY_ESCAPE -> { hexFocused = false; hex = hexOf(target.get()); }
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    Integer c = parseHex(hex);
                    if (c != null) set(c);
                    hexFocused = false;
                    hex = hexOf(target.get());
                }
                case InputConstants.KEY_BACKSPACE -> { if (!hex.isEmpty()) hex = hex.substring(0, hex.length() - 1); }
                default -> {
                    if (input.isPaste()) {
                        String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
                        Integer c = clip == null ? null : parseHex(clip);
                        if (c != null) { set(c); hex = hexOf(c); }
                    }
                }
            }
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) { close(); return true; }
        if (input.isCopy()) { Minecraft.getInstance().keyboardHandler.setClipboard("#" + hexOf(target.get())); return true; }
        if (input.isPaste()) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            Integer c = clip == null ? null : parseHex(clip);
            if (c != null) set(c);
            return true;
        }
        // Arrow keys nudge the colour: left / right the hue, up / down the brightness.
        float step = input.hasShiftDown() ? 0.05f : 0.01f;
        switch (key) {
            case InputConstants.KEY_LEFT -> { hue = (hue - step + 1f) % 1f; apply(); }
            case InputConstants.KEY_RIGHT -> { hue = (hue + step) % 1f; apply(); }
            case InputConstants.KEY_UP -> { val = Math.min(1f, val + step); apply(); }
            case InputConstants.KEY_DOWN -> { val = Math.max(0f, val - step); apply(); }
            default -> { }
        }
        return true;
    }

    public boolean charTyped(CharacterEvent input) {
        if (target == null) return false;
        if (!hexFocused) return true;
        String s = input.codepointAsString();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (Character.digit(ch, 16) >= 0 && hex.length() < 8) hex += Character.toUpperCase(ch);
        }
        if (hex.length() == 6 || hex.length() == 8) {
            Integer c = parseHex(hex);
            if (c != null && target != null) {
                int v = target.hasAlpha() ? c : c | 0xFF000000;
                target.set(v);
                String keep = hex;
                load(v);
                hex = keep;
            }
        }
        return true;
    }

    // ---- test hooks ------------------------------------------------------------------------------

    /** Test hook: put the controls at hue/saturation/value/alpha (0..1) and apply, as dragging would. */
    public void setHsvForTest(float h, float s, float v, float a) {
        hue = h; sat = s; val = v; alpha = a;
        apply();
    }

    /** Test hook: where (GUI pixels) a point of the saturation/value area is drawn after the last render. */
    public double[] svPointForTest(float s, float v) {
        return new double[]{(px + hx(s) * k) * outScale, (py + sy(1 - v) * k) * outScale};
    }
}
