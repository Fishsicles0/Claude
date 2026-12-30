package net.evadeclient.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.config.MenuState;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Progress;
import net.evadeclient.gui.kit.Surface;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Lang;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

import java.util.List;

/**
 * First-run setup, in three short steps that can all be skipped: pick a play style (switches on a fitting set of mods
 * and HUD widgets), pick or measure the FPS Mode for this PC, then a few tips about the menu. Shown once by
 * {@link FirstRun}; {@code .setup} opens it again.
 *
 * <p>Layout (spec 7.9): a stepper with a slanted progress fill in the header, a DISPLAY question and a BODY line,
 * large option cards, and one consistent footer (Skip · Back · Continue). Steps slide along a horizontal axis.
 */
public final class SetupWizardScreen extends EvadePanelScreen {
    private int step;
    private FirstRun.Style chosen;
    private String tuneStatus;
    /** When the step last changed and in which direction (+1 forward), for the slide. */
    private long stepAt;
    private int stepDir = 1;

    private static final String[] STEPS = {"Style", "Performance", "Tips"};

    /** Tips: icon, title, text ({0} is the menu key). */
    private static final String[][] TIPS = {
            {"mods", "Open the menu", "{0} opens Evade any time (change it in Performance & Settings). Ctrl+F jumps to search."},
            {"settings", "Toggle and tune", "Click a mod to switch it on; right-click or the gear opens its settings and keybind."},
            {"star", "Pin favourites", "Click the star next to a mod’s name to keep it at the top of the list."},
            {"info", "Stuck?", "Type .support in chat for help and our Discord. .help lists commands, .setup opens this again."},
            {"edit", "Move the HUD", "HUD Editor in the sidebar lets you drag every widget where you want it."},
            {"wardrobe", "Dress up", "Wardrobe in the sidebar has capes, hats, wings, pets and emotes. Your look shows on the title screen."},
    };

    /** The FPS Mode cards: name, what it does, gauge needle (0..1). */
    private static final String[][] MODES = {
            {"Max FPS", "Every trick for frame rate. Best for older laptops and busy servers.", "0.92"},
            {"Balanced", "Smooth and still good looking. The right start for most PCs.", "0.55"},
            {"Quality", "Keeps the eye candy. For a strong graphics card.", "0.18"},
    };

    /** The tips as shown now (icon, title, text). */
    public static String[][] tips() {
        String[][] out = new String[TIPS.length][];
        for (int i = 0; i < out.length; i++)
            out[i] = new String[]{TIPS[i][0], TIPS[i][1], TIPS[i][2].contains("{0}") ? Lang.fmt(TIPS[i][2], FirstRun.menuKey()) : TIPS[i][2]};
        return out;
    }

    public SetupWizardScreen(Screen parent) {
        super("Welcome to Evade", parent);
    }

    /** Test hooks. */
    public int stepForTest() { return step; }
    public void chooseForTest(String style) { chosen = FirstRun.style(style); }
    public void nextForTest() { next(); }

    @Override protected int prefWidth() { return 780; }
    @Override protected int prefHeight() { return 480; }
    @Override protected String subtitle() { return ""; }
    /** One headline: the window title becomes the eyebrow above the step's question. */
    @Override protected boolean showTitle() { return false; }
    /** The cards fill the stage, so the window keeps its size. */
    @Override protected boolean shrinkToContent() { return false; }

    @Override
    public void onClose() {
        MenuState.setSetupDone(true);
        super.onClose();
    }

    // ------------------------------------------------------------------ chrome: stepper and footer

    @Override
    protected void renderHeaderRight(GuiGraphics ctx, int right, int y, int mx, int my) {
        // ●━━━━○────○ with labels under: the fill glides to the current step and leans with the Evade slant.
        int avail = right - (wx + Surface.PAD + (parent != null ? 34 : 0)) - 24;
        if (avail < 220) {
            // Narrow: a compact chip instead of the full stepper.
            String t = "Step " + (step + 1) + " of " + STEPS.length + " · " + STEPS[step];
            int cw0 = width(t, Role.SMALL) + 16;
            Paint.pill(ctx, right - cw0, y + 3, right, y + 17, Tokens.N250);
            kit.textCentredY(t, right - cw0 + 8, y + 10, Tokens.N900, Role.SMALL);
            headerReach(right - cw0);
            return;
        }
        int w = Math.min(320, avail), x1 = right - w, cyy = y + 4;
        int seg = (w - 40) / (STEPS.length - 1);
        float prog = kit.anim("wiz#step", step, Motion.SMOOTH);
        int sx = x1 + 20;
        Paint.pill(ctx, sx, cyy - 1.5f, sx + seg * (STEPS.length - 1), cyy + 1.5f, Tokens.N250);
        float fx = sx + seg * Math.max(0, prog);
        if (fx > sx + 1) {
            // Neutral progress: the one red on this view is Continue.
            Paint.pill(ctx, sx, cyy - 1.5f, fx, cyy + 1.5f, Tokens.N800);
        }
        for (int i = 0; i < STEPS.length; i++) {
            float px = sx + seg * i;
            boolean done = i < step, cur = i == step;
            if (cur || done) {
                Paint.circle(ctx, px, cyy, cur ? 16 : 14, cur ? Tokens.N950 : Tokens.N700);
                if (cur) Paint.ring(ctx, px - 11, cyy - 11, px + 11, cyy + 11, 11, Theme.alpha(Tokens.N950, 0.25f), 1);
            } else {
                Paint.circle(ctx, px, cyy, 14, Tokens.N200);
                Paint.ring(ctx, px - 7, cyy - 7, px + 7, cyy + 7, 7, Tokens.N400, 1);
            }
            if (done) Icons.draw(ctx, "check", Math.round(px - 4), Math.round(cyy - 4), 8, Tokens.N50);
            else {
                String n = String.valueOf(i + 1);
                kit.textCentredY(n, Math.round(px - width(n, Role.TINY) / 2f), cyy, cur ? Tokens.N50 : Tokens.N700, Role.TINY);
            }
            String l = STEPS[i];
            kit.textCentredY(l, Math.round(px - width(l, Role.SMALL) / 2f), cyy + 16, cur ? Tokens.N950 : Tokens.N700, Role.SMALL);
        }
        headerReach(x1);
    }

    @Override protected int footerHeight() { return FOOT_H; }

    @Override
    protected void renderFooter(GuiGraphics ctx, int x1, int y, int x2, int mx, int my) {
        int by = y + (FOOT_H - Button.Size.LG.h) / 2;
        drawButton("skip", "Skip setup", null, x1 - 6, by, 0, Button.Size.LG, GHOST, true, b -> onClose());
        boolean keep = step == 0 && chosen == null;
        String nextLabel = step == STEPS.length - 1 ? "Finish" : keep ? "Keep current mods" : "Continue";
        int nw = Button.width(kit, nextLabel, Button.Size.LG, null, true) + 8;
        int nx = x2 - nw;
        Button.draw(kit, "next", nx, by, nw, Button.Size.LG, keep ? Button.Variant.SECONDARY : Button.Variant.PRIMARY, nextLabel, null, true, true, this::next);
        if (step > 0) {
            // No chevron on Back: one arrow in the footer, Continue's (CRITIQUE5: two chevron sizes).
            int bw = Button.width(kit, "Back", Button.Size.LG, null, false);
            drawButton("prev", "Back", null, nx - Tokens.S3 - bw, by, bw, Button.Size.LG, SECONDARY, true, b -> back());
        }
    }

    private void next() {
        if (step == 0 && chosen != null) FirstRun.apply(chosen);
        if (step >= STEPS.length - 1) { onClose(); return; }
        go(step + 1);
    }

    private void back() { if (step > 0) go(step - 1); }

    private void go(int s) {
        stepDir = s > step ? 1 : -1;
        step = s;
        stepAt = System.currentTimeMillis();
        scrollTarget = 0;
        restartEntrance();
    }

    // ------------------------------------------------------------------ content

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        changesBox = null;
        // Shared axis: the new step slides in from the side it comes from and fades up.
        float t = Motion.clamp01((System.currentTimeMillis() - stepAt) / (float) Math.max(1, Motion.duration(Motion.DUR_BASE)));
        float e = stepAt == 0 || Motion.level() == Motion.Level.OFF ? 1f : Motion.standard(t);
        float f = Theme.fade;
        Theme.fade = f * e;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            if (Motion.decorative() && e < 1f) m.translate(Theme.snap(ctx, (1 - e) * 24 * stepDir), 0);
            return switch (step) {
                case 0 -> renderStyles(ctx, top, mx, my);
                case 1 -> renderTune(ctx, top, mx, my);
                default -> renderTips(ctx, top);
            };
        } finally {
            m.popMatrix();
            Theme.fade = f;
        }
    }

    /** The DISPLAY question and its BODY line; returns the y below. */
    private int hero(String q, String line, int y) {
        // The eyebrow (window title and step), then one headline: DISPLAY on a tall window, HEADLINE on a short one.
        // The stepper (or its compact chip) already says which step this is (CRITIQUE6: the step was shown twice).
        String eyebrow = "Welcome to Evade";
        UiFont.caps(kit.ctx, font, eyebrow, cx, y, Tokens.N700, Role.CAPS, 0.9f, smooth);
        boolean big = wh * 0.052f >= 23;
        Role r = big ? Role.DISPLAY : Role.HEADLINE;
        kit.text(q, cx, y + 14, Tokens.N950, r);
        int ly = y + 14 + (big ? 36 : 24);
        kit.text(line, cx, ly, Tokens.N800, Role.BODY);
        return ly + 22;
    }

    private static String styleIcon(String name) {
        return switch (name) {
            case "PvP" -> "sword";
            case "Survival" -> "map";
            case "Hypixel" -> "server";
            case "Building" -> "layers";
            default -> "gauge";
        };
    }

    private int renderStyles(GuiGraphics ctx, int top, int mx, int my) {
        int y = hero("How do you play?", "Pick one to switch on a set of mods. You can change anything later.", top);
        int n = FirstRun.STYLES.size();
        boolean narrow = cw < 640 || compactLayout();
        int cols = narrow ? 3 : n, gap = 10;
        int rowsN = (n + cols - 1) / cols;
        int stage = (cy + ch) - y - 26; // down to the note line
        int cardW = (cw - gap * (cols - 1)) / cols;
        int cardH = Math.max(narrow ? 96 : 150, Math.min(240, (stage - gap * (rowsN - 1)) / rowsN));
        if (!narrow) {
            // Height = content (icon, name, the longest description) plus 24 above and below, the block centred in
            // the stage: a stage-filling card left 90-140 px empty under each description (CRITIQUE7).
            int most = 0;
            for (FirstRun.Style o : FirstRun.STYLES) most = Math.max(most, kit.wrap(o.blurb(), Role.SMALL, cardW - 24, 5).size());
            int content = 72 + 16 + 22 + most * 11 + 48;
            int fit = Math.max(150, Math.min(cardH, content));
            y += Math.max(0, (rowsN * (cardH - fit)) / 2);
            cardH = fit;
        }
        int i = 0;
        for (FirstRun.Style s : FirstRun.STYLES) {
            int x = cx + (i % cols) * (cardW + gap), cy0 = y + (i / cols) * (cardH + gap);
            float a = enter(i), fd = Theme.fade;
            Theme.fade = fd * a;
            int yy = cy0 + Math.round((1 - a) * 10);
            boolean sel = s == chosen;
            String id = "style:" + s.name();
            try {
                Surface.card(kit, id, x, yy, x + cardW, yy + cardH, false, () -> chosen = (chosen == s ? null : s));
                float lit = kit.anim(id + "#sel", sel ? 1f : 0f, Motion.SMOOTH);
                picked(x, yy, x + cardW, yy + cardH, lit);
                if (narrow) {
                    // Compact: a 40 icon circle beside the name, two lines of description.
                    float icx = x + 32, icy = yy + 30;
                    Paint.circle(ctx, icx, icy, 40, Theme.lerpColor(Tokens.N250, Tokens.N300, lit));
                    PanelGlyphs.draw(ctx, styleIcon(s.name()), icx - 9, icy - 9, 18, Tokens.N950);
                    kit.textCentredY(s.name(), x + 58, icy, Tokens.N950, Role.TITLE);
                    List<String> lines = kit.wrap(s.blurb(), Role.SMALL, cardW - 24, 2);
                    for (int l = 0; l < lines.size(); l++) kit.text(lines.get(l), x + 12, yy + 58 + l * 11, Tokens.N700, Role.SMALL);
                } else {
                    // A 32 icon in a 72 circle over the name and the description, the group centred in the card.
                    List<String> desc = kit.wrap(s.blurb(), Role.SMALL, cardW - 24, 5);
                    // Same top for every card (the tallest description sets it), so the names line up.
                    int most = 0;
                    for (FirstRun.Style o : FirstRun.STYLES) most = Math.max(most, kit.wrap(o.blurb(), Role.SMALL, cardW - 24, 5).size());
                    int group = 72 + 16 + 22 + most * 11;
                    int top0 = yy + Math.max(14, (cardH - group) / 2);
                    float icx = x + cardW / 2f, icy = top0 + 36;
                    Paint.circle(ctx, icx, icy, 72, Theme.lerpColor(Tokens.N250, Tokens.N300, lit));
                    Paint.ring(ctx, icx - 36, icy - 36, icx + 36, icy + 36, 36, Theme.alpha(0xFFFFFFFF, 0.06f + 0.06f * lit), 1);
                    PanelGlyphs.draw(ctx, styleIcon(s.name()), icx - 16, icy - 16, 32, Theme.lerpColor(Tokens.N800, Tokens.N950, lit));
                    int nameY = top0 + 72 + 16;
                    kit.text(s.name(), Math.round(x + (cardW - width(s.name(), Role.TITLE)) / 2f), nameY, Tokens.N950, Role.TITLE);
                    List<String> lines = desc;
                    for (int l = 0; l < lines.size(); l++)
                        kit.text(lines.get(l), Math.round(x + (cardW - width(lines.get(l), Role.SMALL)) / 2f), nameY + 22 + l * 11, Tokens.N700, Role.SMALL);
                }
                if (lit > 0.01f) checkBadge(x + cardW - 14, yy + 14, lit);
            } finally {
                Theme.fade = fd;
            }
            i++;
        }
        int rows = (n + cols - 1) / cols;
        y += rows * (cardH + gap) + 6;
        String note = chosen == null ? "Nothing picked: your mods stay as they are." : chosen.name() + " is switched on when you press Continue.";
        Icons.draw(ctx, chosen == null ? "info" : "check", cx, y - 1, 12, chosen == null ? Tokens.N600 : Tokens.OK);
        kit.text(note, cx + 18, y, Tokens.N700, Role.SMALL);
        return y - top + 20;
    }

    private int renderTune(GuiGraphics ctx, int top, int mx, int my) {
        Performance p = EvadeClient.modules.get(Performance.class);
        String mode = p == null ? "" : p.isEnabled() ? p.fpsMode.get() : "";
        int y = hero("How should it run?", "Pick an FPS mode, or let Evade measure this PC and pick for you.", top);
        String pick = FirstRun.lastPick();
        // Four equal columns with equal gaps: the three modes, then the tune panel.
        int gap = 10;
        int cardW = (cw - gap * 3) / 4, cardH = 134;
        for (int i = 0; i < MODES.length; i++) {
            String name = MODES[i][0];
            int x = cx + i * (cardW + gap);
            float a = enter(i), fd = Theme.fade;
            Theme.fade = fd * a;
            int yy = y + Math.round((1 - a) * 10);
            boolean sel = name.equals(mode);
            String id = "mode:" + name;
            try {
                Surface.card(kit, id, x, yy, x + cardW, yy + cardH, false, () -> pickMode(p, name));
                float lit = kit.anim(id + "#pick", sel ? 1f : 0f, Motion.SMOOTH);
                picked(x, yy, x + cardW, yy + cardH, lit);
                gauge(ctx, x + cardW / 2f, yy + 40, 26, Float.parseFloat(MODES[i][2]), sel);
                kit.text(name, x + 14, yy + 72, Tokens.N950, Role.TITLE);
                if (name.equals(pick)) Badge(x + 14 + width(name, Role.TITLE) + Tokens.S3, yy + 73);
                List<String> lines = kit.wrap(MODES[i][1], Role.SMALL, cardW - 28, 3);
                for (int l = 0; l < lines.size(); l++) kit.text(lines.get(l), x + 14, yy + 92 + l * 11, Tokens.N700, Role.SMALL);
                if (lit > 0.01f) checkBadge(x + cardW - 14, yy + 14, lit);
            } finally {
                Theme.fade = fd;
            }
        }
        // The tune panel: measure for 10 seconds and highlight the card it recommends.
        int tx = cx + 3 * (cardW + gap), tw = cx + cw - tx;
        Paint.surface(ctx, tx, y, tx + tw, y + cardH, Tokens.R_MD, Tokens.SUNKEN.withFill(Tokens.N150), 0, Float.NaN);
        boolean tuning = FirstRun.tuning();
        float rcx = tx + tw / 2f, rcy = y + 40;
        if (tuning) Progress.circle(kit, rcx, rcy, 20, Float.NaN);
        else {
            Paint.circle(ctx, rcx, rcy, 44, Tokens.N200);
            PanelGlyphs.draw(ctx, "gauge", rcx - 11, rcy - 11, 22, pick != null ? Tokens.N950 : Tokens.N800);
        }
        int bw = Button.width(kit, tuning ? "Measuring…" : "Tune for my PC", Button.Size.MD, null, false);
        drawButton("tune", tuning ? "Measuring…" : "Tune for my PC", null, Math.round(rcx - bw / 2f), y + 72, bw, Button.Size.MD, SECONDARY, !tuning, b -> {
            tuneStatus = FirstRun.startTune();
            // In a world, let the run see the game: close the setup.
            if (minecraft != null && minecraft.level != null && FirstRun.tuning()) onClose();
        });
        String status = tuneStatus != null ? tuneStatus : pick != null ? "Last tune picked " + pick + "." : MenuState.tunePending()
                ? "Waiting for your next world." : "10 seconds · nothing is sent anywhere";
        List<String> sl = kit.wrap(status, Role.SMALL, tw - 20, 3);
        for (int l = 0; l < sl.size(); l++)
            kit.text(sl.get(l), Math.round(rcx - width(sl.get(l), Role.SMALL) / 2f), y + 104 + l * 11, Tokens.N700, Role.SMALL);
        y += cardH + Tokens.S6;
        return y - top + renderChanges(ctx, y, mx, my, p);
    }

    /**
     * The picked look for a tall card (fades with {@code a}): the accent surface entering from the left and a short
     * lit edge with a soft glow (a full-height slant would lean out of a tall card).
     */
    private void picked(int x1, int y1, int x2, int y2, float a) {
        if (a < 0.01f) return;
        // A neutral lift with a white ring (CRITIQUE5: a red wash plus a red badge was two red marks); the red check
        // badge is the one red mark on the pick.
        Paint.rect(kit.ctx, x1, y1, x2, y2, Tokens.R_MD, Theme.alpha(Tokens.N300, 0.5f * a));
        Paint.ring(kit.ctx, x1, y1, x2, y2, Tokens.R_MD, Theme.alpha(0xFFFFFFFF, 0.22f * a), 1);
    }

    /** The 16 dp check badge in a picked card's top-right corner. */
    private void checkBadge(float bx, float by, float a) {
        float f = Theme.fade;
        Theme.fade = f * a;
        try {
            Paint.circle(kit.ctx, bx, by, 16, Tokens.A600);
            Icons.draw(kit.ctx, "check", Math.round(bx - 5), Math.round(by - 5), 10, Tokens.ON_ACCENT);
        } finally {
            Theme.fade = f;
        }
    }

    private void Badge(int x, int y) {
        net.evadeclient.gui.kit.Badge.draw(kit, x, y, "Recommended", net.evadeclient.gui.kit.Badge.Tone.OK);
    }

    private void pickMode(Performance p, String name) {
        if (p == null) return;
        if (!p.isEnabled()) p.setEnabled(true);
        p.fpsMode.set(name);
        if (EvadeClient.config != null) EvadeClient.config.save();
    }

    /** A small speedometer: a track arc, the filled part to the needle and the needle (0 = left, 1 = right). */
    private void gauge(GuiGraphics ctx, float gx, float gy, float r, float v, boolean on) {
        if (!Paint.gpu()) { Icons.draw(ctx, "controls", Math.round(gx - 10), Math.round(gy - 10), 20, on ? Tokens.A400 : Tokens.N700); return; }
        float th = 3;
        UiShape.arc(ctx, gx, gy, r, th, 240, 240, Tokens.N250);
        UiShape.arc(ctx, gx, gy, r, th, 240, 240 * v, on ? Tokens.N950 : Tokens.N600);
        double ang = Math.toRadians(240 + 240 * v - 90);
        float nx = gx + (float) Math.cos(ang) * (r - 7), ny = gy + (float) Math.sin(ang) * (r - 7);
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(gx, gy);
            m.rotate((float) Math.atan2(ny - gy, nx - gx));
            float len = (float) Math.hypot(nx - gx, ny - gy);
            Paint.rect(ctx, 0, -1, len, 1, 1, on ? Tokens.N950 : Tokens.N800);
        } finally {
            m.popMatrix();
        }
        Paint.circle(ctx, gx, gy, 6, on ? Tokens.N950 : Tokens.N600);
        for (int k = 0; k <= 4; k++) { // ticks
            double ta = Math.toRadians(240 + 60 * k - 90);
            Paint.circle(ctx, gx + (float) Math.cos(ta) * (r + 4), gy + (float) Math.sin(ta) * (r + 4), 1.6f, Tokens.N500);
        }
    }

    /**
     * What Performance changed in the player's own video settings, so nothing changes silently, with a button that
     * hands them all back (culling and the idle frame caps stay: they change no settings). Returns the height used.
     */
    private int renderChanges(GuiGraphics ctx, int top, int mx, int my, Performance p) {
        if (p == null || !p.isEnabled()) return 0;
        List<String> changes = p.videoChangesSummary();
        int y = top;
        y = section("YOUR VIDEO SETTINGS", changes.isEmpty() ? null : String.valueOf(changes.size()), cx, y);
        String lead = changes.isEmpty() ? "Performance hasn’t changed any of your video settings."
                : "Performance changed these video settings of yours:";
        kit.text(lead, cx, y, Tokens.N900, Role.BODY);
        // What else it does (no settings changed) lives in the info icon's tooltip, so the page fits.
        int ix = cx + width(lead, Role.BODY) + 8;
        Icons.draw(ctx, "info", ix, y, 12, Tokens.N600);
        kit.tooltip("perf#also", "It also skips drawing far mobs and some particles,", "and lowers the frame rate while you’re tabbed out or AFK. Turn Performance off for none of it.",
                ix - 2, y - 2, ix + 14, y + 14);
        if (!changes.isEmpty()) {
            int kw = Button.width(kit, "Keep my own settings", Button.Size.SM, "reset", false);
            // A ghost button's text sits inside its padding: shift it so the text ends on the list's right edge.
            drawButton("keepvideo", "Keep my own settings", "reset", cx + cw - kw + Tokens.S4, y - 4, kw, Button.Size.SM, GHOST, true, b -> p.keepMyVideoSettings());
        }
        y += 18;
        // The changes in a sunken box, two columns, at most 120 tall: it scrolls (wheel) with a fade instead of
        // running under the footer.
        if (!changes.isEmpty()) {
            int cols = cw >= 520 ? 2 : 1, rowsN = (changes.size() + cols - 1) / cols;
            int inner = rowsN * 14 + 12, boxH = Math.min(120, inner);
            int bx1 = cx, bx2 = cx + cw, by1 = y, by2 = y + boxH;
            Paint.surface(ctx, bx1, by1, bx2, by2, Tokens.R_SM, Tokens.SUNKEN.withFill(Tokens.N150), 0, Float.NaN);
            changesMax = Math.max(0, inner - boxH);
            changesScroll = Math.max(0, Math.min(changesMax, changesScroll));
            changesBox = new int[]{bx1, by1, bx2, by2};
            float sc = kit.anim("changes#scroll", changesScroll, Motion.SMOOTH);
            ctx.enableScissor(bx1, Math.max(by1, cy), bx2, Math.min(by2, cy + ch));
            try {
                int colW = (cw - 20) / cols;
                for (int i = 0; i < changes.size(); i++) {
                    int c = i / rowsN, r = i % rowsN;
                    int tx = bx1 + 12 + c * colW, ty = by1 + 7 + r * 14 - Math.round(sc);
                    Paint.circle(ctx, tx + 2, ty + 4.5f, 3, Tokens.N600);
                    kit.text(ellipsize(changes.get(i), Role.SMALL, colW - 16), tx + 10, ty, Tokens.N800, Role.SMALL);
                }
            } finally {
                ctx.disableScissor();
            }
            if (changesMax > 0)
                net.evadeclient.gui.kit.Scrollbar.edgeFades(kit, bx1 + 1, by1 + 1, bx2 - 1, by2 - 1, Tokens.N150, sc > 1, sc < changesMax - 1);
            y = by2 + 8;
        }
        return y - top + 6;
    }

    /** The changed-settings box: its scroll, how far it can scroll and where it is (design px). */
    private float changesScroll;
    private int changesMax;
    private int[] changesBox;

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        double dx = dx(x), dy = dy(y);
        if (changesBox != null && changesMax > 0 && dx >= changesBox[0] && dx < changesBox[2] && dy >= changesBox[1] && dy < changesBox[3]) {
            changesScroll = Math.max(0, Math.min(changesMax, changesScroll - (float) v * 14));
            return true;
        }
        return super.mouseScrolled(x, y, h, v);
    }

    /** Test hook: what the setup lists as changed by Performance. */
    public static List<String> changesForTest() {
        Performance p = EvadeClient.modules.get(Performance.class);
        return p == null ? List.of() : p.videoChangesSummary();
    }

    private int renderTips(GuiGraphics ctx, int top) {
        int y = hero("You’re set.", "A few things worth knowing before you play.", top);
        int cols = cw >= 600 ? 3 : 2, gap = 10;
        int cardW = (cw - gap * (cols - 1)) / cols, cardH = 92;
        String[][] tips = tips();
        for (int i = 0; i < tips.length; i++) {
            String[] tip = tips[i];
            int x = cx + (i % cols) * (cardW + gap), yy = y + (i / cols) * (cardH + gap);
            float a = enter(i), fd = Theme.fade;
            Theme.fade = fd * a;
            yy += Math.round((1 - a) * 10);
            try {
                Paint.surface(ctx, x, yy, x + cardW, yy + cardH, Tokens.R_MD, Tokens.E2, 0, Float.NaN);
                Paint.rect(ctx, x + 12, yy + 12, x + 40, yy + 40, Tokens.R_SM, Tokens.N250);
                Icons.draw(ctx, tip[0], x + 19, yy + 19, 14, Tokens.N900);
                // Step number, tabular, faint, top-right: the order to read them in.
                String n = (i < 9 ? "0" : "") + (i + 1);
                UiFont.drawTabular(ctx, font, n, x + cardW - 12 - UiFont.tabularWidth(font, n, Role.SMALL, smooth), yy + 12, Tokens.N600, Role.SMALL, smooth);
                kit.textCentredY(tip[1], x + 50, yy + 26, Tokens.N950, Role.STRONG);
                List<String> lines = kit.wrap(tip[2], Role.SMALL, cardW - 24, 3);
                for (int l = 0; l < lines.size(); l++) kit.text(lines.get(l), x + 12, yy + 50 + l * 11, Tokens.N700, Role.SMALL);
            } finally {
                Theme.fade = fd;
            }
        }
        int rows = (TIPS.length + cols - 1) / cols;
        return y - top + rows * (cardH + gap);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.key() == InputConstants.KEY_RETURN || input.key() == InputConstants.KEY_NUMPADENTER) {
            String f = kit.focused();
            if (f == null || !(f.equals("skip") || f.equals("prev") || f.equals("tune") || f.equals("keepvideo"))) { next(); return true; }
        }
        return super.keyPressed(input);
    }
}
