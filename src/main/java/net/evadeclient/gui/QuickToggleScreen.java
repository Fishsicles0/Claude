package net.evadeclient.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.config.MenuState;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.menu.ModuleIcons;
import net.evadeclient.module.Module;
import net.evadeclient.module.misc.QuickToggles;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Keys;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.ServerRules;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The quick toggle wheel: your first eight pinned mods in a ring, so you can switch one without opening the menu.
 * Hold the Quick Toggles key, point at a mod and let go (or click, or press 1–8). Each wedge shows the mod's icon,
 * lit in the accent while it is on; the hub names the one you point at and what pressing it will do. The game keeps
 * running behind it (it never pauses), and a server that switches a mod off shows it as unavailable.
 * Same geometry and motion as the emote wheel, laid out in design units so it is the same size at every GUI scale.
 */
public final class QuickToggleScreen extends Screen {
    public static final int SLOTS = 8;
    private static final float R_IN = 62, R_OUT = 160, R_NUM = R_OUT + 20, CHIP = 18, DEAD = 36, SPAN = 45f, GAP = 2f, CORNER = 3f;
    private static final int DESIGN = 420;

    private final List<Module> mods = new ArrayList<>();
    private final Motion.Spring[] springs = new Motion.Spring[SLOTS];
    private final long opened = System.nanoTime();
    private final boolean heldAtOpen;
    private long last = System.nanoTime();
    private int hovered = -1;
    private boolean done;
    private float vs = 1f;
    private double menuPx = 2;

    private QuickToggleScreen() {
        super(Component.literal("Quick toggles"));
        mods.addAll(MenuState.pinnedModules());
        while (mods.size() > SLOTS) mods.remove(mods.size() - 1);
        for (int i = 0; i < SLOTS; i++) springs[i] = new Motion.Spring(0f);
        QuickToggles q = EvadeClient.modules.get(QuickToggles.class);
        heldAtOpen = q != null && q.wheelKey.get() != Keys.NONE && Keys.keyDown(q.wheelKey.get());
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        mc.setScreen(new QuickToggleScreen());
    }

    /** The mods on the wheel, in wedge order (tests). */
    public List<Module> mods() { return mods; }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        Tokens.refresh();
        // No blur: the world stays sharp behind a quick action, only dimmed.
        Paint.scrim(ctx, width, height, 0.55f * appear());
    }

    private float appear() {
        float a = Motion.standard((System.nanoTime() - opened) / 1e6f / Math.max(1, Motion.duration(Motion.DUR_FAST)));
        return Motion.level() == Motion.Level.OFF ? 1f : Motion.standard(a);
    }

    private static boolean smooth() { return !Theme.square; }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        if (minecraft == null) return;
        var win = minecraft.getWindow();
        double gs = Math.max(1, win.getGuiScale());
        double fit = Math.min(win.getWidth(), win.getHeight()) / (double) DESIGN;
        double k = fit >= 1 ? Math.min(gs, Math.floor(fit)) : fit;
        vs = (float) (k / gs);
        menuPx = k;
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
    }

    private void text(GuiGraphics ctx, String s, float cx, float cy, int color, Role r) {
        int w = UiFont.width(font, s, r, smooth());
        UiFont.draw(ctx, font, s, Math.round(cx - w / 2f), Math.round(UiFont.centredY(r, cy, smooth())), color, r, smooth());
    }

    private void draw(GuiGraphics ctx, float mx, float my, float w, float h) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        float cx = w / 2f, cy = h / 2f, a = appear();
        float base = Theme.fade;
        Theme.fade = base * a;
        try {
            if (mods.isEmpty()) {
                Paint.surface(ctx, cx - 150, cy - 30, cx + 150, cy + 30, 30, Tokens.E4, 0, Float.NaN);
                text(ctx, "No quick toggles yet", cx, cy - 8, Tokens.N950, Role.STRONG);
                text(ctx, "Pin mods in the Evade menu (the star) to put them here", cx, cy + 9, Tokens.N700, Role.SMALL);
                return;
            }
            float step = 360f / SLOTS;
            double dx = mx - cx, dy = my - cy;
            hovered = -1;
            if (Math.sqrt(dx * dx + dy * dy) > DEAD) {
                double ang = (Math.toDegrees(Math.atan2(dx, -dy)) + 360 + step / 2) % 360;
                int i = (int) (ang / step) % SLOTS;
                hovered = i < mods.size() ? i : -1;
            }
            for (int i = 0; i < SLOTS; i++) {
                boolean has = i < mods.size();
                Module mod = has ? mods.get(i) : null;
                boolean on = has && mod.isEnabled(), blocked = has && ServerRules.isDisabled(mod);
                float t = Motion.spring(springs[i], i == hovered ? 1f : 0f, Motion.PLAYFUL, dt);
                float grow = (R_OUT + 8 * t) / R_OUT;
                int fill = !has ? Theme.alpha(Tokens.N200, 0.45f)
                        : Theme.lerpColor(on ? Theme.alpha(Tokens.A900, 0.85f) : Theme.alpha(Tokens.N300, 0.86f), Theme.alpha(Tokens.ACCENT_SURFACE, 0.96f), t);
                if (Paint.gpu()) Paint.sector(ctx, cx, cy, R_IN, R_OUT * grow, i * step, SPAN - GAP, CORNER, fill);
                if (!has) continue;
                float dpx = 1f / Theme.deviceScale(ctx);
                if (Paint.gpu() && (on || t > 0.02f))
                    UiShape.arc(ctx, cx, cy, R_OUT * grow - dpx, 2f * dpx, i * step - (SPAN - GAP) / 2f + 2f, SPAN - GAP - 4f,
                            Theme.alpha(Tokens.A500, Math.max(on ? 0.8f : 0f, t)));
                double ang = Math.toRadians(i * step);
                float r = (R_IN + R_OUT) / 2f * grow;
                float fx = cx + (float) Math.sin(ang) * r, fy = cy - (float) Math.cos(ang) * r;
                int icon = Math.round(22 * (1 + 0.1f * t));
                int col = blocked ? Tokens.N500 : on ? Tokens.A400 : Theme.lerpColor(Tokens.N800, Tokens.N950, t);
                ModuleIcons.draw(ctx, mod, Math.round(fx - icon / 2f), Math.round(fy - icon / 2f - 14), icon, col);
                // Name under the icon (icons alone are guesswork), then the state.
                String name = mod.getName();
                while (name.length() > 4 && UiFont.width(font, name, Role.TINY, smooth()) > 78) name = name.substring(0, name.length() - 2) + "…";
                text(ctx, name, fx, fy + 6, Theme.lerpColor(Tokens.N900, Tokens.N950, t), Role.TINY);
                String state = blocked ? "Blocked" : on ? "On" : "Off";
                text(ctx, state, fx, fy + 18, blocked ? Tokens.N600 : on ? Tokens.A400 : Tokens.N700, Role.TINY);
                // The number chip just outside the rim (1–8 are hotkeys).
                float nx = cx + (float) Math.sin(ang) * R_NUM, ny = cy - (float) Math.cos(ang) * R_NUM;
                Paint.circle(ctx, nx, ny, CHIP, (i == hovered ? Tokens.ACCENT_SURFACE : Tokens.N300) | 0xFF000000);
                text(ctx, String.valueOf(i + 1), nx, ny, i == hovered ? Tokens.N950 : Tokens.N900, Role.TINY);
            }
            // The hub: what you point at and what letting go will do.
            float hub = R_IN - 8;
            Paint.surface(ctx, cx - hub, cy - hub, cx + hub, cy + hub, hub, Tokens.E4, 0, Float.NaN);
            if (hovered >= 0) {
                Module sel = mods.get(hovered);
                String name = sel.getName();
                int maxW = Math.round(hub * 2 - 12);
                while (name.length() > 4 && UiFont.width(font, name, Role.STRONG, smooth()) > maxW) name = name.substring(0, name.length() - 2) + "…";
                text(ctx, name, cx, cy - 6, Tokens.N950, Role.STRONG);
                String what = ServerRules.isDisabled(sel) ? "Off on this server" : sel.isEnabled() ? "Let go: turn off" : "Let go: turn on";
                text(ctx, what, cx, cy + 9, Tokens.N700, Role.TINY);
            } else {
                text(ctx, "Quick toggles", cx, cy - 6, Tokens.N900, Role.STRONG);
                text(ctx, "Point · 1–" + mods.size(), cx, cy + 9, Tokens.N700, Role.TINY);
            }
        } finally {
            Theme.fade = base;
        }
    }

    @Override
    public void tick() {
        QuickToggles q = EvadeClient.modules.get(QuickToggles.class);
        if (q == null || done) return;
        int key = q.wheelKey.get();
        // Let go of the key: switch what you point at (or just close when pointing at nothing).
        if (heldAtOpen && key != Keys.NONE && !Keys.keyDown(key) && (System.nanoTime() - opened) > 1.5e8) {
            if (hovered >= 0) pick(hovered);
            else onClose();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (hovered >= 0) pick(hovered);
        else onClose();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int k = input.key();
        if (k >= InputConstants.KEY_1 && k <= InputConstants.KEY_8 && k - InputConstants.KEY_1 < mods.size()) { pick(k - InputConstants.KEY_1); return true; }
        return super.keyPressed(input);
    }

    /** Switch mod {@code i} on or off, say so in a toast, and close the wheel. */
    public void pick(int i) {
        if (done || i < 0 || i >= mods.size()) return;
        done = true;
        Module m = mods.get(i);
        onClose();
        if (ServerRules.isDisabled(m)) {
            Notifications.push(m.getName(), "Switched off by this server", false);
            return;
        }
        m.toggle();
        EvadeClient.config.save();
        Notifications.push(m.getName(), m.isEnabled() ? "On" : "Off", m.isEnabled());
    }
}
