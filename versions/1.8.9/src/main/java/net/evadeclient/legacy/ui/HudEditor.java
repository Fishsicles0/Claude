package net.evadeclient.legacy.ui;

import net.evadeclient.legacy.Evade;
import net.evadeclient.legacy.module.HudModule;
import net.evadeclient.legacy.module.Module;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Drag widgets where you want them; the wheel resizes the one under the mouse and right click opens its options. */
public final class HudEditor extends Screen {
    private final Screen parent;
    private HudModule dragging, hovered;
    private float grabX, grabY, guideX = -1, guideY = -1;

    public HudEditor(Screen parent) { this.parent = parent; }

    @Override public boolean shouldPauseGame() { return false; }
    @Override public void removed() { if (Evade.config != null) Evade.config.save(); }

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        net.minecraft.client.util.Window win = new net.minecraft.client.util.Window(client);
        float base = win.getScaleFactor(), w = client.width / base, h = client.height / base;
        float mx = Mouse.getX() / base, my = (client.height - Mouse.getY() - 1) / base;
        Gfx.begin(base);
        Gfx.rect(0, 0, w + 1, h + 1, 0, client.world == null ? 0xFF07080B : 0x59040507);
        if (dragging != null) {
            if (Mouse.isButtonDown(0)) drag(mx, my, w, h);
            else { dragging = null; guideX = guideY = -1; }
        }
        if (guideX >= 0) Gfx.rect(guideX, 0, 0.5f, h, 0, 0xFFE11D2E);
        if (guideY >= 0) Gfx.rect(0, guideY, w, 0.5f, 0, 0xFFE11D2E);
        HudModule over = null;
        for (Module m : Evade.MODULES) {
            if (!m.on() || !(m instanceof HudModule)) continue;
            HudModule q = (HudModule) m;
            q.render(w, h, true);
            if (contains(q, mx, my, w, h)) over = q;
        }
        hovered = dragging != null ? dragging : over;
        for (Module m : Evade.MODULES) {
            if (!m.on() || !(m instanceof HudModule)) continue;
            HudModule q = (HudModule) m;
            float s = q.size.f();
            Gfx.rect(q.x(w) - 1, q.y(h) - 1, q.width * s + 2, q.height * s + 2, 3.5f, q == hovered ? 0x14FFFFFF : 0, q == hovered ? 0xFFE11D2E : 0x60FFFFFF);
        }
        if (hovered != null) {
            String t = hovered.name + "  " + hovered.size.text();
            float tw = Type.BODY.width(t, 7.5f) + 10, x = Math.max(2, Math.min(w - tw - 2, hovered.x(w))), y = hovered.y(h) - 16;
            if (y < 2) y = hovered.y(h) + hovered.height * hovered.size.f() + 4;
            Gfx.rect(x, y, tw, 13, 3, 0xF50E1015, 0xFF2E323B);
            Type.BODY.draw(t, x + 5, y + 6.5f, 7.5f, 0xFFF4F5F7);
        }
        String help = "Drag to move  \u00b7  Scroll to resize  \u00b7  Right click for options";
        float hw = Type.BODY.width(help, 8) + 24, bw = 54, tot = hw + bw + 8, x = (w - tot) / 2, y = h * 0.7f;
        Gfx.shadow(x, y + 3, tot, 28, 9, 10, 0x80000000);
        Gfx.rect(x, y, tot, 28, 9, 0xF50E1015, 0xFF2E323B);
        Type.BODY.draw(help, x + 12, y + 14, 8, 0xFFB4B8C1);
        boolean o = done(mx, my, w, h);
        Gfx.rect(x + hw, y + 5, bw, 18, 5, o ? 0xFFF42A3D : 0xFFE11D2E);
        Type.BODY.centered("Done", x + hw + bw / 2, y + 14, 8.5f, 0xFFFFFFFF);
        doneX = x + hw; doneY = y + 5;
        Gfx.end();
    }

    private float doneX, doneY;
    private boolean done(float mx, float my, float w, float h) { return mx >= doneX && my >= doneY && mx < doneX + 54 && my < doneY + 18; }

    private static boolean contains(HudModule q, float mx, float my, float w, float h) {
        float s = q.size.f(), x = q.x(w), y = q.y(h);
        return mx >= x - 1 && my >= y - 1 && mx < x + q.width * s + 1 && my < y + q.height * s + 1;
    }

    /** Follow the mouse, snapping to the screen's edges and middle and to the other widgets' edges. */
    private void drag(float mx, float my, float w, float h) {
        float s = dragging.size.f(), x = mx - grabX, y = my - grabY, dw = dragging.width * s, dh = dragging.height * s;
        guideX = guideY = -1;
        if (!hasShiftDown()) {
            float bx = 4, by = 4;
            float[][] xs = {{6, 0}, {w / 2, 0.5f}, {w - 6, 1}}, ys = {{6, 0}, {h / 2, 0.5f}, {h - 6, 1}};
            float sx = x, sy = y;
            for (float[] g : xs) { float d = Math.abs(x + dw * g[1] - g[0]); if (d < bx) { bx = d; sx = g[0] - dw * g[1]; guideX = g[0]; } }
            for (float[] g : ys) { float d = Math.abs(y + dh * g[1] - g[0]); if (d < by) { by = d; sy = g[0] - dh * g[1]; guideY = g[0]; } }
            for (Module m : Evade.MODULES) {
                if (m == dragging || !m.on() || !(m instanceof HudModule)) continue;
                HudModule q = (HudModule) m;
                float qs = q.size.f(), qx = q.x(w), qy = q.y(h), qr = qx + q.width * qs, qb = qy + q.height * qs;
                float[] xc = {qx, qr - dw, qr + 3, qx - 3 - dw}, yc = {qy, qb - dh, qb + 3, qy - 3 - dh};
                for (float c : xc) if (Math.abs(x - c) < bx) { bx = Math.abs(x - c); sx = c; guideX = c == xc[1] ? qr : qx; }
                for (float c : yc) if (Math.abs(y - c) < by) { by = Math.abs(y - c); sy = c; guideY = c == yc[1] ? qb : qy; }
            }
            x = sx; y = sy;
        }
        dragging.moveTo(x, y, w, h);
    }

    @Override
    protected void mouseClicked(int a, int b, int button) {
        net.minecraft.client.util.Window win = new net.minecraft.client.util.Window(client);
        float base = win.getScaleFactor(), w = client.width / base, h = client.height / base, mx = Mouse.getEventX() / base, my = (client.height - Mouse.getEventY() - 1) / base;
        if (button == 0 && done(mx, my, w, h)) { client.setScreen(parent); return; }
        for (int i = Evade.MODULES.size() - 1; i >= 0; i--) {
            Module m = Evade.MODULES.get(i);
            if (!m.on() || !(m instanceof HudModule) || !contains((HudModule) m, mx, my, w, h)) continue;
            HudModule q = (HudModule) m;
            if (button == 1) { client.setScreen(new EvadeMenu(this).show(q)); return; }
            if (button != 0) return;
            dragging = q;
            grabX = mx - q.x(w); grabY = my - q.y(h);
            return;
        }
    }

    @Override
    public void handleMouse() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && hovered != null) {
            net.minecraft.client.util.Window win = new net.minecraft.client.util.Window(client);
            float base = win.getScaleFactor(), w = client.width / base, h = client.height / base, x = hovered.x(w), y = hovered.y(h);
            hovered.size.set(hovered.size.get() + (wheel > 0 ? 0.05 : -0.05));
            if (dragging == null) hovered.moveTo(x, y, w, h);
        }
        super.handleMouse();
    }

    @Override protected void keyPressed(char c, int code) { if (code == Keyboard.KEY_ESCAPE) client.setScreen(parent); }
}
