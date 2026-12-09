package net.evadeclient.gui;

import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.util.FpsDoctor;
import net.evadeclient.util.FrameStats;
import net.evadeclient.util.Lang;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

/**
 * FPS Doctor's card: the frame rate against the monitor, then one row per finding (a Measured or Known badge, what
 * it is, why, and its Fix button), most costly first as {@link FpsDoctor#findings} orders them. Fix all applies every
 * fix at once. Check my mods closes the card and runs the measured check in the world; the card comes back with the
 * results. Every fix lands in Profiles > History, so it can be undone there.
 */
public final class FpsDoctorScreen extends EvadeDialog {
    private static final int ROW_H = 46, MAX_ROWS = 6;

    public FpsDoctorScreen(Screen parent) { super("FPS Doctor", parent); }

    @Override protected int prefWidth() { return 520; }
    @Override protected int prefHeight() { return 420; }
    @Override protected String titleIcon() { return "hub:gauge"; }

    @Override
    protected void init() {
        frame();
        action("Check my mods", Button.Variant.GHOST, () -> {
            onClose();
            if (minecraft != null) minecraft.setScreen(null);
            String why = FpsDoctor.start();
            if (why != null) Notifications.push("FPS Doctor", why, false);
        }).icon("hub:stopwatch").left();
        action("Close", Button.Variant.SECONDARY, this::onClose);
        action("Fix all", Button.Variant.PRIMARY, () -> {
            int n = 0;
            for (FpsDoctor.Finding f : FpsDoctor.findings()) if (f.fix() != null) { FpsDoctor.fix(f); n++; }
            Notifications.push("FPS Doctor", n == 0 ? "Nothing to fix here" : Lang.fmt("Fixed {0}. Profiles > History can undo any of them.", n), true);
        });
    }

    @Override
    protected void renderBody(GuiGraphics ctx, int mx, int my) {
        int x = bx, y = by - 4;
        float[] s = FrameStats.summary((int) FrameStats.framesWithin(10_000)[0]);
        int hz = FrameStats.refreshRate();
        String now = FrameStats.count() == 0 ? "No frames recorded yet"
                : Lang.fmt("{0} FPS, 1% low {1}, on a {2} Hz monitor (last 10 s)", Math.round(s[0]), Math.round(s[1]), hz);
        kit.text(now, x, y, Tokens.N800, Role.SMALL);
        y += 16;
        List<FpsDoctor.Finding> list = FpsDoctor.findings();
        if (list.isEmpty()) {
            Paint.rect(ctx, x, y, x + bw, y + ROW_H, Tokens.R_MD, Tokens.N150);
            kit.textCentredY("Nothing to fix.", x + 12, y + ROW_H / 2f - 6.5f, Tokens.N950, Role.STRONG);
            kit.textCentredY(FpsDoctor.checkedAt() == 0 ? "Check my mods measures your visual mods one by one (in a world)."
                    : "Your settings and mods aren't costing you frames.", x + 12, y + ROW_H / 2f + 6.5f, Tokens.N700, Role.SMALL);
            reach(y + ROW_H);
            return;
        }
        for (int i = 0; i < list.size() && i < MAX_ROWS; i++) {
            row(ctx, list.get(i), x, y);
            y += ROW_H + 6;
        }
        if (list.size() > MAX_ROWS) {
            kit.text(Lang.fmt("And {0} more: Fix all covers them too.", list.size() - MAX_ROWS), x, y, Tokens.N700, Role.SMALL);
            y += 14;
        }
        kit.text("Measured: timed on this PC. Known: settings that usually cost frames.", x, y + 2, Tokens.N700, Role.SMALL);
        reach(y + 14);
    }

    private void row(GuiGraphics ctx, FpsDoctor.Finding f, int x, int y) {
        Paint.rect(ctx, x, y, x + bw, y + ROW_H, Tokens.R_MD, Tokens.N150);
        int right = x + bw - 10;
        if (f.fix() != null) {
            int w = Button.width(kit, f.fixLabel(), Button.Size.SM, null, false);
            Button.draw(kit, "doc:" + f.id(), right - w, y + (ROW_H - 20) / 2, w, Button.Size.SM, Button.Variant.SECONDARY, f.fixLabel(), null, true, () -> {
                FpsDoctor.fix(f);
                Notifications.push("FPS Doctor", Lang.fmt("{0}. Profiles > History can undo it.", Lang.tr(f.fixLabel())), true);
            });
            right -= w + 10;
        }
        String badge = f.measured() ? "MEASURED" : "KNOWN";
        int bwid = Badge.width(kit, badge);
        Badge.draw(kit, x + 10, y + 8, badge, f.measured() ? Badge.Tone.ACCENT : Badge.Tone.NEUTRAL);
        int tx = x + 10 + bwid + 8;
        kit.textCentredY(kit.ellipsize(Lang.tr(f.title()), Role.STRONG, right - tx), tx, y + 15, Tokens.N950, Role.STRONG);
        List<String> lines = kit.wrap(Lang.tr(f.detail()), Role.SMALL, right - x - 10, 2);
        for (int i = 0; i < lines.size(); i++) kit.text(lines.get(i), x + 10, y + 24 + i * 11, Tokens.N700, Role.SMALL);
    }
}
