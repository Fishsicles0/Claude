package net.evadeclient.cosmetics;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.gui.ColorPicker;
import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.SearchField;
import net.evadeclient.gui.kit.Surface;
import net.evadeclient.gui.kit.Tabs;
import net.evadeclient.gui.menu.MenuScroll;
import net.evadeclient.module.misc.Cosmetics;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * The Wardrobe: your 3D model on the left (drag to spin it; it coasts to a stop), with six outfit chips and the loadout
 * code under it; on the right the kinds of cosmetic, a search across all of them, and a grid of everything you can wear.
 * Every card is something you have: nothing is locked, priced or advertised here. Clicking a card tries it on, the bar
 * at the bottom wears it.
 */
public final class WardrobeScreen extends Screen {
    private static Slot lastSlot = Slot.CAPE;
    /** Room the layout wants: from 2 device px per design px up, and on smaller windows. */
    private static final int DESIGN_W = 900, DESIGN_H = 532, SMALL_W = 700, SMALL_H = 420;

    private final Screen parent;
    private final Kit kit = new Kit();
    private final MenuScroll scroll = new MenuScroll();
    /** One row of cards plus its gap (the grid scrolls a whole row at a time); the wheel's unspent part. */
    private int rowPitch;
    private double wheelRest;
    private Slot slot = lastSlot;
    private CosmeticItem trying, focus;
    private Emotes.Playing previewEmote;
    /** The stage as a photo studio: its angle, zoom, light and the figure's pose. */
    private final StudioView studio = new StudioView();
    private float pitch = -6;
    private boolean dragging;
    /** How fast the model is turning (degrees a second) and the turn the mouse asked for since the last frame. */
    private float spin, turned;
    /** How much of the idle sway shows: none while it is dragged or coasting. */
    private float idle = 1f;
    /** The Bandanas tab: bandanas and headbands of every slot. */
    private boolean bandanas;
    /** The ready-made looks: whole outfits, shown in the grid in place of items. */
    private boolean looks;
    private int sx1, sy1, sx2, sy2, gx1, gy1, gx2, gy2;
    private final ColorPicker picker = new ColorPicker();
    private ColorSetting colorTarget;
    private Slot colorSlot;
    private final long opened = System.nanoTime();
    private long lastNanos = System.nanoTime();
    private float vs = 1f;
    private double menuPx = 2;
    private double swapAt = -1;

    public WardrobeScreen(Screen parent) {
        super(Component.literal("Wardrobe"));
        this.parent = parent;
        faceFor(slot);
    }

    /** Opens over whatever is showing (the Evade menu comes back after). */
    public static void openFromCurrent() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new WardrobeScreen(mc.screen));
    }

    @Override
    protected void init() {
        Wardrobe.refresh(false);
        if (CosmeticsCatalog.remoteVersion() == null) CosmeticsEngine.refreshCatalog();
    }

    @Override public boolean isPauseScreen() { return false; }

    private String subtitle() {
        Cosmetics m = Cosmetics.get();
        if (m != null && !m.isEnabled()) return "Cosmetics are off (or switched off by this server): turn the Cosmetics mod on to see them in game";
        String s = Wardrobe.status();
        return s.startsWith("Signed in") ? net.evadeclient.util.Lang.fmt("{0} cosmetics, all free", count()) : s;
    }

    private int count;
    private int countedOf = -1;

    /** How many cosmetics you can wear (counted again when the catalogue grows). */
    private int count() {
        java.util.Collection<CosmeticItem> all = CosmeticsCatalog.all();
        if (all.size() != countedOf) {
            countedOf = all.size();
            count = 0;
            for (CosmeticItem i : all) if (listed(i)) count++;
        }
        return count;
    }

    // ------------------------------------------------------------------ render

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        Tokens.refresh();
        super.renderBackground(ctx, mouseX, mouseY, delta);
        Paint.scrim(ctx, width, height, 1f);
    }

    private void updateScale() {
        if (minecraft == null) return;
        var win = minecraft.getWindow();
        double gs = Math.max(1, win.getGuiScale());
        double fit = Math.min(win.getWidth() / (double) DESIGN_W, win.getHeight() / (double) DESIGN_H);
        double k;
        if (fit >= 2) k = Math.floor(fit);
        else { // small windows: a smaller canvas in quarter steps, so text keeps an atlas of its own and stays sharp
            fit = Math.min(win.getWidth() / (double) SMALL_W, win.getHeight() / (double) SMALL_H);
            k = fit >= 1 ? Math.min(2, Math.floor(fit * 4) / 4) : fit;
        }
        k = Math.min(gs, k);
        vs = (float) (k / gs);
        menuPx = k;
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        updateScale();
        int realW = width, realH = height;
        width = Math.round(realW / vs);
        height = Math.round(realH / vs);
        var m = ctx.pose();
        m.pushMatrix();
        m.scale(vs, vs);
        UiFont.designG = Math.max(UiFont.MIN_G, Math.min(UiFont.MAX_G, (int) Math.ceil(menuPx - 0.01)));
        try {
            int mx = picker.isOpen() ? -10000 : (int) Math.floor(mouseX / vs), my = picker.isOpen() ? -10000 : (int) Math.floor(mouseY / vs);
            kit.begin(ctx, mx, my);
            float a = Motion.standard(Motion.clamp01((System.nanoTime() - opened) / 1e6f / Math.max(1, Motion.duration(Motion.DUR_SLOW))));
            if (Motion.level() == Motion.Level.OFF) a = 1f;
            float base = Theme.fade;
            Theme.fade = base * a;
            m.pushMatrix();
            if (Motion.decorative()) m.translate(0, Theme.snap(ctx, (1 - a) * 10));
            try {
                draw(ctx);
                kit.end();
                if (picker.isOpen()) {
                    picker.setScale(vs);
                    picker.render(ctx, (int) Math.floor(mouseX / vs), (int) Math.floor(mouseY / vs), width, height);
                }
            } finally {
                m.popMatrix();
                Theme.fade = base;
            }
        } finally {
            UiFont.designG = 0;
            m.popMatrix();
            width = realW;
            height = realH;
        }

    }

    private void draw(GuiGraphics ctx) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        scroll.frame(dt);
        coast(dt);
        studio.step(dt, !Motion.decorative());
        float time = (now - opened) / 1e9f;
        int ww = Math.min(width - 20, 880), wh = Math.min(height - 16, 516);
        int wx = (width - ww) / 2, wy = (height - wh) / 2;
        Surface.window(kit, wx, wy, wx + ww, wy + wh);
        // Toasts start below the header (never on its buttons).
        net.evadeclient.util.Notifications.screenTopInset = Math.round((wy + Surface.HEADER_H + 8) * vs);
        net.evadeclient.util.Notifications.screenRightInset = Math.round((wx + ww) * vs);
        net.evadeclient.util.Notifications.screenBottomInset = Math.round((wy + wh) * vs);
        int right = Surface.header(kit, "wd", wx, wy, wx + ww, "wardrobe", "Wardrobe", subtitle(), parent != null ? this::onClose : null, this::onClose);
        // Header actions, one dialect: the same size, each with its glyph, all Secondary (the primary is in the bar below).
        // Skins: your Minecraft skin itself, changed without a restart.
        int skw = Button.width(kit, "Skins", Button.Size.MD, "hub:person", false);
        int hx = right - skw;
        Button.draw(kit, "skins", hx, wy + 8, skw, Button.Size.MD, Button.Variant.SECONDARY, "Skins", "hub:person", true,
                () -> { if (minecraft != null) minecraft.setScreen(new net.evadeclient.skins.SkinLibraryScreen(this)); });
        kit.tooltip("skins", "Skin Library", "Change your Minecraft skin and cape without restarting", hx, wy + 8, hx + skw, wy + 32);
        // Take off all: every cosmetic off in one press; right after, the same button puts them all back.
        boolean back = Wardrobe.takenOff() != null;
        String offLabel = back ? "Put all back" : "Take off all";
        String offIcon = back ? "reset" : "hub:eye_off";
        int ow = Button.width(kit, offLabel, Button.Size.MD, offIcon, false);
        hx -= 6 + ow;
        Button.draw(kit, "offall", hx, wy + 8, ow, Button.Size.MD, Button.Variant.SECONDARY, offLabel, offIcon,
                back || !Wardrobe.equipped().isEmpty(), this::takeOffAll);
        kit.tooltip("offall", back ? "Wear everything again" : "Take off every cosmetic",
                back ? "Puts back what you just took off" : "Your outfits are kept: press again to put it all back",
                hx, wy + 8, hx + ow, wy + 32);
        // Surprise me: a random look from what you own, undoable from its toast.
        int rw = Button.width(kit, "Surprise me", Button.Size.MD, "hub:sparkles", false);
        hx -= 6 + rw;
        Button.draw(kit, "surprise", hx, wy + 8, rw, Button.Size.MD, Button.Variant.SECONDARY, "Surprise me", "hub:sparkles", true, this::surprise);
        kit.tooltip("surprise", "Try a random look", "A cape or wings, a hat and more. Undo from the toast.",
                hx, wy + 8, hx + rw, wy + 32);

        int pad = 16, top = wy + Surface.HEADER_H + 12, bottom = wy + wh - pad;
        int stageW = Math.min(280, Math.max(190, ww * 32 / 100));
        int under = bottom - 56 - MATERIAL_H;
        stage(ctx, wx + pad, top, wx + pad + stageW, under, time);
        material(wx + pad, under + 10, stageW);
        outfits(wx + pad, bottom - 44, stageW);

        int gx = wx + pad + stageW + 18, gw = wx + ww - pad - gx;
        grid(ctx, gx, top, gw, bottom - 62);
        detail(gx, bottom - 52, gw);
    }

    /**
     * The model's turn: the mouse moves it one to one, and let go mid-swing it keeps turning and slows to a stop
     * (friction, the same at any frame rate). The idle sway fades back in once it is still.
     */
    private void coast(float dt) {
        if (dt <= 0) return;
        if (dragging) {
            // The speed of the last few frames, so a hand that stopped before letting go doesn't throw it.
            spin += (turned / dt - spin) * (1f - (float) Math.exp(-dt * 24));
            turned = 0;
        } else if (Motion.decorative() && Math.abs(spin) > 2f) {
            float v = Math.max(-900, Math.min(900, spin)), keep = (float) Math.exp(-dt * 3.2);
            studio.turn(v * (1f - keep) / 3.2f); // the exact distance covered while slowing down
            spin = v * keep;
        } else spin = 0;
        float want = dragging || spin != 0 ? 0f : 1f;
        idle += (want - idle) * (1f - (float) Math.exp(-dt * (want == 0 ? 18 : 1.6)));
    }

    /** The stage: an r.xl plate, a lit floor in the worn item's rarity (neutral with nothing worn), the turning model and its shadow. */
    private void stage(GuiGraphics ctx, int x1, int y1, int x2, int y2, float time) {
        sx1 = x1; sy1 = y1; sx2 = x2; sy2 = y2;
        { // a solid stage, as in 2.9 (Evade Glass only on the showpieces)
            Paint.surface(ctx, x1, y1, x2, y2, Tokens.R_XL, Tokens.E2.noAmbient(), 0, kit.mx - x1);
            Paint.vgradient(ctx, x1 + 0.5f, y1 + 0.5f, x2 - 0.5f, y2 - 0.5f, Tokens.R_XL - 0.5f, Theme.alpha(Tokens.N150, 0.7f), Theme.alpha(Tokens.N25, 0.9f));
        }
        // The light's own sky behind the figure, easing over when the light changes.
        StudioView.Light light = studio.light();
        for (StudioView.Light l : StudioView.Light.values()) {
            float a = kit.anim("sky#" + l.name(), l == light ? 1f : 0f, Motion.SMOOTH);
            if (a > 0.01f) Paint.vgradient(ctx, x1 + 0.5f, y1 + 0.5f, x2 - 0.5f, y2 - 0.5f, Tokens.R_XL - 0.5f, Theme.alpha(0xFF000000 | l.skyTop, SKY * a), Theme.alpha(0xFF000000 | l.skyBottom, SKY * a));
        }
        Loadout shown = previewLoadout();
        CosmeticItem subject = previewing();
        CosmeticItem lit = subject != null ? subject : wornIn(slot);
        int floor = lit != null ? lit.rarity.color : Tokens.N700;
        // The lit floor: an elliptical light pool and a thin ring, then a soft contact shadow under the feet.
        float fw = (x2 - x1) * 0.42f;
        // The ring keeps 12 clear of the stage's bottom edge on a wide stage too (CRITIQUE6: they met).
        int floorAt = y2 - 14 - ANGLE_H; // the view angles take the bottom edge
        float cx = (x1 + x2) / 2f, fy = Math.min(floorAt - 22, floorAt - 6 - fw * 0.26f);
        var m = ctx.pose();
        ctx.enableScissor(x1 + 1, y1 + 1, x2 - 1, y2 - 1); // the light stays on the stage
        m.pushMatrix();
        try {
            m.translate(cx, fy);
            m.scale(1f, 0.26f);
            Paint.radial(ctx, -fw * 1.4f, -fw * 1.4f, fw * 1.4f, fw * 1.4f, fw * 1.4f, Theme.alpha(floor, 0.26f), floor & 0xFFFFFF, 0, 0, fw * 1.4f);
            if (Paint.gpu()) UiShape.shape(-fw, -fw, fw, fw).radius(fw).border(Theme.alpha(floor, 0.45f), 1.2f).draw(ctx);
            Paint.radial(ctx, -fw * 0.55f, -fw * 0.55f, fw * 0.55f, fw * 0.55f, fw * 0.55f, Theme.alpha(0xFF000000, 0.55f), 0, 0, 0, fw * 0.55f);
        } finally {
            m.popMatrix();
            ctx.disableScissor();
        }
        // Idle: a slow sway of ±12 degrees while nobody turns it (none with reduced motion).
        float sway = Motion.decorative() ? (float) Math.sin(time * 0.6) * 12f * idle : 0f;
        studio.sway(sway);
        // An equip pops the model in (0.9 → 1, playful).
        float pop = kit.anim("pop", swapAt >= 0 && (System.nanoTime() / 1e6 - swapAt) < 60 ? 0.9f : 1f, Motion.PLAYFUL);
        int px1 = x1 + 10, px2 = x2 - 10, py1 = y1 + 36, py2 = (int) fy + 6; // under the top chip, so it never covers a hat
        // The 3D element is placed in screen GUI px (it doesn't follow the matrix): map the design rect, popping
        // about the feet.
        float ph = (py2 - py1) * pop, pw = (px2 - px1) * pop;
        WardrobePreview.draw(ctx, shown, previewEmote, studio, pitch, time,
                Math.round((cx - pw / 2) * vs), Math.round((py2 - ph) * vs), Math.round((cx + pw / 2) * vs), Math.round(py2 * vs),
                Math.max(0, Math.round((cx - pw / 2 - x1 - 1) * vs)), Math.max(0, Math.round((py2 - ph - y1 - 1) * vs)), Math.max(0, Math.round((y2 - 1 - py2) * vs)));
        studioControls(x1, y1, x2, y2);
        // While something is previewed, the chip owns the top centre (12 from the top) and the rarity drops below
        // it if the two would touch; "Drag to turn" gives way.
        int rarityY = y1 + 12;
        int chipX1 = Integer.MAX_VALUE;
        if (subject != null) {
            String chip = "Trying on · Esc to revert";
            int cw = Badge.width(kit, chip);
            chipX1 = Math.round(cx - cw / 2f);
            Badge.draw(kit, chipX1, y1 + 12, chip, Badge.Tone.NEUTRAL);
        } else {
            // The same chip in the same place as "Previewing" (CRITIQUE6: two hint styles in two places).
            String hint = "Drag to turn";
            int cw = Badge.width(kit, hint);
            chipX1 = Math.round(cx - cw / 2f);
            Badge.draw(kit, chipX1, y1 + 12, hint, Badge.Tone.NEUTRAL);
        }
        if (lit != null) {
            String r = lit.partner != null ? lit.partner : lit.rarity.label;
            if (x1 + 12 + Badge.width(kit, r) + 6 > chipX1) rarityY += 22;
            Badge.draw(kit, x1 + 12, rarityY, r, Badge.Tone.NEUTRAL);
        }
    }

    // ------------------------------------------------------------------ the studio: poses, light, view, colour, finish

    /** One control's square; the poses and lights stand in columns beside the figure. */
    private static final int CELL = 24, CELL_GAP = 2;

    /** Poses down the left edge, lights down the right, view angles along the bottom: the figure keeps the middle. */
    private void studioControls(int x1, int y1, int x2, int y2) {
        int top = y1 + 58, n = StudioView.Pose.values().length, colH = n * CELL + (n - 1) * CELL_GAP;
        int px = x1 + 10, lx = x2 - 10 - CELL;
        tray(px, top, CELL, colH);
        for (StudioView.Pose p : StudioView.Pose.values()) {
            int cy = top + p.ordinal() * (CELL + CELL_GAP);
            int ink = cell("pose:" + p.name(), px, cy, CELL, CELL, studio.pose() == p, p.label, "Pose", () -> studio.pose(p));
            poseGlyph(p, px + CELL / 2f, cy + CELL / 2f, ink);
        }
        n = StudioView.Light.values().length;
        colH = n * CELL + (n - 1) * CELL_GAP;
        tray(lx, top, CELL, colH);
        for (StudioView.Light l : StudioView.Light.values()) {
            int cy = top + l.ordinal() * (CELL + CELL_GAP);
            cell("light:" + l.name(), lx, cy, CELL, CELL, studio.light() == l, l.label, "Light", () -> studio.light(l));
            Paint.circle(kit.ctx, lx + CELL / 2f, cy + CELL / 2f, 10, 0xFF000000 | lightColour(l));
            Paint.ring(kit.ctx, lx + CELL / 2f - 5, cy + CELL / 2f - 5, lx + CELL / 2f + 5, cy + CELL / 2f + 5, 5, Theme.alpha(Tokens.LINE, 0.25f), 1);
        }
        StudioView.Angle[] angles = StudioView.Angle.values();
        int w = x2 - x1 - 20, ay = y2 - 10 - ANGLE_H;
        tray(x1 + 10, ay, w, ANGLE_H);
        for (int i = 0; i < angles.length; i++) {
            StudioView.Angle a = angles[i];
            int cx = x1 + 10 + w * i / angles.length, cw = x1 + 10 + w * (i + 1) / angles.length - cx;
            int ink = cell("angle:" + a.name(), cx, ay, cw, ANGLE_H, studio.angle() == a, a.label, "View", () -> studio.look(a));
            String t = kit.ellipsize(a.label, Role.LABEL, cw - 4);
            kit.textCentredY(t, cx + (cw - kit.width(t, Role.LABEL)) / 2, ay + ANGLE_H / 2f, ink, Role.LABEL);
        }
    }

    private static final int ANGLE_H = 22;
    /** How strongly the light's sky shows on the stage. */
    private static final float SKY = 0.6f;

    private void tray(int x, int y, int w, int h) {
        Paint.rect(kit.ctx, x - 2, y - 2, x + w + 2, y + h + 2, Tokens.R_SM + 2, Theme.alpha(Tokens.N100, 0.72f));
        Paint.ring(kit.ctx, x - 2, y - 2, x + w + 2, y + h + 2, Tokens.R_SM + 2, Theme.alpha(Tokens.LINE, 0.08f), 1);
    }

    /** One choice in a tray: its press, hover, selection and tooltip. Returns the colour for what is drawn in it. */
    private int cell(String id, int x, int y, int w, int h, boolean on, String name, String group, Runnable pick) {
        int st = kit.state(id, x, y, x + w, y + h, true);
        float hov = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f), sel = kit.anim(id + "#s", on ? 1f : 0f);
        float fill = Math.max(sel, 0.45f * hov);
        if (fill > 0.01f) Paint.rect(kit.ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(Tokens.N400, fill));
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        kit.hit(id, x, y, x + w, y + h, pick);
        kit.tooltip(id, name, group, x, y, x + w, y + h);
        return Theme.lerpColor(Tokens.N800, Tokens.N950, Math.max(sel, hov));
    }

    /** A little figure in the pose: head, body and two legs, about 14 px tall. */
    private void poseGlyph(StudioView.Pose p, float cx, float cy, int ink) {
        float lean = 0, legA = 0, legB = 0, dy = 0;
        switch (p) {
            case SPRINT -> { lean = 14; legA = 42; legB = -42; }
            case SNEAK -> { lean = 32; legA = -8; legB = 14; dy = 1.5f; }
            case FLY -> { lean = 0; legA = 24; legB = -14; dy = -2; }
            default -> { }
        }
        var m = kit.ctx.pose();
        m.pushMatrix();
        try {
            m.translate(cx, cy + 1 + dy); // the hip
            m.pushMatrix();
            m.rotate((float) Math.toRadians(lean));
            Paint.rect(kit.ctx, -1.5f, -5.5f, 1.5f, 0.5f, 1, ink);
            Paint.circle(kit.ctx, 0, -7.8f, 4, ink);
            m.popMatrix();
            for (float leg : new float[]{legA, legB}) {
                m.pushMatrix();
                m.rotate((float) Math.toRadians(leg));
                Paint.rect(kit.ctx, p == StudioView.Pose.IDLE && leg == legA ? -1.5f : -1f, -0.5f, p == StudioView.Pose.IDLE ? 1.5f : 1f, 6, 1, ink);
                m.popMatrix();
            }
            if (p == StudioView.Pose.FLY) Paint.rect(kit.ctx, -4, 8.5f, 4, 9.5f, 0.5f, Theme.alpha(ink, 0.5f)); // the ground it left
        } finally {
            m.popMatrix();
        }
    }

    private static int lightColour(StudioView.Light l) {
        return switch (l) {
            case DAY -> 0xFFE9B8;
            case NIGHT -> 0x6C86C4;
            case NETHER -> 0xE0572B;
            case END -> 0xB79BD8;
        };
    }

    /** The one-tap colours: Evade's red first, then the ones players ask for most. */
    static final int[] QUICK_COLOURS = {0xF42A3D, 0xFF7A1A, 0xFFD23F, 0x34D399, 0x22D3EE, 0x3B82F6, 0xA855F7, 0xF4F5F7};
    private static final int MATERIAL_H = 58;

    /**
     * Colour and finish for the item worn in the open slot, under the figure. The rows stay where they are when
     * something doesn't apply (nothing worn, an item with its own colours, a shader pack that draws no finishes): they
     * dim, and pointing at them says why.
     */
    private void material(int x, int y, int w) {
        CosmeticItem it = wornIn(slot);
        Loadout.Worn worn = Wardrobe.equipped().get(slot);
        boolean tint = it != null && it.colourable, solid = it != null && takesFinish(it);
        int colour = it == null ? -1 : it.colorFor(worn);
        int cells = QUICK_COLOURS.length + 1, pitch = Math.min(27, w / cells), d = Math.min(20, pitch - 4);
        String why = it == null ? "Wear something in this tab first" : tint ? null : "This item keeps its own colours";
        for (int i = 0; i < cells; i++) {
            int cx = x + i * pitch, rgb = i < QUICK_COLOURS.length ? QUICK_COLOURS[i] : colour < 0 ? 0xFFFFFF : colour;
            boolean custom = i == QUICK_COLOURS.length, known = isQuick(colour);
            boolean on = tint && (custom ? !known : rgb == colour);
            String id = "tint:" + (custom ? "own" : i);
            int st = kit.state(id, cx, y, cx + d, y + d, tint);
            float hov = kit.anim(id + "#h", tint && (st & Kit.HOVER) != 0 ? 1f : 0f), dim = tint ? 1f : 0.28f;
            if (custom) {
                Paint.rect(kit.ctx, cx, y, cx + d, y + d, Tokens.R_XS, Theme.alpha(Theme.lerpColor(Tokens.N250, Tokens.N300, hov), dim));
                net.evadeclient.util.Icons.draw(kit.ctx, "plus", cx + (d - 10) / 2, y + (d - 10) / 2, 10, Theme.alpha(Tokens.N900, dim));
            } else {
                Paint.rect(kit.ctx, cx, y, cx + d, y + d, Tokens.R_XS, Theme.alpha(0xFF000000 | rgb, dim));
                Paint.ring(kit.ctx, cx, y, cx + d, y + d, Tokens.R_XS, Theme.alpha(Tokens.LINE, 0.18f + 0.3f * hov), 1);
            }
            if (on) Paint.ring(kit.ctx, cx - 2, y - 2, cx + d + 2, y + d + 2, Tokens.R_XS + 2, Tokens.N950, 2);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, cx, y, cx + d, y + d, Tokens.R_XS, Tokens.FOCUS_RING);
            if (tint) kit.hit(id, cx, y, cx + d, y + d, custom ? () -> openColour(it, worn, cx + d + 6, y) : () -> applyColour(slot, rgb));
            kit.tooltip(id, custom ? "Any colour" : String.format("#%06X", rgb), why != null ? why : custom ? "Picker and hex code" : null, cx, y, cx + d, y + d);
        }
        // Finishes: a small ball of each material in the item's own colour, then Reset.
        int fy = y + 28, base = colour >= 0 ? colour : it != null ? it.rarity.color & 0xFFFFFF : 0x8A8D93;
        String no = finishesOff();
        boolean can = solid && no == null;
        CosmeticFinish now = worn == null ? CosmeticFinish.STANDARD : worn.finish();
        for (CosmeticFinish f : CosmeticFinish.values()) {
            int cx = x + f.ordinal() * pitch;
            String id = "finish:" + f.name();
            int st = kit.state(id, cx, fy, cx + d, fy + d, can);
            float hov = kit.anim(id + "#h", can && (st & Kit.HOVER) != 0 ? 1f : 0f), dim = can ? 1f : 0.3f;
            Paint.rect(kit.ctx, cx, fy, cx + d, fy + d, Tokens.R_XS, Theme.alpha(Theme.lerpColor(Tokens.N200, Tokens.N300, hov), dim));
            finishBall(f, cx + d / 2f, fy + d / 2f, d - 8, base, dim);
            if (can && f == now) Paint.ring(kit.ctx, cx - 2, fy - 2, cx + d + 2, fy + d + 2, Tokens.R_XS + 2, Tokens.N950, 2);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, cx, fy, cx + d, fy + d, Tokens.R_XS, Tokens.FOCUS_RING);
            if (can) kit.hit(id, cx, fy, cx + d, fy + d, () -> applyFinish(slot, f));
            kit.tooltip(id, f.label, it == null ? "Wear something in this tab first" : !solid ? "This kind of item has no finish" : no != null ? no : "Material",
                    cx, fy, cx + d, fy + d);
        }
        boolean changed = worn != null && (now != CosmeticFinish.STANDARD || tint && worn.color() >= 0 && worn.color() != it.defaultColor);
        int rx = x + CosmeticFinish.values().length * pitch, rw = Math.min(x + w - rx, Button.width(kit, "Reset", Button.Size.SM, null, false));
        Button.draw(kit, "unmake", rx, fy + (d - 20) / 2, rw, Button.Size.SM, Button.Variant.GHOST, "Reset", null, changed, () -> resetMaterial(slot));
        kit.tooltip("unmake", "Back to how it was made", "Its own colour and finish", rx, fy, rx + rw, fy + d);
    }

    private static boolean isQuick(int rgb) {
        for (int c : QUICK_COLOURS) if (c == rgb) return true;
        return false;
    }

    /** A ball of the material, {@code d} across. */
    private void finishBall(CosmeticFinish f, float cx, float cy, float d, int rgb, float dim) {
        float r = d / 2f;
        int c = 0xFF000000 | rgb, white = 0xFFFFFFFF, black = 0xFF000000;
        GuiGraphics g = kit.ctx;
        switch (f) {
            case MATTE -> Paint.circle(g, cx, cy, d, Theme.alpha(Theme.lerpColor(c, 0xFF77797D, 0.18f), dim));
            case METAL -> {
                Paint.vgradient(g, cx - r, cy - r, cx + r, cy + r, r, Theme.alpha(Theme.lerpColor(c, white, 0.75f), dim), Theme.alpha(Theme.lerpColor(c, black, 0.7f), dim));
                Paint.rect(g, cx - r * 0.72f, cy + r * 0.1f, cx + r * 0.72f, cy + r * 0.34f, 1, Theme.alpha(white, 0.55f * dim));
            }
            case GLOW -> {
                Paint.radial(g, cx - r * 1.6f, cy - r * 1.6f, cx + r * 1.6f, cy + r * 1.6f, r * 1.6f, Theme.alpha(c, 0.75f * dim), rgb, cx, cy, r * 1.6f);
                Paint.circle(g, cx, cy, d * 0.8f, Theme.alpha(Theme.lerpColor(c, white, 0.6f), dim));
            }
            case GLASS -> {
                Paint.circle(g, cx, cy, d, Theme.alpha(c, 0.3f * dim));
                Paint.ring(g, cx - r, cy - r, cx + r, cy + r, r, Theme.alpha(Theme.lerpColor(c, white, 0.6f), 0.9f * dim), 1.5f);
                Paint.circle(g, cx - r * 0.35f, cy - r * 0.4f, d * 0.22f, Theme.alpha(white, 0.9f * dim));
            }
            case HOLO -> {
                Paint.hgradient(g, cx - r, cy - r, cx + r, cy + r, r, Theme.alpha(0xFF8FE3D0, dim), Theme.alpha(0xFFF2A7C3, dim));
                Paint.vgradient(g, cx - r, cy - r, cx + r, cy + r, r, Theme.alpha(white, 0.55f * dim), Theme.alpha(c, 0.55f * dim));
            }
            default -> {
                Paint.circle(g, cx, cy, d, Theme.alpha(c, dim));
                Paint.circle(g, cx - r * 0.3f, cy - r * 0.35f, d * 0.3f, Theme.alpha(white, 0.45f * dim));
            }
        }
    }

    /** Whether an item has solid parts a finish can change (emotes, trails and effects are light and movement only). */
    static boolean takesFinish(CosmeticItem it) {
        return switch (it.slot) {
            case EMOTE, TRAIL, KILL_EFFECT, WIN_EFFECT -> false;
            default -> true;
        };
    }

    /** Why finishes can't show right now, or null when they can. */
    private static String finishesOff() {
        if (CosmeticFinish.available()) return null;
        return net.evadeclient.render.ui.Glass.irisPack() ? "Finishes don’t show with a shader pack on" : "Finishes don’t show on this Minecraft version yet";
    }

    /** Gives what you wear in {@code s} a finish. */
    public void applyFinish(Slot s, CosmeticFinish f) {
        Loadout.Worn w = Wardrobe.equipped().get(s);
        if (w != null) Wardrobe.equip(s, w.id(), w.color(), f);
        showWorn();
    }

    /** Puts what you wear in {@code s} back to its own colour and finish. */
    public void resetMaterial(Slot s) {
        Loadout.Worn w = Wardrobe.equipped().get(s);
        CosmeticItem it = w == null ? null : CosmeticsCatalog.get(w.id());
        if (it != null) Wardrobe.equip(s, w.id(), it.defaultColor, CosmeticFinish.STANDARD);
        showWorn();
    }

    /** Back from trying something on to what you wear, so a new colour or finish is seen at once. */
    private void showWorn() {
        trying = null;
        focus = null;
    }

    private CosmeticItem wornIn(Slot s) {
        Loadout.Worn w = Wardrobe.equipped().get(s);
        return w == null ? null : CosmeticsCatalog.get(w.id());
    }

    private void outfits(int x, int y, int w) {
        UiFont.caps(kit.ctx, kit.tr, "OUTFITS", x + 2, y + 2, Tokens.N700, Role.CAPS, 0.9f, kit.smooth);
        codeButtons(x + w, y - 6);
        int n = Wardrobe.OUTFITS, gap = 6, cw = (w - gap * (n - 1)) / n, cy = y + 14;
        boolean none = true;
        for (int i = 0; i < n; i++) none &= Wardrobe.outfit(i) == null;
        if (none) {
            // Nothing saved yet: one row that says what outfits are, with the + that saves the first.
            String id = "outfit0";
            int st = kit.state(id, x, cy, x + w, cy + 26, true);
            float hov = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
            Paint.rect(kit.ctx, x, cy, x + w, cy + 26, Tokens.R_SM, Theme.alpha(Tokens.N200, 0.6f + 0.4f * hov));
            Paint.rect(kit.ctx, x + 4, cy + 4, x + 22, cy + 22, Tokens.R_XS, Theme.lerpColor(Tokens.N250, Tokens.N300, hov));
            net.evadeclient.util.Icons.draw(kit.ctx, "plus", x + 8, cy + 8, 10, Theme.lerpColor(Tokens.N800, Tokens.N950, hov));
            kit.textCentredY("Save this look as an outfit", x + 30, cy + 13, Theme.lerpColor(Tokens.N800, Tokens.N950, hov), Role.LABEL);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, x, cy, x + w, cy + 26, Tokens.R_SM, Tokens.FOCUS_RING);
            kit.hit(id, x, cy, x + w, cy + 26, (b, mx, my) -> clickOutfit(0, 0), true);
            return;
        }
        for (int i = 0; i < n; i++) {
            int cx = x + i * (cw + gap);
            Wardrobe.Outfit o = Wardrobe.outfit(i);
            String id = "outfit" + i;
            int st = kit.state(id, cx, cy, cx + cw, cy + 26, true);
            float hov = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
            if (o != null) Paint.surface(kit.ctx, cx, cy, cx + cw, cy + 26, Tokens.R_SM, Tokens.E3.noAmbient().withFill(Theme.lerpColor(Tokens.N250, Tokens.N300, hov)), hov, kit.mx - cx);
            else {
                if (hov > 0.01f) Paint.rect(kit.ctx, cx, cy, cx + cw, cy + 26, Tokens.R_SM, Theme.alpha(Tokens.N200, hov));
                Paint.dashed(kit.ctx, cx, cy, cx + cw, cy + 26, Tokens.N500);
            }
            String label = String.valueOf(i + 1);
            kit.textCentredY(label, cx + (cw - kit.width(label, Role.STRONG)) / 2, cy + 13, o != null ? Tokens.N950 : Tokens.N600, Role.STRONG);
            if (o != null) Paint.circle(kit.ctx, cx + cw - 6, cy + 6, 4, o.loadout().equals(Wardrobe.equipped()) ? Tokens.A500 : Tokens.N600);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, cx, cy, cx + cw, cy + 26, Tokens.R_SM, Tokens.FOCUS_RING);
            final int idx = i;
            kit.hit(id, cx, cy, cx + cw, cy + 26, (b, mx, my) -> clickOutfit(idx, b), true);
            kit.tooltip(id, o != null ? net.evadeclient.util.Lang.fmt("Wear outfit {0}", i + 1) : net.evadeclient.util.Lang.fmt("Save what you wear as outfit {0}", i + 1),
                    o != null ? "Right-click saves over it" : null, cx, cy, cx + cw, cy + 26);
        }
    }

    /** Copy and paste one short code for the whole look, one click each, right-aligned at {@code right}. */
    private void codeButtons(int right, int y) {
        int pw = Button.width(kit, "Paste code", Button.Size.SM, null, false), cw = Button.width(kit, "Copy code", Button.Size.SM, null, false);
        Button.draw(kit, "code:paste", right - pw, y, pw, Button.Size.SM, Button.Variant.GHOST, "Paste code", null, true, this::pasteCode);
        kit.tooltip("code:paste", "Wear a loadout code", "Paste one a friend sent you", right - pw, y, right, y + 20);
        Button.draw(kit, "code:copy", right - pw - 4 - cw, y, cw, Button.Size.SM, Button.Variant.GHOST, "Copy code", null, true, this::copyCode);
        kit.tooltip("code:copy", "Copy your loadout code", "What you wear, your HUD and your mod settings in one code", right - pw - 4 - cw, y, right - pw - 4, y + 20);
    }

    public void copyCode() {
        var profiles = net.evadeclient.EvadeClient.profiles;
        String code = profiles == null ? null : profiles.loadoutCode(profiles.active());
        if (code == null || minecraft == null) {
            Notifications.push("Couldn’t copy your loadout", "Your profile file couldn’t be read. Close this screen and try again.", false);
            return;
        }
        minecraft.keyboardHandler.setClipboard(code);
        Notifications.push("Loadout code copied", "Your look, HUD and mod settings. Anyone can paste it into their Wardrobe.", true);
    }

    /** Reads the copied code (a loadout becomes a profile, with Use it on its toast). */
    private void pasteCode() {
        if (minecraft != null && net.evadeclient.EvadeClient.profiles != null)
            net.evadeclient.EvadeClient.profiles.importAny(minecraft.keyboardHandler.getClipboard());
    }

    /** The kinds most people come for, in the big tabs; the rest are the chips under them. */
    private static final Slot[] MAIN = {Slot.CAPE, Slot.WINGS, Slot.HAT, null, Slot.EMOTE};
    private static final String[] MAIN_NAMES = {"Capes", "Wings", "Hats", "Bandanas", "Emotes"};
    private static final List<String> MAIN_LIST = List.of(MAIN_NAMES);
    private static final Slot[] MORE = {Slot.OUTFIT, Slot.MASK, Slot.BACK, Slot.AURA, Slot.TRAIL, Slot.PET, Slot.ITEM_SKIN, Slot.KILL_EFFECT, Slot.WIN_EFFECT};
    private static final String[] MORE_NAMES = {"Full sets", "Masks", "Back", "Auras", "Trails", "Pets", "Item skins", "Kill effects", "Win effects"};
    private static final int CHIP_H = 20;
    private static final String LOOKS_NAME = "Ready-made looks";

    /** A bandana or a headband, whichever slot it is worn in. */
    static boolean bandana(CosmeticItem i) {
        String n = i.name.toLowerCase(java.util.Locale.ROOT);
        return n.contains("bandana") || n.contains("headband");
    }

    /** What the open tab shows. */
    private List<CosmeticItem> shown() {
        if (!bandanas) return CosmeticsCatalog.forSlot(slot);
        List<CosmeticItem> out = new ArrayList<>();
        for (CosmeticItem i : CosmeticsCatalog.all()) if (bandana(i)) out.add(i);
        return out;
    }

    /** The five big tabs and the chips for everything else; every kind is one click away. Returns the height used. */
    private int kinds(int x, int y, int w, int tabsW, boolean searching) {
        String open = null;
        if (!searching && !looks) for (int i = 0; i < MAIN.length; i++) if (bandanas ? MAIN[i] == null : MAIN[i] == slot) open = MAIN_NAMES[i];
        Tabs.draw(kit, "kinds", x, y, tabsW, MAIN_LIST, open, t -> {
            int i = MAIN_LIST.indexOf(t);
            if (MAIN[i] == null) selectBandanas(); else selectSlot(MAIN[i]);
        });
        int cy = y + Tabs.H + 8, cx = x, rows = 1;
        for (int i = -1; i < MORE.length; i++) {
            // The ready-made looks come first, then every kind that has no tab.
            Slot s = i < 0 ? null : MORE[i];
            String label = i < 0 ? LOOKS_NAME : MORE_NAMES[i];
            int cw = kit.width(label, Role.LABEL) + 18;
            if (cx + cw > x + w && cx > x) { cx = x; cy += CHIP_H + 4; rows++; }
            String id = "kind:" + (s == null ? "LOOKS" : s.name());
            boolean on = !searching && (s == null ? looks : !looks && !bandanas && s == slot);
            int st = kit.state(id, cx, cy, cx + cw, cy + CHIP_H, true);
            float hov = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f), sel = kit.anim(id + "#s", on ? 1f : 0f);
            Paint.pill(kit.ctx, cx, cy, cx + cw, cy + CHIP_H, Theme.lerpColor(Theme.lerpColor(Tokens.N200, Tokens.N250, hov), Tokens.N950, sel));
            kit.textCentredY(label, cx + 9, cy + CHIP_H / 2f, Theme.lerpColor(Theme.lerpColor(Tokens.N800, Tokens.N950, hov), Tokens.N100, sel), Role.LABEL);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, cx, cy, cx + cw, cy + CHIP_H, CHIP_H / 2f, Tokens.FOCUS_RING);
            kit.hit(id, cx, cy, cx + cw, cy + CHIP_H, () -> { if (s == null) selectLooks(); else selectSlot(s); });
            cx += cw + 5;
        }
        return Tabs.H + 8 + rows * CHIP_H + (rows - 1) * 4;
    }

    /** Opens the ready-made looks. */
    public void selectLooks() {
        selectSlot(slot);
        scroll.reset();
        wheelRest = 0;
        looks = true;
        kit.focus(null, false);
    }

    private void selectBandanas() {
        selectSlot(Slot.MASK);
        scroll.reset();
        bandanas = true;
        kit.focus(null, false);
    }

    /** Slot tabs and the item grid (scrolls; no paging). */
    /** The search field's kit id; typing anywhere on the Wardrobe starts a search. */
    public static final String SEARCH = "wsearch";
    private String lastQuery = "";

    private void grid(GuiGraphics ctx, int x, int y, int w, int bottom) {
        // Search across every slot, at the right end of the tab row (the tabs scroll in the space left).
        int sw = Math.max(120, Math.min(190, w * 30 / 100));
        String query = SearchField.draw(kit, SEARCH, x + w - sw, y + Math.round((Tabs.H - 2 - SearchField.H) / 2f), sw, "Search all items", "Ctrl F", true).strip();
        boolean searching = !query.isEmpty();
        if (!query.equals(lastQuery)) { lastQuery = query; scroll.reset(); wheelRest = 0; }
        int headH = kinds(x, y, w, w - sw - 14, searching);
        int top = y + headH + 8;
        gx1 = x; gy1 = top; gx2 = x + w; gy2 = bottom;
        if (looks && !searching) { looks(ctx, x, top, w, bottom, y + headH); return; }
        List<CosmeticItem> items = searching ? search(query) : shown();
        items.removeIf(i -> !listed(i));
        lastResults = searching ? items.size() : -1;
        int gap = 10, cols = Math.max(2, (w + gap) / (132 + gap));
        int cw = (w - gap * (cols - 1)) / cols, ch = Math.round(cw * 1.2f);
        int rows = (items.size() + cols - 1) / cols;
        // Whole rows: every stop puts a row's top at the grid's top, so a card is never left cut in half (the
        // camera frames a hat at the top of its card, so a half row hid the very thing it shows). The end is
        // rounded up to a row too: the last stop leaves a little room under the last row instead.
        rowPitch = ch + gap;
        int contentH = rows * (ch + gap) - gap + 12, viewH = bottom - top;
        if (contentH > viewH) contentH = viewH + (int) Math.ceil((contentH - viewH) / (double) rowPitch) * rowPitch;
        scroll.clamp(contentH, viewH);
        if (items.isEmpty()) {
            if (searching) {
                kit.text("Nothing matches “" + query + "”", x, top + 8, Tokens.N900, Role.BODY);
                kit.text("Try a colour, a kind (cape, hat) or a rarity (legendary)", x, top + 26, Tokens.N700, Role.SMALL);
            } else {
                kit.text("Nothing here yet.", x, top + 8, Tokens.N700, Role.BODY);
            }
            return;
        }
        int si = scroll.px();
        ctx.enableScissor(x - 8, top, x + w + 8, bottom);
        scroll.push(ctx);
        try {
            for (int i = 0; i < items.size(); i++) {
                int cx = x + (i % cols) * (cw + gap), cy = top + 4 + (i / cols) * (ch + gap) - si;
                if (cy + ch < top || cy > bottom) continue;
                card(ctx, items.get(i), cx, cy, cw, ch, searching);
            }
        } finally {
            scroll.pop(ctx);
            ctx.disableScissor();
        }
        scroll.chrome(kit, "wgrid", x - 8, top, x + w, bottom);
        kit.barrier("grid#top", x - 8, y + headH, x + w + 8, top, null);
        kit.barrier("grid#bottom", x - 8, bottom, x + w + 8, bottom + 60, null);
    }

    /** The ready-made looks: your own figure in each whole outfit; one click wears it. */
    private void looks(GuiGraphics ctx, int x, int top, int w, int bottom, int barrierTop) {
        lastResults = -1;
        int gap = 10, cols = Math.max(2, (w + gap) / (170 + gap)), cw = (w - gap * (cols - 1)) / cols;
        int ch = Math.min(Math.round(cw * 1.2f), Math.max(150, bottom - top - 12)), n = ReadyLook.ALL.size(), rows = (n + cols - 1) / cols;
        rowPitch = ch + gap;
        int contentH = rows * rowPitch - gap + 12, viewH = bottom - top;
        if (contentH > viewH) contentH = viewH + (int) Math.ceil((contentH - viewH) / (double) rowPitch) * rowPitch;
        scroll.clamp(contentH, viewH);
        int si = scroll.px();
        ctx.enableScissor(x - 8, top, x + w + 8, bottom);
        scroll.push(ctx);
        try {
            for (int i = 0; i < n; i++) {
                int cx = x + (i % cols) * (cw + gap), cy = top + 4 + (i / cols) * rowPitch - si;
                if (cy + ch >= top && cy <= bottom) lookCard(ctx, ReadyLook.ALL.get(i), cx, cy, cw, ch);
            }
        } finally {
            scroll.pop(ctx);
            ctx.disableScissor();
        }
        scroll.chrome(kit, "wgrid", x - 8, top, x + w, bottom);
        kit.barrier("grid#top", x - 8, barrierTop, x + w + 8, top, null);
        kit.barrier("grid#bottom", x - 8, bottom, x + w + 8, bottom + 60, null);
    }

    private void lookCard(GuiGraphics ctx, ReadyLook look, int x, int y, int w, int h) {
        String id = "look:" + look.id();
        Loadout l = look.loadout();
        boolean wearing = !l.isEmpty() && look.over(Wardrobe.equipped()).equals(Wardrobe.equipped());
        Surface.card(kit, id, x, y, x + w, y + h, false, null);
        kit.hit(id, x, y, x + w, y + h, () -> wearLook(look));
        float hov = kit.anim(id + "#h", kit.hovered(id) ? 1f : 0f), sel = kit.anim(id + "#s", wearing ? 1f : 0f);
        if (sel > 0.01f) {
            Paint.rect(ctx, x, y, x + w, y + h, Tokens.R_MD, Theme.alpha(Tokens.N300, 0.6f * sel));
            Paint.ring(ctx, x, y, x + w, y + h, Tokens.R_MD, Theme.alpha(Tokens.LINE, 0.28f * sel), 1);
        }
        List<String> lines = kit.wrap(look.purpose(), Role.SMALL, w - 20, 2);
        int textTop = y + h - 24 - 10 * lines.size() - 6, pad = 6;
        // The back is where most of a look is, so the figure stands three-quarters turned; pointing at it turns it.
        float t = (System.nanoTime() - opened) / 1e9f, yaw = 205 + (Motion.decorative() ? 60 * hov * (float) Math.sin(t * 0.9) : 0);
        var clip = new net.minecraft.client.gui.navigation.ScreenRectangle(Math.round(gx1 * vs), Math.round(gy1 * vs), Math.round((gx2 - gx1) * vs), Math.round((gy2 - gy1) * vs));
        float frac = (float) (scroll.pos - scroll.px());
        WardrobePreview.draw(ctx, l, null, yaw, -4, t, Math.round((x + pad) * vs), Math.round((y + pad - frac) * vs),
                Math.round((x + w - pad) * vs), Math.round((textTop - 4 - frac) * vs), 1f, 0f, clip);
        if (wearing) Badge.draw(kit, x + 10, y + 10, "Wearing", Badge.Tone.ACCENT);
        kit.textCentredY(kit.ellipsize(look.name(), Role.STRONG, w - 20), x + 10, textTop + 6, Tokens.N950, Role.STRONG);
        int ly = textTop + 16;
        for (String s : lines) { kit.text(s, x + 10, ly, Tokens.N800, Role.SMALL); ly += 10; }
    }

    /** Wears a ready-made look; Undo on its toast brings the old one back. */
    public void wearLook(ReadyLook look) {
        trying = null;
        focus = null;
        previewEmote = null;
        if (look.loadout().isEmpty()) {
            Notifications.push("Wardrobe", "This look is still loading. Try again in a moment.", false);
            return;
        }
        Loadout before = Wardrobe.equipped(), after = look.over(before);
        if (after.equals(before)) return;
        for (Loadout.Worn w : after.all().values()) CosmeticAssets.request(CosmeticsCatalog.get(w.id()));
        Wardrobe.wear(after);
        swapAt = System.nanoTime() / 1e6;
        Notifications.push(look.name(), "You’re wearing it. Your saved outfits are unchanged.", Notifications.Level.INFO, 6000,
                List.of(new Notifications.Action("Undo", () -> Wardrobe.wear(before))));
    }

    /** The camera for a card of {@code s}: zoom, lift (blocks), yaw. Null: the slot shows its thumbnail. */
    private static float[] camera(Slot s) {
        return switch (s) {
            case HAT -> new float[]{1.75f, 1.3f, 28};
            case MASK -> new float[]{2.2f, 1.15f, 20};
            // Pets: the pet's own portrait (a bust with the pet beside it left the pet 8% of the card).
            case CAPE, BACK -> new float[]{0.9f, 0f, 160};
            case WINGS -> new float[]{0.88f, 0f, 160};
            case AURA, EMOTE -> new float[]{1.0f, 0f, 24};
            default -> null;
        };
    }

    private final java.util.Map<CosmeticItem, Emotes.Playing> cardEmotes = new java.util.HashMap<>();

    /** Test hook: how many items the last frame's search showed, or -1 when not searching. */
    public int lastResults = -1;

    /**
     * Every item whose name, slot, rarity, partner or description holds all the words typed, best first: names that
     * start with the query, then names that hold it, then the rest (each in catalog order).
     */
    static List<CosmeticItem> search(String query) {
        String q = query.toLowerCase(java.util.Locale.ROOT);
        String[] words = q.split("\\s+");
        List<CosmeticItem> a = new java.util.ArrayList<>(), b = new java.util.ArrayList<>(), c = new java.util.ArrayList<>();
        for (CosmeticItem it : CosmeticsCatalog.all()) {
            String name = it.name.toLowerCase(java.util.Locale.ROOT);
            String hay = name + " " + it.slot.label.toLowerCase(java.util.Locale.ROOT) + " " + it.rarity.label.toLowerCase(java.util.Locale.ROOT)
                    + " " + (it.partner == null ? "" : it.partner.toLowerCase(java.util.Locale.ROOT)) + " " + it.description.toLowerCase(java.util.Locale.ROOT);
            boolean all = true;
            for (String wd : words) if (!wd.isEmpty() && !hay.contains(wd)) { all = false; break; }
            if (!all) continue;
            if (name.startsWith(q)) a.add(it);
            else if (name.contains(q)) b.add(it);
            else c.add(it);
        }
        a.addAll(b);
        a.addAll(c);
        return a;
    }

    private void card(GuiGraphics ctx, CosmeticItem it, int x, int y, int w, int h, boolean searching) {
        boolean owned = Wardrobe.owns(it.id);
        Loadout.Worn worn = Wardrobe.equipped().get(it.slot);
        boolean wearing = worn != null && worn.id().equals(it.id) && owned;
        boolean tryingThis = trying == it || (previewEmote != null && previewEmote.item() == it);
        String id = "card:" + it.id;
        Surface.card(kit, id, x, y, x + w, y + h, false, null);
        try {
            kit.hit(id, x, y, x + w, y + h, (b, mx, my) -> {
                if (b != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return;
                // A search result from another slot: that slot becomes the open one, so the detail bar and the
                // stage follow it (the search stays, so you can carry on looking).
                if (it.slot != slot) { slot = it.slot; lastSlot = it.slot; trying = null; }
                if (searching) bandanas = looks = false;
                preview(it);
            }, true);
            float hov = kit.anim(id + "#h", kit.hovered(id) ? 1f : 0f);
            if (kit.hovered(id)) focus = it;
            float sel = kit.anim(id + "#s", wearing || tryingThis ? 1f : 0f);
            if (sel > 0.01f) {
                // Selected: one step lighter with a neutral ring (the badge says it is worn).
                Paint.rect(ctx, x, y, x + w, y + h, Tokens.R_MD, Theme.alpha(Tokens.N300, 0.6f * sel));
                Paint.ring(ctx, x, y, x + w, y + h, Tokens.R_MD, Theme.alpha(Tokens.LINE, 0.28f * sel), 1);
            }
            // Rarity floor glow under the model, brighter on hover.
            int rc = it.rarity.color;
            float tcx = x + w / 2f, mh = h - 44;
            float fy = y + 6 + mh * 0.93f;
            var m = ctx.pose();
            m.pushMatrix();
            try {
                m.translate(tcx, fy);
                m.scale(1f, 0.28f);
                float r = w * 0.36f;
                Paint.radial(ctx, -r, -r, r, r, r, Theme.alpha(rc, 0.20f + 0.20f * hov), rc & 0xFFFFFF, 0, 0, r);
            } finally {
                m.popMatrix();
            }
            float[] cam = camera(it.slot);
            if (cam != null && minecraft != null && (minecraft.player != null || it.slot != Slot.EMOTE)) {
                // Live: your own skin wearing this one item, framed for its slot.
                Loadout l = Loadout.EMPTY.with(it.slot, new Loadout.Worn(it.id, worn != null && worn.id().equals(it.id) ? worn.color() : it.defaultColor));
                Emotes.Playing em = it.slot == Slot.EMOTE ? cardEmotes.computeIfAbsent(it, e -> Emotes.preview(e, Emotes.clock())) : null;
                int pad = 6;
                float t = (System.nanoTime() - opened) / 1e9f;
                float yaw = cam[2] + (Motion.decorative() ? 10 * hov * (float) Math.sin(t * 1.2) : 0);
                net.minecraft.client.gui.navigation.ScreenRectangle clip = new net.minecraft.client.gui.navigation.ScreenRectangle(Math.round(gx1 * vs), Math.round(gy1 * vs),
                        Math.round((gx2 - gx1) * vs), Math.round((gy2 - gy1) * vs));
                float scrollFrac = (float) (scroll.pos - scroll.px());
                WardrobePreview.draw(ctx, l, em, yaw, -4, t, Math.round((x + pad) * vs), Math.round((y + pad - scrollFrac) * vs),
                        Math.round((x + w - pad) * vs), Math.round((y + 6 + mh - scrollFrac) * vs), cam[0], cam[1], clip);
            } else {
                Identifier thumb = CosmeticAssets.thumb(it);
                if (thumb != null) {
                    float ts = Math.min(w - 16, mh);
                    int color = Theme.fa(0xFFFFFFFF);
                    float[] fr = CosmeticAssets.thumbFrame(it);
                    int frames = fr == null ? 1 : (int) fr[3], fa = fr == null ? 0 : (int) fr[0];
                    int sz = Math.round(ts * (1f + 0.04f * hov)), tx = Math.round(tcx - sz / 2f), ty = y + 8 - Math.round(2 * hov);
                    ctx.blit(RenderPipelines.GUI_TEXTURED, thumb, tx, ty, 0, fa * 128, sz, sz, 128, 128, 128, 128 * frames, color);
                    if (fr != null && fr[2] > 0.02f && fr[1] != fr[0]) {
                        int a2 = Math.round(((color >>> 24) & 255) * fr[2]);
                        ctx.blit(RenderPipelines.GUI_TEXTURED, thumb, tx, ty, 0, (int) fr[1] * 128, sz, sz, 128, 128, 128, 128 * frames, a2 << 24 | (color & 0xFFFFFF));
                    }
                }
            }
            // Name on the card's one left edge, then its rarity gem after it (names line up across cards).
            int nx = x + 10;
            boolean gem = it.rarity != Rarity.REGULAR || it.partner != null;
            String name = kit.ellipsize(it.name, Role.STRONG, x + w - 8 - nx - (gem ? 13 : 0));
            kit.textCentredY(name, nx, y + h - 28, Tokens.N950, Role.STRONG);
            if (gem) {
                var mm = ctx.pose();
                mm.pushMatrix();
                mm.translate(nx + kit.width(name, Role.STRONG) + 8, y + h - 28);
                mm.rotate((float) Math.toRadians(45));
                Paint.rect(ctx, -3.5f, -3.5f, 3.5f, 3.5f, 1, rc);
                mm.popMatrix();
            }
            // Status only when it says something: owned is the norm, so it has no chip.
            String chip = wearing ? "Wearing" : tryingThis ? "Trying on" : null;
            Badge.Tone tone = wearing ? Badge.Tone.ACCENT : Badge.Tone.NEUTRAL;
            int cx2 = x + 10;
            if (chip != null) cx2 += Badge.draw(kit, x + 10, y + h - 18, chip, tone) + 6;
            // Search results mix slots: say which one each item is for.
            if (searching) kit.textCentredY(it.slot.label, cx2, y + h - 18 + Badge.H / 2f, Tokens.N700, Role.SMALL);
        } finally {
        }
    }

    /** A card was clicked: show it on the stage (Wear in the detail bar commits; Esc reverts). */
    public void preview(CosmeticItem it) {
        CosmeticAssets.request(it);
        focus = it;
        if (it.slot == Slot.EMOTE) {
            previewEmote = Emotes.preview(it, Emotes.clock());
            trying = Wardrobe.owns(it.id) ? null : it;
            return;
        }
        Loadout.Worn worn = Wardrobe.equipped().get(it.slot);
        boolean wearing = worn != null && worn.id().equals(it.id) && Wardrobe.owns(it.id);
        trying = trying == it || wearing ? null : it;
        swapAt = System.nanoTime() / 1e6;
    }

    /** Only what you can wear is shown: every free item, and the few made for one account when it is yours. */
    public static boolean listed(CosmeticItem i) { return Wardrobe.owns(i.id); }

    /** The detail bar: the selected item's full description, Colour, and the one primary action. */
    private void detail(int x, int y, int w) {
        Paint.fadeLine(kit.ctx, x, y - 6, x + w, Theme.alpha(Tokens.LINE, 0.06f));
        if (looks && SearchField.text(kit, SEARCH).isBlank()) {
            kit.text(kit.ellipsize("Click a look to wear it. Save it as an outfit to keep your own version.", Role.BODY, w), x, y + 18, Tokens.N800, Role.BODY);
            return;
        }
        CosmeticItem cur = wornIn(slot);
        Loadout.Worn worn = Wardrobe.equipped().get(slot);
        CosmeticItem it = trying != null ? trying : focus != null && focus.slot == slot ? focus : cur;
        int right = x + w;
        // The action, right-aligned, primary.
        String action = null;
        Runnable act = null;
        if (it != null) {
            boolean wearing = worn != null && worn.id().equals(it.id);
            if (it.slot == Slot.EMOTE) { action = net.evadeclient.util.Lang.fmt("Play {0}", it.name); act = () -> { onClose(); Emotes.play(it); }; }
            else { action = wearing ? "Take off" : "Wear"; act = () -> clickItem(it); }
        }
        if (action != null) {
            int aw = Button.width(kit, action, Button.Size.LG, null, false);
            // Wear and Play are the view's primary; taking an item off is a secondary step (CRITIQUE3).
            Button.draw(kit, "act", right - aw, y + 10, aw, Button.Size.LG, "Take off".equals(action) ? Button.Variant.SECONDARY : Button.Variant.PRIMARY, action, null, true, act);
            right -= aw + 8;
        }
        int tw = right - x - 8;
        if (slot == Slot.EMOTE && it == null) {
            kit.text(kit.ellipsize("Emote wheel: " + KeySetting.keyName(emoteKey()) + " (change it in the Cosmetics mod). Moving ends an emote.", Role.BODY, tw), x, y + 18, Tokens.N800, Role.BODY);
        } else if (it == null) {
            kit.text("Nothing in this slot. Click an item to wear it.", x, y + 18, Tokens.N800, Role.BODY);
        } else {
            String tag = it.partner != null ? it.partner : it.rarity.label;
            kit.text(kit.ellipsize(it.name, Role.STRONG, tw - 80), x, y + 8, Tokens.N950, Role.STRONG);
            kit.text(tag, x + kit.width(kit.ellipsize(it.name, Role.STRONG, tw - 80), Role.STRONG) + 8, y + 9, it.rarity == Rarity.REGULAR ? Tokens.N700 : it.rarity.color, Role.LABEL);
            List<String> lines = kit.wrap(it.description, Role.SMALL, tw, 2);
            int ly = y + 22;
            for (String l : lines) { kit.text(l, x, ly, Tokens.N800, Role.SMALL); ly += 10; }
        }
    }

    private int emoteKey() {
        Cosmetics m = Cosmetics.get();
        return m == null ? -1 : m.emoteKey.get();
    }

    /**
     * What the stage previews instead of what you wear: the item you are trying on, else the card the detail bar is
     * about (the one you pointed at or clicked) when it isn't the worn one. Null: the stage shows your loadout.
     */
    private CosmeticItem previewing() {
        if (trying != null) return trying;
        if (focus == null || focus.slot != slot || focus.slot == Slot.EMOTE) return null;
        CosmeticItem worn = wornIn(slot);
        return worn != null && worn.id.equals(focus.id) ? null : focus;
    }

    private Loadout previewLoadout() {
        Loadout l = Wardrobe.renderLoadout();
        CosmeticItem p = previewing();
        if (p != null) l = l.with(p.slot, new Loadout.Worn(p.id, -1));
        return l;
    }

    // ------------------------------------------------------------------ actions (also used by the tests)

    /** Turns the figure to where a kind of item is worn: capes, wings and packs on the back, hats and masks in front. */
    private void faceFor(Slot s) {
        switch (s) {
            case CAPE, WINGS, BACK -> studio.look(StudioView.Angle.BACK);
            case HAT, MASK, PET -> studio.look(StudioView.Angle.FRONT);
            default -> { }
        }
    }

    public void selectSlot(Slot s) {
        if (s != slot) { scroll.reset(); wheelRest = 0; }
        slot = s;
        bandanas = looks = false;
        lastSlot = s;
        trying = null;
        focus = null;
        if (s != Slot.EMOTE) previewEmote = null;
        faceFor(s);
        spin = 0;
    }

    /** Test hooks: how far the model has been turned, and where a control is (GUI px). */
    public float turnForTest() { return studio.yaw(); }
    public double[] controlCentreForTest(String id) { Kit.Hit h = kit.hitForTest(id); return h == null ? null : new double[]{(h.x1() + h.x2()) / 2.0 * vs, (h.y1() + h.y2()) / 2.0 * vs}; }

    /** The stage's camera, light and pose (also used by the tests). */
    public StudioView studio() { return studio; }

    public Slot slot() { return slot; }
    public CosmeticItem trying() { return trying; }

    /** A card was clicked: wear it or take it off, preview an emote. */
    public void clickItem(CosmeticItem it) {
        CosmeticAssets.request(it);
        focus = it;
        swapAt = System.nanoTime() / 1e6;
        if (it.slot == Slot.EMOTE) {
            previewEmote = Emotes.preview(it, Emotes.clock());
            trying = null;
            if (!Wardrobe.owns(it.id)) trying = it;
            return;
        }
        if (!Wardrobe.owns(it.id)) {
            trying = trying == it ? null : it;
            return;
        }
        trying = null;
        Loadout.Worn worn = Wardrobe.equipped().get(it.slot);
        if (worn != null && worn.id().equals(it.id)) Wardrobe.equip(it.slot, null, -1);
        else Wardrobe.equip(it.slot, it.id, worn != null && worn.color() >= 0 ? worn.color() : it.defaultColor, worn != null && takesFinish(it) ? worn.finish() : CosmeticFinish.STANDARD);
    }

    /** Outfit chip: left-click wears a saved outfit (or saves into an empty one), right-click saves over it. */
    public void clickOutfit(int i, int button) {
        Wardrobe.Outfit o = Wardrobe.outfit(i);
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT || o == null) {
            Wardrobe.saveOutfit(i, null);
            Notifications.push("Wardrobe", net.evadeclient.util.Lang.fmt(o == null ? "Saved outfit {0}" : "Saved outfit {0} (right-click saves over it)", i + 1), true);
        } else {
            Wardrobe.wear(o.loadout());
            trying = null;
            swapAt = System.nanoTime() / 1e6;
            Notifications.push("Wardrobe", net.evadeclient.util.Lang.fmt("Wearing outfit {0}", i + 1), true);
        }
    }

    /** The header's Take off all / Put all back button. */
    public void takeOffAll() {
        trying = null;
        focus = null;
        previewEmote = null;
        if (Wardrobe.putBack()) {
            net.evadeclient.util.Notifications.push("Wardrobe", "Put your cosmetics back on", true);
            return;
        }
        int n = Wardrobe.takeOffAll();
        if (n > 0) net.evadeclient.util.Notifications.push("Wardrobe", net.evadeclient.util.Lang.fmt(n == 1 ? "Took off {0} cosmetic" : "Took off {0} cosmetics", n), true);
    }

    private static final java.util.Random SURPRISE = new java.util.Random();
    /** Colours a random look picks for colourable items: the accent family and a few that suit most skins. */
    private static final int[] SURPRISE_COLOURS = {0xE11D2E, 0x29D3F0, 0xF5B82E, 0x8B5CF6, 0x22C55E, 0xF472B6, 0xF8FAFC, 0x111827};

    /** The header's Surprise me: a random look from owned items (model and trail slots), with Undo on its toast. */
    public void surprise() {
        trying = null;
        focus = null;
        previewEmote = null;
        Loadout before = Wardrobe.equipped();
        Loadout l = surpriseLook(SURPRISE);
        if (l.isEmpty()) {
            net.evadeclient.util.Notifications.push("Wardrobe", "Nothing to mix yet: the cosmetics are still loading", false);
            return;
        }
        // Keep what isn't part of a look (emote, kill and win effects, item skins) as it is.
        for (Slot sl : new Slot[]{Slot.EMOTE, Slot.KILL_EFFECT, Slot.WIN_EFFECT, Slot.ITEM_SKIN}) l = l.with(sl, before.get(sl));
        Wardrobe.wear(l);
        int n = 0;
        for (Slot sl : SURPRISE_SLOTS) if (l.get(sl) != null) n++;
        net.evadeclient.util.Notifications.push("Surprise look", n + (n == 1 ? " item" : " items") + ". Press again for another, or save it as an outfit.",
                net.evadeclient.util.Notifications.Level.INFO, 6000,
                List.of(new net.evadeclient.util.Notifications.Action("Undo", () -> Wardrobe.wear(before))));
    }

    /** The slots a random look fills, and how likely each is to get something (a look isn't everything at once). */
    static final Slot[] SURPRISE_SLOTS = {Slot.OUTFIT, Slot.CAPE, Slot.WINGS, Slot.HAT, Slot.MASK, Slot.BACK, Slot.AURA, Slot.TRAIL, Slot.PET};
    private static final float[] SURPRISE_ODDS = {0.25f, 1f, 1f, 0.8f, 0.35f, 0.45f, 0.3f, 0.4f, 0.4f};

    /** A random look from owned items. Cape or wings (one of them, never both: they sit on the same back). */
    static Loadout surpriseLook(java.util.Random rnd) {
        Loadout l = Loadout.EMPTY;
        boolean wings = rnd.nextFloat() < 0.4f;
        for (int i = 0; i < SURPRISE_SLOTS.length; i++) {
            Slot sl = SURPRISE_SLOTS[i];
            if (sl == Slot.CAPE && wings || sl == Slot.WINGS && !wings) continue;
            if (sl == Slot.BACK && wings) continue;
            if (rnd.nextFloat() >= SURPRISE_ODDS[i]) continue;
            List<CosmeticItem> pool = new ArrayList<>();
            for (CosmeticItem it : CosmeticsCatalog.forSlot(sl)) if (Wardrobe.owns(it.id)) pool.add(it);
            if (pool.isEmpty()) continue;
            CosmeticItem it = pool.get(rnd.nextInt(pool.size()));
            int colour = it.colourable ? SURPRISE_COLOURS[rnd.nextInt(SURPRISE_COLOURS.length)] : -1;
            l = l.with(sl, new Loadout.Worn(it.id, colour));
        }
        return l;
    }

    /** Test hook: a seeded random look. */
    public static Loadout surpriseLookForTest(long seed) { return surpriseLook(new java.util.Random(seed)); }

    private void openColour(CosmeticItem item, Loadout.Worn worn, int anchorX, int anchorY) {
        int c = item.colorFor(worn);
        colorTarget = new ColorSetting("Colour", 0xFF000000 | (c < 0 ? 0xFFFFFF : c)).opaque();
        colorSlot = item.slot;
        picker.open(colorTarget, anchorX, anchorY);
    }

    /** Applies a colour to what you wear in {@code s} (also what the picker does when it closes). */
    public void applyColour(Slot s, int rgb) {
        Loadout.Worn w = Wardrobe.equipped().get(s);
        if (w != null) Wardrobe.equip(s, w.id(), rgb & 0xFFFFFF, w.finish());
        showWorn();
    }

    private void closePicker() {
        if (!picker.isOpen()) return;
        picker.close();
        if (colorTarget != null && colorSlot != null) applyColour(colorSlot, colorTarget.get());
        colorTarget = null;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (picker.isOpen()) {
            if (picker.mouseClicked(click.x() / vs, click.y() / vs, click.button())) {
                if (!picker.isOpen() && colorTarget != null && colorSlot != null) { applyColour(colorSlot, colorTarget.get()); colorTarget = null; }
                return true;
            }
            closePicker();
            return true;
        }
        double mx = click.x() / vs, my = click.y() / vs;
        if (kit.mouseClicked(mx, my, click.button())) return true;
        if (mx >= sx1 && mx < sx2 && my >= sy1 && my < sy2) {
            dragging = true;
            spin = turned = 0;
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (picker.isOpen()) return picker.mouseDragged(click.x() / vs, click.y() / vs);
        if (dragging) {
            float by = (float) dx / vs * 1.6f;
            studio.turn(by);
            turned += by;
            pitch = Math.max(-40, Math.min(40, pitch - (float) dy / vs * 1.6f));
            return true;
        }
        return kit.mouseDragged(click.x() / vs, click.y() / vs, click.button()) || super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        dragging = false;
        picker.mouseReleased();
        kit.mouseReleased(click.x() / vs, click.y() / vs, click.button());
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (picker.isOpen()) return true;
        // Over the figure the wheel moves the camera; everywhere else it scrolls the items.
        double mx = x / vs, my = y / vs;
        if (mx >= sx1 && mx < sx2 && my >= sy1 && my < sy2) { studio.wheel(v); return true; }
        if (rowPitch <= 0) { scroll.wheel(v); return true; }
        // A row per wheel notch; a touchpad's small steps add up to a notch first (and start over on a turn).
        if (wheelRest != 0 && Math.signum(wheelRest) != Math.signum(v)) wheelRest = 0;
        wheelRest += v;
        int rows = (int) wheelRest;
        if (rows == 0) return true;
        wheelRest -= rows;
        double at = scroll.target / rowPitch;
        int row = rows < 0 ? (int) Math.floor(at + 1e-3) - rows : (int) Math.ceil(at - 1e-3) - rows;
        scroll.to(row * (double) rowPitch);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (picker.isOpen()) {
            if (input.key() == InputConstants.KEY_ESCAPE) { picker.cancel(); colorTarget = null; return true; }
            boolean was = picker.isOpen();
            boolean r = picker.keyPressed(input);
            if (was && !picker.isOpen() && colorTarget != null && colorSlot != null) { applyColour(colorSlot, colorTarget.get()); colorTarget = null; }
            return r;
        }
        if (input.key() == InputConstants.KEY_F && (input.hasControlDownWithQuirk() || (minecraft != null && minecraft.hasControlDown()))) {
            kit.focus(SEARCH, false);
            return true;
        }
        if (input.key() == InputConstants.KEY_ESCAPE && kit.isFocused(SEARCH)) {
            if (!SearchField.text(kit, SEARCH).isEmpty()) SearchField.set(kit, SEARCH, "");
            else kit.focus(null, false);
            return true;
        }
        if (kit.keyPressed(input.key(), input.modifiers())) return true;
        if (input.key() == InputConstants.KEY_ESCAPE && !SearchField.text(kit, SEARCH).isEmpty()) {
            SearchField.set(kit, SEARCH, "");
            return true;
        }
        if (input.key() == InputConstants.KEY_ESCAPE) {
            if (previewing() != null || previewEmote != null && slot == Slot.EMOTE) { trying = null; focus = null; previewEmote = null; return true; }
            onClose();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (picker.isOpen()) return picker.charTyped(input);
        // Typing anywhere starts a search (as in the Evade menu); a space alone does not.
        if (input.isAllowedChatCharacter() && (kit.isFocused(SEARCH) || input.codepoint() != ' ')) {
            if (!kit.isFocused(SEARCH)) kit.focus(SEARCH, false);
            kit.charTyped(input.codepoint());
            return true;
        }
        return super.charTyped(input);
    }

    @Override
    public void removed() {
        closePicker();
        net.evadeclient.util.Notifications.screenTopInset = -1;
        net.evadeclient.util.Notifications.screenRightInset = -1;
        net.evadeclient.util.Notifications.screenBottomInset = -1;
        super.removed();
    }
}
