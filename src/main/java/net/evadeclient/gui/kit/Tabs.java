package net.evadeclient.gui.kit;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.gui.Motion;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;

import java.util.List;
import java.util.function.Consumer;

/**
 * Text tabs (spec 6.7): STRONG labels (n700, selected n950) over a 2 device px accent underline shaped as the Evade
 * 12-degree parallelogram, gliding to the selected tab on a smooth spring, with a hairline under the whole row.
 * When the tabs are wider than {@code maxW} the row scrolls horizontally (it never wraps): it keeps a chevron at each
 * end that steps to the previous / next tab, and only scrolls to whole tabs, so no tab is ever shown cut off.
 */
public final class Tabs {
    private Tabs() {}

    public static final int H = 26, GAP = 18;

    /** Width of the scroll chevrons at each end of an overflowing row. */
    private static final int CHEVRON_W = 14;

    /** Draws the tab row at (x, y), clipped to {@code maxW}; returns the row's full width. */
    public static int draw(Kit k, String id, int x, int y, int maxW, List<String> tabs, String selected, Consumer<String> onPick) {
        int n = tabs.size();
        int[] starts = new int[n], widths = new int[n];
        int total = 0;
        for (int i = 0; i < n; i++) {
            widths[i] = k.width(tabs.get(i), Role.STRONG);
            starts[i] = total;
            total += widths[i] + GAP;
        }
        total = Math.max(0, total - GAP);
        boolean none = selected == null; // nothing open in this row: no underline, every tab quiet
        int sel = none ? 0 : Math.max(0, tabs.indexOf(selected));
        // An overflowing row keeps a chevron at each end and only ever scrolls to a whole tab's start, so it never
        // shows a cut-off stub of a tab at the left edge; it scrolls just far enough to show the selected tab.
        boolean overflow = total > maxW && n > 0;
        int vx = overflow ? x + CHEVRON_W : x, vw = overflow ? maxW - 2 * CHEVRON_W : maxW;
        int target = 0;
        if (overflow) {
            int prev = Math.round(k.mem(id + "#st", 0f));
            target = Math.min(prev, starts[sel]);
            for (int i = 0; i < n && starts[sel] + widths[sel] - target > vw; i++) target = Math.max(target, starts[i]);
            target = Math.min(target, starts[sel]);
            k.remember(id + "#st", (float) target);
        }
        float scroll = k.anim(id + "#s", target, Motion.SMOOTH);
        int st = k.state(id, x, y, x + Math.min(maxW, total), y + H, true);
        k.ctx.enableScissor(vx, y - 2, vx + vw, y + H + 2);
        try {
            for (int i = 0; i < n; i++) {
                String t = tabs.get(i);
                int tx = Math.round(vx - scroll + starts[i]);
                String tid = id + "#" + i;
                int col = i == sel && !none ? Tokens.N950 : k.hovered(tid) ? Tokens.N900 : Tokens.N700;
                k.textCentredY(t, tx, y + (H - 4) / 2f, col, Role.STRONG);
                int hx1 = Math.max(vx, tx - GAP / 2), hx2 = Math.min(vx + vw, tx + widths[i] + GAP / 2);
                if (hx2 > hx1) k.hit(tid, hx1, y, hx2, y + H, (b, mx, my) -> { if (b == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) onPick.accept(t); }, false);
            }
            float uw = k.anim(id + "#w", widths[sel], Motion.SMOOTH), ux, umx = 0;
            if (net.evadeclient.render.ui.Glass.morph()) { // a liquid underline: it stretches while it glides
                ux = k.anim(id + "#xl", vx - scroll + starts[sel], Motion.SNAPPY);
                umx = k.anim(id + "#xt", vx - scroll + starts[sel], Toggle.TRAIL) - ux;
            } else {
                ux = k.anim(id + "#x", vx - scroll + starts[sel], Motion.SMOOTH);
            }
            float th = 2f / Theme.deviceScale(k.ctx);
            Paint.fadeLine(k.ctx, vx, y + H - 1, vx + Math.min(vw, total), Theme.alpha(Tokens.LINE, 0.08f));
            // A thin bar can't bridge by smooth union, so the liquid underline stretches over both positions instead.
            float on = k.anim(id + "#on", none ? 0f : 1f);
            if (on > 0.01f) Paint.slant(k.ctx, Math.min(ux, ux + umx), y + H - 1 - th, Math.max(ux, ux + umx) + uw, y + H - 1 + th * 0.5f, Theme.alpha(Tokens.N950, on));
        } finally {
            k.ctx.disableScissor();
        }
        if (overflow) { // chevrons: dim at the ends of the row, otherwise they step to the previous / next tab
            boolean canL = sel > 0, canR = sel < n - 1;
            Button.icon(k, id + "#l", x, y + (H - 4) / 2 - 7, CHEVRON_W, "chevron_l", null, canL,
                    () -> onPick.accept(tabs.get(Math.max(0, sel - 1))));
            Button.icon(k, id + "#r", x + maxW - CHEVRON_W, y + (H - 4) / 2 - 7, CHEVRON_W, "chevron_r", null, canR,
                    () -> onPick.accept(tabs.get(Math.min(n - 1, sel + 1))));
        }
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x - 4, y, x + Math.min(maxW, total) + 4, y + H, Tokens.R_SM, Tokens.FOCUS_RING);
        k.hit(id, x, y, x, y, () -> {});
        k.onKey(id, (key, mods) -> {
            if (key == InputConstants.KEY_LEFT) { onPick.accept(tabs.get(Math.max(0, sel - 1))); return true; }
            if (key == InputConstants.KEY_RIGHT) { onPick.accept(tabs.get(Math.min(n - 1, sel + 1))); return true; }
            return false;
        });
        return total;
    }
}
