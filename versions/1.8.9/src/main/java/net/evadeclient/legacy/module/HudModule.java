package net.evadeclient.legacy.module;

import net.evadeclient.legacy.ui.Gfx;
import net.evadeclient.legacy.ui.Type;

/** A mod that draws a widget on the screen. The position is kept relative to the nearest edges, so it survives resizing. */
public abstract class HudModule extends Module {
    public static final int PANEL = 0xD90E1015, TEXT = 0xFFF4F5F7, DIM = 0xFFB4B8C1;

    /** Anchor per axis: 0 = left/top edge, 1 = middle, 2 = right/bottom edge; and the distance from it. */
    public int anchorX, anchorY;
    public float offX, offY;
    private final int defAX, defAY;
    private final float defX, defY;
    public float width = 10, height = 10;

    public final Setting.Num size = num("Size", 1, 0.5, 2.5, 0.05, "x");
    public final Setting.Bool background = bool("Background", true);
    public final Setting.Colour textColour = colour("Text Colour", TEXT);

    protected HudModule(String name, String description, String icon, boolean on, int ax, int ay, float x, float y) {
        this(name, description, icon, Category.HUD, on, ax, ay, x, y);
    }

    protected HudModule(String name, String description, String icon, Category category, boolean on, int ax, int ay, float x, float y) {
        super(name, description, icon, category, on);
        anchorX = defAX = ax; anchorY = defAY = ay; offX = defX = x; offY = defY = y;
    }

    public void resetPosition() { anchorX = defAX; anchorY = defAY; offX = defX; offY = defY; }

    public boolean moved() { return anchorX != defAX || anchorY != defAY || offX != defX || offY != defY; }

    /** Measure ({@link #width}, {@link #height}) and draw at 0,0. {@code sample}: the HUD layout is open, show example values. */
    protected abstract void draw(boolean sample);
    /** Whether there is anything to show right now. */
    public boolean visible() { return true; }

    public float x(float screenW) { return place(anchorX, offX, screenW, width * size.f()); }
    public float y(float screenH) { return place(anchorY, offY, screenH, height * size.f()); }

    private static float place(int anchor, float off, float screen, float size) {
        float p = anchor == 0 ? off : anchor == 1 ? screen / 2 - size / 2 + off : screen - size - off;
        return Math.max(0, Math.min(Math.max(0, screen - size), p));
    }

    /** Move the top left corner here and pick the nearest anchors. */
    public void moveTo(float x, float y, float screenW, float screenH) {
        float w = width * size.f(), h = height * size.f();
        x = Math.max(0, Math.min(screenW - w, x));
        y = Math.max(0, Math.min(screenH - h, y));
        float cx = x + w / 2, cy = y + h / 2;
        anchorX = cx < screenW / 3 ? 0 : cx > screenW * 2 / 3 ? 2 : 1;
        anchorY = cy < screenH / 3 ? 0 : cy > screenH * 2 / 3 ? 2 : 1;
        offX = anchorX == 0 ? x : anchorX == 1 ? x + w / 2 - screenW / 2 : screenW - w - x;
        offY = anchorY == 0 ? y : anchorY == 1 ? y + h / 2 - screenH / 2 : screenH - h - y;
    }

    public void render(float screenW, float screenH, boolean sample) {
        Gfx.push(x(screenW), y(screenH), size.f());
        draw(sample);
        Gfx.pop();
    }

    protected void panel(float x, float y, float w, float h) { if (background.on()) Gfx.rect(x, y, w, h, 3, PANEL); }

    protected void text(String s, float x, float cy, int color) {
        if (!background.on()) Type.BODY.draw(s, x + 0.5f, cy + 0.5f, 8.5f, 0xB0000000);
        Type.BODY.draw(s, x, cy, 8.5f, color);
    }

    protected float textWidth(String s) { return Type.BODY.width(s, 8.5f); }
    protected int ink() { return textColour.get(); }

    /** A widget of text lines. */
    public abstract static class Text extends HudModule {
        protected Text(String name, String description, String icon, boolean on, int ax, int ay, float x, float y) { super(name, description, icon, on, ax, ay, x, y); }

        protected abstract String[] lines(boolean sample);

        @Override protected void draw(boolean sample) {
            String[] l = lines(sample);
            float w = 0;
            for (String s : l) w = Math.max(w, textWidth(s));
            width = Math.max(24, (float) Math.ceil(w) + 10);
            height = l.length * 10 + 4;
            panel(0, 0, width, height);
            for (int i = 0; i < l.length; i++) {
                float tw = textWidth(l[i]);
                text(l[i], anchorX == 0 ? 5 : anchorX == 1 ? (width - tw) / 2 : width - 5 - tw, 7 + i * 10, ink());
            }
        }
    }
}
