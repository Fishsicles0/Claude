package net.evadeclient.cosmetics;

import net.evadeclient.util.GameUi;
import net.evadeclient.util.Keys;
import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.module.misc.Cosmetics;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;

/**
 * The emote wheel (spec 7.7): eight wedges in a ring (inner radius 70, outer 178 design px) around a glass hub, over a
 * blurred, dimmed world with the HUD hidden. Every slot shows <em>you</em> performing that emote, live. Point at a
 * wedge (dead zone under 40 px from the centre): it grows outward on a playful spring, takes the accent surface and a
 * red edge light exactly on its outer rim, its name appears under the figure, and the hub plays it large. Numbers 1–8
 * are hotkeys. Click, or let go of the wheel key over a wedge, to play: the wedge flashes and the wheel fades out.
 * Laid out in design units like the menu, so it is the same size at GUI 2 and 3 and crisp at 4K.
 */
public final class EmoteWheelScreen extends Screen {
    private static final int SLOTS = 8;
    /** The wedges' corner radius (every glass level draws the same exact sector). */
    private static final float WEDGE_CORNER = 3f;
    private static final float R_IN = 70, R_OUT = 178, R_NUM = R_OUT + 22, CHIP = 18, DEAD = 40, SPAN = 45f, GAP = 2f;
    private static final int DESIGN = 460;
    private static final Identifier WEDGE = Identifier.fromNamespaceAndPath("evade", "textures/gui/hub/wedge.png");
    /** Times the wheel was used this session: the "click or let go" hint shows for the first three. */
    private static int uses;

    private final List<CosmeticItem> emotes = new ArrayList<>();
    private final long opened = System.nanoTime();
    private int hovered = -1;
    private final Motion.Spring[] springs = new Motion.Spring[SLOTS];
    private final Emotes.Playing[] previews = new Emotes.Playing[SLOTS];
    /** Each emote's most expressive moment (seconds): resting wedges hold it, so no two thumbnails look alike. */
    private final float[] peaks = new float[SLOTS];
    private long last = System.nanoTime();
    private final boolean heldAtOpen;
    private boolean hudWas;
    private boolean hudTaken;
    private int picked = -1;
    private long pickedAt;
    private float vs = 1f;
    private double menuPx = 2;

    private EmoteWheelScreen() {
        super(Component.literal("Emotes"));
        for (CosmeticItem i : CosmeticsCatalog.forSlot(Slot.EMOTE)) {
            if (Wardrobe.owns(i.id) && emotes.size() < SLOTS) { emotes.add(i); CosmeticAssets.request(i); }
        }
        for (int i = 0; i < SLOTS; i++) springs[i] = new Motion.Spring(0f);
        for (int i = 0; i < emotes.size(); i++) {
            previews[i] = Emotes.preview(emotes.get(i), Emotes.clock() - i * 0.37);
            peaks[i] = peak(emotes.get(i).emote());
        }
        Cosmetics m = Cosmetics.get();
        Minecraft mc = Minecraft.getInstance();
        heldAtOpen = m != null && m.emoteKey.get() > 0 && mc.getWindow() != null && Keys.keyDown(m.emoteKey.get());
    }

    /**
     * The time at which an emote is furthest from standing (the sum of every part's angles, plus how far the root is
     * turned or moved): its signature pose, the frame a thumbnail should show.
     */
    static float peak(Emotes.Animation a) {
        if (a == null) return 0;
        float best = 0, bestT = 0;
        float[] tmp = new float[3];
        for (int s = 0; s <= 48; s++) {
            float t = a.length * s / 48f, score = 0;
            for (String part : a.parts.keySet()) {
                float[] v = a.sample(part, t, tmp);
                if (v == null) continue;
                float m = Math.abs(v[0]) + Math.abs(v[1]) + Math.abs(v[2]);
                score += part.equals("offset") ? m * 6 : m;
            }
            if (score > best) { best = score; bestT = t; }
        }
        return bestT;
    }

    /** {@code i}'s emote held at its peak (blend done, so the pose is whole). */
    private Emotes.Playing still(int i) {
        Emotes.Playing p = previews[i];
        if (p == null) return null;
        double len = p.anim().length;
        return new Emotes.Playing(p.item(), p.anim(), Emotes.clock() - peaks[i] - len * Math.ceil(1 / len));
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !CosmeticsEngine.allowed()) return;
        mc.setScreen(new EmoteWheelScreen());
    }

    public List<CosmeticItem> emotes() { return emotes; }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        // The HUD steps aside while the wheel is open (given back in removed()).
        // init() runs again on every resize: remember the player's own setting only the first time.
        if (minecraft != null) {
            if (!hudTaken) { hudWas = GameUi.hudHidden(); hudTaken = true; }
            GameUi.setHudHidden(true);
        }
    }

    @Override
    public void removed() {
        if (minecraft != null && hudTaken) GameUi.setHudHidden(hudWas);
        hudTaken = false;
        super.removed();
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        Tokens.refresh();
        super.renderBackground(ctx, mouseX, mouseY, delta); // the world, blurred
        float a = appear() * fadeOut();
        Paint.scrim(ctx, width, height, 0.82f * a);
    }

    private float appear() {
        float a = Motion.standard((System.nanoTime() - opened) / 1e6f / Math.max(1, Motion.duration(Motion.DUR_BASE)));
        return Motion.level() == Motion.Level.OFF ? 1f : Motion.standard(a);
    }

    private float fadeOut() {
        if (picked < 0) return 1f;
        float t = Motion.clamp01((System.currentTimeMillis() - pickedAt) / (float) Math.max(1, Motion.duration(Motion.DUR_FAST + 60)));
        return 1f - Motion.exit(t);
    }

    private static boolean smooth() { return !Theme.square; }

    private void updateScale() {
        if (minecraft == null) return;
        var win = minecraft.getWindow();
        double gs = Math.max(1, win.getGuiScale());
        double fit = Math.min(win.getWidth(), win.getHeight()) / (double) DESIGN;
        double k = Math.min(gs, net.evadeclient.gui.PanelFit.step(fit));
        vs = (float) (k / gs);
        menuPx = k;
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        updateScale();
        var m = ctx.pose();
        m.pushMatrix();
        m.scale(vs, vs);
        UiFont.designG = Math.max(UiFont.MIN_G, Math.min(UiFont.MAX_G, (int) Math.ceil(menuPx - 0.01)));
        try {
            draw(ctx, mouseX / vs, mouseY / vs, width / vs, height / vs);
        } finally {
            UiFont.designG = 0;
            m.popMatrix();
        }
        if (picked >= 0 && fadeOut() <= 0.001f && minecraft != null) {
            int p = picked;
            picked = -2; // only once
            minecraft.schedule(() -> { onClose(); Emotes.play(emotes.get(p)); });
        }
    }

    private void draw(GuiGraphics ctx, float mx, float my, float w, float h) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        var tr = font;
        float cx = w / 2f, cy = h / 2f;
        float a = appear() * Math.max(0, fadeOut());
        float base = Theme.fade;
        Theme.fade = base * a;
        try {
            int n = Math.max(1, emotes.size());
            float step = 360f / SLOTS;
            double dx = mx - cx, dy = my - cy, dist = Math.sqrt(dx * dx + dy * dy);
            if (picked < 0) {
                hovered = -1;
                if (dist > DEAD && !emotes.isEmpty()) {
                    double ang = (Math.toDegrees(Math.atan2(dx, -dy)) + 360 + step / 2) % 360;
                    int i = (int) (ang / step) % SLOTS;
                    hovered = i < emotes.size() ? i : -1;
                }
            }
            if (emotes.isEmpty()) {
                Paint.surface(ctx, cx - 120, cy - 30, cx + 120, cy + 30, 30, Tokens.E4, 0, Float.NaN);
                String s = "No emotes yet: find them in the Wardrobe";
                UiFont.draw(ctx, tr, s, Math.round(cx - UiFont.width(tr, s, Role.BODY, smooth()) / 2f), Math.round(UiFont.centredY(Role.BODY, cy, smooth())),
                        Tokens.N800, Role.BODY, smooth());
                return;
            }
            float ms = (System.nanoTime() - opened) / 1e6f;
            // A soft accent light behind the selected wedge (additive).
            if (hovered >= 0 && Paint.gpu() && Tokens.glows()) {
                double ang = Math.toRadians(hovered * step);
                float gx = cx + (float) Math.sin(ang) * 124, gy = cy - (float) Math.cos(ang) * 124;
                UiShape.glow(ctx, gx - 30, gy - 30, gx + 30, gy + 30, 30, 40, Theme.alpha(Tokens.A600, 0.18f));
            }
            for (int i = 0; i < SLOTS; i++) {
                boolean has = i < emotes.size();
                float t = Motion.spring(springs[i], i == hovered ? 1f : 0f, Motion.PLAYFUL, dt);
                // Open: each wedge scales 0.9 → 1, 12 ms after the one before it, clockwise.
                float in = Motion.level() == Motion.Level.FULL ? Motion.standard(Motion.clamp01((ms - i * 12) / Motion.DUR_BASE)) : 1f;
                float flash = picked == i || (picked == -2 && i == hovered) ? 1f : 0f;
                float grow = (R_OUT + 8 * t) / R_OUT * (0.9f + 0.1f * in);
                int fill = has ? Theme.lerpColor(Theme.alpha(Tokens.N300, 0.84f), Theme.alpha(Tokens.ACCENT_SURFACE, 0.96f), Math.max(t, flash))
                        : Theme.alpha(Tokens.N200, 0.5f);
                // Evade Glass wedges (the signature use): each wedge is a slab of glass refracting the live world;
                // the hovered one grows, warms toward the accent and its specular brightens. Off: the solid wedge.
                float lift = Math.max(t, flash);
                int gt = has ? Theme.alpha(Theme.lerpColor(Tokens.N150, Tokens.A900, 0.55f * lift), 0.62f + 0.12f * lift)
                        : Theme.alpha(Tokens.N100, 0.50f);
                // One exact geometry for every level: the annular sector R_IN..R_OUT (x grow), SPAN - GAP wide, corners
                // rounded 3. Glass only works inside it; Off draws the same sector solid (the texture without a shader).
                // The hovered wedge grows outward only: its inner edge stays concentric with the hub.
                float rIn = R_IN * (0.9f + 0.1f * in);
                if (!Paint.glassSector(ctx, cx, cy, rIn, R_OUT * grow, i * step, SPAN - GAP, WEDGE_CORNER,
                        net.evadeclient.gui.kit.GlassStyle.CARD, gt, lift, mx, my)) {
                    if (Paint.gpu()) Paint.sector(ctx, cx, cy, rIn, R_OUT * grow, i * step, SPAN - GAP, WEDGE_CORNER, fill);
                    else wedge(ctx, cx, cy, i * step, grow, fill);
                }
                if (has && (t > 0.02f || flash > 0)) {
                    // The red edge light sits exactly on the outer rim.
                    // Along the whole outer arc (start + 2 deg to end - 2 deg: just clear of the rounded corners), 1 dpx inside the rim, 2 dpx thick.
                    float dpx = 1f / Theme.deviceScale(ctx);
                    if (Paint.gpu()) UiShape.arc(ctx, cx, cy, R_OUT * grow - dpx, 2f * dpx, i * step - (SPAN - GAP) / 2f + 2f, SPAN - GAP - 4f,
                            Theme.alpha(Tokens.A500, Math.max(t, flash)));
                }
                // The number chip just outside the rim, on one fixed radius (CRITIQUE6: the hovered chip popped out);
                // it still clears the hovered wedge, which grows 8 past R_OUT.
                double ang = Math.toRadians(i * step);
                float nx = cx + (float) Math.sin(ang) * R_NUM, ny = cy - (float) Math.cos(ang) * R_NUM;
                if (has) {
                    // An 18 dp chip, 22 outside the rim: neutral, the hovered one on the accent surface.
                    // Opaque, with a faint rim, so the number reads over bright ground as well as sky (CRITIQUE14).
                    Paint.circle(ctx, nx, ny, CHIP, (i == hovered ? Tokens.ACCENT_SURFACE : Tokens.N300) | 0xFF000000);
                    Paint.ring(ctx, nx - CHIP / 2f, ny - CHIP / 2f, nx + CHIP / 2f, ny + CHIP / 2f, CHIP / 2f, Theme.alpha(0xFFFFFFFF, 0.10f), 1);
                    String num = String.valueOf(i + 1);
                    UiFont.draw(ctx, tr, num, Math.round(nx - UiFont.width(tr, num, Role.TINY, smooth()) / 2f), Math.round(UiFont.centredY(Role.TINY, ny, smooth())),
                            i == hovered ? Tokens.N950 : Tokens.N900, Role.TINY, smooth());
                }
                if (!has) continue;
                // You, doing the emote, in the wedge.
                float r = (R_IN + R_OUT) / 2f * grow;
                float fx = cx + (float) Math.sin(ang) * r, fy = cy - (float) Math.cos(ang) * r;
                float bw = 58 * (1 + 0.12f * t), bh = 74 * (1 + 0.12f * t);
                if (minecraft != null && minecraft.player != null && a > 0.05f) {
                    // Resting wedges hold the emote's peak pose; the hovered one plays it.
                    WardrobePreview.draw(ctx, Wardrobe.renderLoadout(), i == hovered ? previews[i] : still(i), 22, -2, (System.nanoTime() - opened) / 1e9f,
                            Math.round((fx - bw / 2) * vs), Math.round((fy - bh / 2 - 4) * vs), Math.round((fx + bw / 2) * vs), Math.round((fy + bh / 2 - 4) * vs));
                } else {
                    Identifier thumb = CosmeticAssets.thumb(emotes.get(i));
                    int s = Math.round(bw);
                    if (thumb != null) ctx.blit(RenderPipelines.GUI_TEXTURED, thumb, Math.round(fx - s / 2f), Math.round(fy - s / 2f), 0, 0, s, s, 128, 128, 128, 128, Theme.fa(0xFFFFFFFF));
                }
                // No label in the wedge: the name shows once, in the hub.
            }
            // The hub: glass, with the chosen emote large.
            float hub = R_IN - 8;
            if (net.evadeclient.render.ui.Glass.on())
                Paint.glass(ctx, cx - hub, cy - hub, cx + hub, cy + hub, hub, net.evadeclient.gui.kit.GlassStyle.CARD, 0, mx, my, 0, 0);
            else Paint.surface(ctx, cx - hub, cy - hub, cx + hub, cy + hub, hub, Tokens.E4, 0, Float.NaN);
            CosmeticItem sel = hovered >= 0 ? emotes.get(hovered) : null;
            if (sel != null) {
                // The chosen emote, large, on you.
                if (minecraft != null && minecraft.player != null && a > 0.05f)
                    WardrobePreview.draw(ctx, Wardrobe.renderLoadout(), previews[hovered], 22, -2, (System.nanoTime() - opened) / 1e9f,
                            Math.round((cx - 32) * vs), Math.round((cy - 56) * vs), Math.round((cx + 32) * vs), Math.round((cy + 14) * vs));
                String name = sel.name;
                int nw = UiFont.width(tr, name, Role.STRONG, smooth());
                UiFont.draw(ctx, tr, name, Math.round(cx - nw / 2f), Math.round(UiFont.centredY(Role.STRONG, cy + 24, smooth())), Tokens.N950, Role.STRONG, smooth());
                if (uses < 3) {
                    String hint = "Click or let go";
                    int hw = UiFont.width(tr, hint, Role.TINY, smooth());
                    UiFont.draw(ctx, tr, hint, Math.round(cx - hw / 2f), Math.round(UiFont.centredY(Role.TINY, cy + 36, smooth())), Tokens.N700, Role.TINY, smooth());
                }
            } else {
                String s = "Emotes";
                int sw = UiFont.width(tr, s, Role.STRONG, smooth());
                UiFont.draw(ctx, tr, s, Math.round(cx - sw / 2f), Math.round(UiFont.centredY(Role.STRONG, cy - 4, smooth())), Tokens.N900, Role.STRONG, smooth());
                String hint = "Point · 1–" + emotes.size();
                int hw = UiFont.width(tr, hint, Role.SMALL, smooth());
                UiFont.draw(ctx, tr, hint, Math.round(cx - hw / 2f), Math.round(UiFont.centredY(Role.SMALL, cy + 10, smooth())), Tokens.N700, Role.SMALL, smooth());
            }
        } finally {
            Theme.fade = base;
        }
    }

    /**
     * One wedge at {@code deg} (0 = up, clockwise), scaled by {@code grow} about the centre, tinted {@code fill}: the
     * shared anti-aliased wedge mask (textures/gui/hub/wedge.png), rotated. The glass material for the wedges is a kit
     * job; this is the layout and the fallback.
     */
    private void wedge(GuiGraphics ctx, float cx, float cy, float deg, float grow, int fill) {
        float size = 2 * 184 * grow;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(cx, cy);
            m.rotate((float) Math.toRadians(deg));
            ctx.blit(RenderPipelines.GUI_TEXTURED, WEDGE, Math.round(-size / 2), Math.round(-size / 2), 0, 0,
                    Math.round(size), Math.round(size), 1024, 1024, 1024, 1024, Theme.fa(fill));
        } finally {
            m.popMatrix();
        }
    }

    @Override
    public void tick() {
        Cosmetics m = Cosmetics.get();
        if (m == null || minecraft == null || picked != -1) return;
        int key = m.emoteKey.get();
        if (heldAtOpen && key > 0 && !Keys.keyDown(key) && (System.nanoTime() - opened) > 2.5e8 && hovered >= 0) pick(hovered);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (picked != -1) return true;
        if (hovered >= 0) { pick(hovered); return true; }
        onClose();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int k = input.key();
        if (picked == -1 && k >= InputConstants.KEY_1 && k <= InputConstants.KEY_8 && k - InputConstants.KEY_1 < emotes.size()) { pick(k - InputConstants.KEY_1); return true; }
        return super.keyPressed(input);
    }

    /** Plays emote {@code i} of the wheel: its wedge flashes, the wheel fades out (dur.fast), then it plays. */
    public void pick(int i) {
        if (i < 0 || i >= emotes.size()) return;
        uses++;
        if (Motion.level() == Motion.Level.OFF || minecraft == null) {
            CosmeticItem e = emotes.get(i);
            onClose();
            Emotes.play(e);
            return;
        }
        hovered = i;
        picked = i;
        pickedAt = System.currentTimeMillis();
    }
}
