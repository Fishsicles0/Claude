package net.evadeclient.gui.kit;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;

/**
 * The search field (spec 6.10), also the kit's single-line text input: 24 tall, sunken, r5, a search icon and an
 * n600 placeholder, n950 text and a blinking caret. Focused: a 1 device px accent border with a soft glow. A clear
 * "×" appears when there is text; an optional key-chip hint ("Ctrl F") sits right-aligned inside the field. Keep it at
 * most 360 wide in toolbars. Keys: left / right / home / end, backspace / delete (Ctrl: a word), Ctrl+A selects all
 * (Backspace clears it, typing replaces it), Ctrl+V pastes, Escape unfocuses.
 */
public final class SearchField {
    private SearchField() {}

    public static final int H = Tokens.H_MD, MAX_W = 360;

    /** Draws the field and returns its current text. {@code icon}: false for a plain text input. */
    public static String draw(Kit k, String id, int x, int y, int w, String placeholder, String hint, boolean icon) {
        Kit.TextState t = k.text(id);
        boolean focus = k.isFocused(id);
        int st = k.state(id, x, y, x + w, y + H, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        float foc = k.anim(id + "#f", focus ? 1f : 0f);
        Paint.surface(k.ctx, x, y, x + w, y + H, Tokens.R_SM, Tokens.SUNKEN.withFill(Theme.lerpColor(Tokens.N150, Tokens.N200, 0.5f * hov)), 0, Float.NaN);
        boolean invalid = k.mem(id + "#invalid", Boolean.FALSE);
        if (invalid) {
            // Validation error: a solid danger border (and the warning glyph at the right), never the focus look.
            Paint.ring(k.ctx, x, y, x + w, y + H, Tokens.R_SM, Tokens.DANGER, 1.5f);
        } else if (foc > 0.01f) {
            // Typing focus: a neutral light ring (no accent glow: typing isn't a selection).
            float f = Theme.fade;
            Theme.fade = f * foc;
            try { Paint.inputFocus(k, x, y, x + w, y + H, Tokens.R_SM); } finally { Theme.fade = f; }
        }
        float cy = y + H / 2f;
        int tx = x + 8;
        if (icon) {
            Icons.draw(k.ctx, "search", x + 7, Math.round(cy - 6), 12, Tokens.N600);
            tx = x + 25;
        }
        int right = x + w - 6, clearAt = -1;
        String s = t.text.toString();
        if (!focus) t.all = false;
        if (!s.isEmpty()) {
            String cid = id + "#clear";
            boolean hot = k.hovered(cid);
            Icons.draw(k.ctx, "close", right - 12, Math.round(cy - 5), 10, hot ? Tokens.N950 : Tokens.N700);
            clearAt = right;
            right -= 18;
        } else if (hint != null && !focus) {
            int hw = k.width(hint, Role.TINY) + 10;
            Paint.rect(k.ctx, right - hw, cy - 7, right, cy + 7, Tokens.R_XS, Tokens.N250);
            k.textCentredY(hint, right - hw + 5, cy, Tokens.N700, Role.TINY);
            right -= hw + 4;
        }
        int maxText = right - tx;
        k.ctx.enableScissor(tx - 2, y, right, y + H);
        try {
            if (s.isEmpty()) {
                k.textCentredY(k.ellipsize(placeholder, Role.BODY, maxText), tx, cy, Tokens.N600, Role.BODY);
            } else {
                // Scroll so the caret stays visible.
                int caretPx = k.width(s.substring(0, Math.min(t.caret, s.length())), Role.BODY);
                int off = Math.max(0, caretPx - maxText + 2);
                if (t.all && focus) // the selection: an accent wash behind all of the text
                    Paint.rect(k.ctx, tx - off - 1, cy - 7, tx - off + k.width(s, Role.BODY) + 1, cy + 7, Tokens.R_XS, Theme.alpha(Tokens.A500, 0.45f));
                k.textCentredY(s, tx - off, cy, Tokens.N950, Role.BODY);
                if (focus && ((k.now - t.lastEdit) % 1000 < 550 || net.evadeclient.gui.Motion.level() == net.evadeclient.gui.Motion.Level.OFF))
                    Theme.fill(k.ctx, tx - off + caretPx, Math.round(cy - 5), tx - off + caretPx + 1, Math.round(cy + 5), Tokens.N950);
            }
            // The empty field's caret sits just before the placeholder, never on its first letter.
            if (s.isEmpty() && focus && (k.now - t.lastEdit) % 1000 < 550)
                Theme.fill(k.ctx, tx - 2, Math.round(cy - 5), tx - 1, Math.round(cy + 5), Tokens.N950);
        } finally {
            k.ctx.disableScissor();
        }
        if (invalid) Icons.draw(k.ctx, "warn", x + w - 16, Math.round(cy - 5), 10, Tokens.DANGER);
        if ((st & Kit.FOCUSED) != 0 && foc <= 0.01f && !invalid) Paint.focusRing(k, x, y, x + w, y + H, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + H, (b, mx, my) -> {
            k.focus(id, false);
            // Click to place the caret.
            String cur = t.text.toString();
            int px = (int) mx - (icon ? x + 25 : x + 8), best = cur.length();
            for (int i = 0; i <= cur.length(); i++) if (k.width(cur.substring(0, i), Role.BODY) >= px) { best = i; break; }
            t.caret = best;
            t.all = false;
            t.lastEdit = k.now;
        }, true);
        // The clear button is hit-tested after (above) the field: it used to sit under the field's own hit area, so a
        // click on the x only placed the caret.
        if (clearAt >= 0) {
            int ca = clearAt;
            k.hit(id + "#clear", ca - 15, y + 3, ca + 1, y + H - 3, (b, mx, my) -> { t.text.setLength(0); t.caret = 0; t.all = false; k.focus(id, false); }, false);
        }
        k.onKey(id, (key, mods) -> edit(k, id, t, key, mods));
        return s;
    }

    /**
     * The field's own editing keys, for a component that wraps the field with keys of its own (register yours with
     * {@link Kit#onKey} after {@link #draw}, and pass the rest here).
     */
    public static boolean editKey(Kit k, String id, int key, int mods) { return edit(k, id, k.text(id), key, mods); }

    private static boolean edit(Kit k, String id, Kit.TextState t, int key, int mods) {
        boolean ctrl = net.evadeclient.util.Keys.ctrl(mods);
        int n = t.text.length();
        t.caret = Math.max(0, Math.min(n, t.caret));
        t.lastEdit = k.now;
        if (t.all) {
            switch (key) {
                case InputConstants.KEY_BACKSPACE, InputConstants.KEY_DELETE -> {
                    t.text.setLength(0); t.caret = 0; t.all = false; return true;
                }
                case InputConstants.KEY_LEFT, InputConstants.KEY_HOME -> { t.all = false; t.caret = 0; return true; }
                case InputConstants.KEY_RIGHT, InputConstants.KEY_END -> { t.all = false; t.caret = n; return true; }
                default -> { }
            }
        }
        switch (key) {
            case InputConstants.KEY_LEFT -> t.caret = ctrl ? wordStart(t.text, t.caret) : Math.max(0, t.caret - 1);
            case InputConstants.KEY_RIGHT -> t.caret = ctrl ? wordEnd(t.text, t.caret) : Math.min(n, t.caret + 1);
            case InputConstants.KEY_HOME -> t.caret = 0;
            case InputConstants.KEY_END -> t.caret = n;
            case InputConstants.KEY_BACKSPACE -> {
                int from = ctrl ? wordStart(t.text, t.caret) : Math.max(0, t.caret - 1);
                t.text.delete(from, t.caret);
                t.caret = from;
            }
            case InputConstants.KEY_DELETE -> {
                int to = ctrl ? wordEnd(t.text, t.caret) : Math.min(n, t.caret + 1);
                t.text.delete(t.caret, to);
            }
            case InputConstants.KEY_ESCAPE -> {
                if (t.text.isEmpty()) return false;
                t.text.setLength(0);
                t.caret = 0;
                t.all = false;
            }
            case InputConstants.KEY_A -> {
                if (!ctrl) return false;
                t.caret = n;
                t.all = n > 0; // selects everything: Backspace clears it, typing replaces it
            }
            case InputConstants.KEY_V -> {
                if (!ctrl) return false;
                String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
                if (clip != null) {
                    if (t.all) { t.text.setLength(0); t.caret = 0; t.all = false; }
                    clip = clip.replaceAll("[\\r\\n\\t]", " ");
                    t.text.insert(t.caret, clip);
                    t.caret += clip.length();
                }
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_TAB -> { return false; }
            default -> { return net.evadeclient.util.Keys.isPrintable(key) && !ctrl; } // printable keys arrive as charTyped
        }
        return true;
    }

    private static int wordStart(CharSequence s, int i) {
        while (i > 0 && s.charAt(i - 1) == ' ') i--;
        while (i > 0 && s.charAt(i - 1) != ' ') i--;
        return i;
    }

    private static int wordEnd(CharSequence s, int i) {
        int n = s.length();
        while (i < n && s.charAt(i) == ' ') i++;
        while (i < n && s.charAt(i) != ' ') i++;
        return i;
    }

    /** Mark field {@code id} as failing validation (a danger border and a warning glyph) or clear it. */
    public static void invalid(Kit k, String id, boolean on) { k.remember(id + "#invalid", on); }

    /** The current text of field {@code id}. */
    public static String text(Kit k, String id) { return k.text(id).text.toString(); }

    /** Replace the text of field {@code id} (caret to the end). */
    public static void set(Kit k, String id, String s) {
        Kit.TextState t = k.text(id);
        t.text.setLength(0);
        t.text.append(s == null ? "" : s);
        t.caret = t.text.length();
        t.all = false;
    }
}
