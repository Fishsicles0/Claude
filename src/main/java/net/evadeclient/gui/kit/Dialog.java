package net.evadeclient.gui.kit;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.gui.Motion;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;

import java.util.List;

/**
 * The modal dialog (spec 6.13): e5, r12, at most 440 wide, 20 padding: a HEADLINE, the BODY n800 text and the actions
 * right-aligned (Secondary then Primary, or Ghost then Danger for destructive ones), over an n0 60% scrim that swallows
 * clicks. It opens with a fade and a 0.97 → 1 scale (a crossfade only under Reduced motion). Escape runs the first
 * (cancel) action, Enter the last (confirm). Draw it last in the frame, after the content it covers; the screen can
 * read {@link #pushBack} to scale and dim its own content behind it.
 */
public final class Dialog {
    private Dialog() {}

    /** One action button. */
    public record Action(String label, Button.Variant variant, Runnable run) {}

    public static final int MAX_W = 440, PAD = Tokens.S7;

    /** How far the content behind an open dialog is pushed back (0..1): scale it to {@code 1 - 0.015 x} and dim it. */
    public static float pushBack(Kit k, String id, boolean open) {
        return k.anim(id + "#push", open ? 1f : 0f, Motion.SMOOTH);
    }

    /** Draws the dialog centred on the screen. {@code openedAt}: when it opened (ms), for the entrance. */
    public static void draw(Kit k, String id, String title, String body, List<Action> actions, long openedAt) {
        int sw = k.screenW(), sh = k.screenH();
        float t = Motion.clamp01((k.now - openedAt) / (float) Math.max(1, Motion.duration(Motion.DUR_SLOW)));
        if (Motion.level() == Motion.Level.OFF) t = 1f;
        float e = Motion.standard(t);
        k.modal(); // above every popover: the page's dropdowns and tooltips close
        k.barrier(id + "#scrim", 0, 0, sw, sh, null);
        Theme.fill(k.ctx, 0, 0, sw, sh, Theme.alpha(Tokens.N0, 0.6f * e));
        int w = Math.min(MAX_W, sw - 32);
        List<String> lines = k.wrap(body, Role.BODY, w - 2 * PAD, 8);
        int h = PAD + 24 + 12 + lines.size() * 14 + 16 + Button.Size.MD.h + PAD;
        int x = (sw - w) / 2, y = (sh - h) / 2;
        float f = Theme.fade;
        Theme.fade = f * e;
        var m = k.ctx.pose();
        m.pushMatrix();
        try {
            if (Motion.decorative()) {
                float sc = 0.97f + 0.03f * e;
                m.translate(sw / 2f, sh / 2f);
                m.scale(sc, sc);
                m.translate(-sw / 2f, -sh / 2f + Theme.snap(k.ctx, (1 - e) * 10));
            }
            // Evade Glass shell (SHEET: it refracts the page and the scrim under it); Off is the solid e5.
            Paint.glass(k, x, y, x + w, y + h, Tokens.R_LG, GlassStyle.SHEET, 0);
            // The one dialog dialect (CRITIQUE3): an icon tile before the title (a warning for destructive dialogs, a
            // question mark otherwise) and a close × that runs the cancel action.
            boolean danger = !actions.isEmpty() && actions.getLast().variant() == Button.Variant.DANGER;
            float tcy = y + PAD + 8;
            int tx = x + PAD;
            Paint.surface(k.ctx, tx, tcy - 16, tx + 32, tcy + 16, Tokens.R_SM, Tokens.E3.noAmbient(), 0, Float.NaN);
            net.evadeclient.util.Icons.draw(k.ctx, danger ? "warn" : "info", tx + 8, Math.round(tcy - 8), 16, danger ? Tokens.DANGER : Tokens.N900);
            tx += 32 + Tokens.S5;
            int closeX = x + w - PAD + 4 - 24;
            if (!actions.isEmpty()) Button.icon(k, id + "#x", closeX, Math.round(tcy - 12), 24, "close", "Close (Esc)", true, actions.getFirst().run());
            k.textCentredY(k.ellipsize(title, Role.HEADLINE, closeX - 8 - tx), tx, tcy, Tokens.N950, Role.HEADLINE);
            int ty = y + PAD + 24 + 12;
            // No scrim plate behind the body (it read as a stray box): the glass text floor already keeps it legible.
            for (String l : lines) {
                k.text(l, x + PAD, ty, Tokens.N800, Role.BODY);
                ty += 14; // 1.5x the body size
            }
            int bx = x + w - PAD, by = y + h - PAD - Button.Size.MD.h;
            for (int i = actions.size() - 1; i >= 0; i--) {
                Action a = actions.get(i);
                int bw = Button.width(k, a.label(), Button.Size.MD, null, false);
                bx -= bw;
                // Every dialog action has button chrome: a Ghost (bare text) action is drawn as Secondary.
                Button.Variant v = a.variant() == Button.Variant.GHOST ? Button.Variant.SECONDARY : a.variant();
                Button.draw(k, id + "#a" + i, bx, by, bw, Button.Size.MD, v, a.label(), null, true, a.run());
                bx -= Tokens.S3;
            }
        } finally {
            m.popMatrix();
            Theme.fade = f;
        }
        // Escape cancels (first action), Enter confirms (last action). Focus stays inside the dialog: its buttons
        // are the only focusable hits above the scrim.
        k.onKey(id + "#scrim", (key, mods) -> false);
        if (!actions.isEmpty() && (k.focused() == null || !k.focused().startsWith(id + "#a")))
            k.focus(id + "#a" + (actions.size() - 1), false);
        for (int i = 0; i < actions.size(); i++) {
            final int idx = i;
            k.onKey(id + "#a" + i, (key, mods) -> {
                if (key == InputConstants.KEY_ESCAPE) { actions.getFirst().run().run(); return true; }
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) { actions.get(idx).run().run(); return true; }
                return false;
            });
        }
    }
}
