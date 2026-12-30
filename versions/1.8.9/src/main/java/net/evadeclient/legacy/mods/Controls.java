package net.evadeclient.legacy.mods;

import com.mojang.blaze3d.platform.GlStateManager;
import net.evadeclient.legacy.module.Module;
import net.evadeclient.legacy.module.Setting;
import net.evadeclient.legacy.ui.Gfx;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Box;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import java.util.Locale;

/** Camera, aim and view mods. */
public final class Controls {
    private Controls() {}

    public static final class Zoom extends Module {
        private final Setting.Key key = key("Zoom Key", Keyboard.KEY_Z);
        private final Setting.Num level = num("Zoom Level", 4, 1.5, 20, 0.5, "x");
        private final Setting.Bool scroll = bool("Scroll To Zoom", true), smooth = bool("Smooth", true), slow = bool("Slower Mouse While Zoomed", true);
        private final Setting.Bool cinematic = bool("Cinematic Camera", false);
        private double extra = 1, now = 1;
        private long last;
        private boolean active, cinematicBefore;
        public Zoom() { super("Zoom", "Hold a key to zoom in.", "zoom_in", Category.CONTROLS, true); }

        public boolean active() { return on() && mc.currentScreen == null && key.down(); }

        /** Called once per frame; returns how much closer the view is. */
        public double frame() {
            boolean a = active();
            if (a != active) {
                active = a;
                if (cinematic.on()) {
                    if (a) { cinematicBefore = mc.options.smoothCameraEnabled; mc.options.smoothCameraEnabled = true; } else mc.options.smoothCameraEnabled = cinematicBefore;
                }
                if (a) extra = 1;
            }
            long t = System.nanoTime();
            double dt = Math.min(0.25, (t - last) / 1e9), target = a ? Math.max(1.1, Math.min(60, level.get() * extra)) : 1;
            last = t;
            now = smooth.on() ? now + (target - now) * (1 - Math.exp(-dt * 16)) : target;
            if (Math.abs(now - target) < 0.002) now = target;
            return now;
        }

        public double amount() { return now; }
        public boolean scroll(int amount) {
            if (!active() || !scroll.on()) return false;
            extra = Math.max(0.3, Math.min(12, extra * (amount > 0 ? 1.15 : 1 / 1.15)));
            return true;
        }
        /** The game cubes (sensitivity * 0.6 + 0.2), so slow the result by the zoom, not the slider. */
        public float sensitivity(float s) { return !slow.on() || now <= 1.001 ? s : (float) (((s * 0.6 + 0.2) / Math.cbrt(now) - 0.2) / 0.6); }
    }

    public static final class Freelook extends Module {
        private static final String[] FORBIDDEN = {"hypixel.net", "playhive.com"};
        private final Setting.Key key = key("Freelook Key", Keyboard.KEY_LMENU);
        private final Setting.Bool invert = bool("Invert Pitch", false);
        public float yaw, pitch;
        private boolean active;
        private int before;
        public Freelook() { super("Freelook", "Look around without turning. Disabled on servers that forbid it.", "nav/visuals", Category.CONTROLS, false); }

        public static boolean forbidden(String address) {
            if (address == null) return false;
            String a = address.toLowerCase(Locale.ROOT).replaceAll(":\\d+$", "").replaceAll("\\.+$", "");
            for (String f : FORBIDDEN) if (a.equals(f) || a.endsWith("." + f)) return true;
            return false;
        }

        public boolean active() { return active; }

        public void frame() {
            boolean a = on() && mc.player != null && mc.currentScreen == null && key.down() && !(mc.getCurrentServerEntry() != null && forbidden(mc.getCurrentServerEntry().address));
            if (a == active) return;
            active = a;
            if (a) {
                yaw = mc.player.yaw; pitch = mc.player.pitch;
                before = mc.options.perspective;
                mc.options.perspective = 1;
            } else mc.options.perspective = before;
        }

        public void turn(float dx, float dy) {
            yaw += dx * 0.15f;
            pitch = Math.max(-90, Math.min(90, pitch - dy * 0.15f * (invert.on() ? -1 : 1)));
        }
    }

    public static final class Crosshair extends Module {
        private final Setting.Mode style = mode("Style", "Cross", "Cross + Dot", "Dot", "Circle", "T Shape");
        private final Setting.Colour colour = colour("Colour", 0xFFFFFFFF), target = colour("Target Colour", 0xFFE11D2E);
        private final Setting.Bool highlight = bool("Highlight Targets", true), outline = bool("Outline", true), third = bool("Show In 3rd Person", false);
        private final Setting.Num size = num("Size", 5, 1, 15, 0.5, ""), gap = num("Gap", 2, 0, 10, 0.5, ""), thick = num("Thickness", 1, 0.5, 4, 0.5, "");
        public Crosshair() { super("Crosshair", "Custom crosshair.", "nav/controls", Category.CONTROLS, false); }

        public void draw(float cx, float cy) {
            if (mc.options.perspective != 0 && !third.on()) return;
            draw(cx, cy, highlight.on() && mc.targetedEntity instanceof LivingEntity ? target.get() : colour.get());
        }

        public void draw(float cx, float cy, int c) {
            if (outline.on()) shape(cx, cy, 0.5f, Gfx.alpha(0xC0000000, (c >>> 24) / 255f));
            shape(cx, cy, 0, c);
        }

        private void shape(float cx, float cy, float o, int c) {
            float t = thick.f(), s = size.f(), g = gap.f();
            if (style.is("Circle")) { Gfx.ring(cx, cy, s + o, t + o * 2, c); return; }
            if (style.is("Dot")) { Gfx.rect(cx - t - o, cy - t - o, (t + o) * 2, (t + o) * 2, o == 0 ? t : t + o, c); return; }
            if (style.is("Cross + Dot")) Gfx.rect(cx - t / 2 - o, cy - t / 2 - o, t + o * 2, t + o * 2, 0, c);
            Gfx.rect(cx - g - s - o, cy - t / 2 - o, s + o * 2, t + o * 2, 0, c);
            Gfx.rect(cx + g - o, cy - t / 2 - o, s + o * 2, t + o * 2, 0, c);
            Gfx.rect(cx - t / 2 - o, cy + g - o, t + o * 2, s + o * 2, 0, c);
            if (!style.is("T Shape")) Gfx.rect(cx - t / 2 - o, cy - g - s - o, t + o * 2, s + o * 2, 0, c);
        }
    }

    public static final class FovChanger extends Module {
        public final Setting.Num effect = num("Speed & Sprint Effect", 0, 0, 100, 5, "%");
        public final Setting.Bool bow = bool("Keep Bow Zoom", true);
        public FovChanger() { super("FOV Changer", "Sets how much speed, sprinting and items change your FOV.", "fov", Category.CONTROLS, false); }
        /** {@code m}: the game's multiplier (1 = no change). */
        public float adjust(float m) {
            if (bow.on() && mc.player != null && mc.player.isUsingItem() && m < 1) return m;
            return 1 + (m - 1) * effect.f() / 100;
        }
    }

    public static final class BlockOutline extends Module {
        private final Setting.Colour colour = colour("Colour", 0xFFE11D2E);
        private final Setting.Num width = num("Line Width", 2, 1, 8, 0.5, ""), fill = num("Fill", 0, 0, 60, 5, "%");
        public BlockOutline() { super("Block Outline", "Custom block selection outline.", "cube", Category.CONTROLS, false); }

        public void draw(Box box) {
            GlStateManager.enableBlend();
            GlStateManager.blendFuncSeparate(770, 771, 1, 0);
            GlStateManager.disableTexture();
            GlStateManager.depthMask(false);
            int c = colour.get();
            GL11.glLineWidth(width.f());
            GlStateManager.color((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
            WorldRenderer.drawBox(box);
            if (fill.get() > 0) Visuals.fillBox(box, Gfx.alpha(c, fill.f() / 100));
            GL11.glLineWidth(1);
            GlStateManager.depthMask(true);
            GlStateManager.enableTexture();
            GlStateManager.disableBlend();
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    public static final class TimeChanger extends Module {
        private final Setting.Mode time = mode("Time", "Day", "Sunset", "Night", "Sunrise", "Custom");
        private final Setting.Num hour = num("Custom Hour", 12, 0, 23.5, 0.5, " h");
        public TimeChanger() { super("Time Changer", "Change the time of day you see. The server\u2019s time is untouched.", "clock", Category.CONTROLS, false); }
        public long time() { return time.is("Day") ? 6000 : time.is("Sunset") ? 12700 : time.is("Night") ? 18000 : time.is("Sunrise") ? 23300 : (long) ((hour.get() + 18) % 24 * 1000); }
    }

    public static final class WeatherChanger extends Module {
        private final Setting.Mode weather = mode("Weather", "Clear", "Rain", "Thunder");
        public WeatherChanger() { super("Weather Changer", "Change the weather you see. The server\u2019s weather is untouched.", "cloud", Category.CONTROLS, false); }
        public float rain() { return weather.is("Clear") ? 0 : 1; }
        public float thunder() { return weather.is("Thunder") ? 1 : 0; }
    }

    public static final class NoHurtCam extends Module {
        public final Setting.Num shake = num("Shake", 0, 0, 100, 5, "%");
        public NoHurtCam() { super("No Hurt Cam", "Removes or softens the screen shake when hit.", "heart", Category.CONTROLS, false); }
    }

    public static final class Performance extends Module {
        public final Setting.Bool idle = bool("Idle Frame Cap", true);
        public final Setting.Num idleFps = num("Idle FPS", 20, 5, 60, 5, "");
        public final Setting.Num entities = num("Entity Distance", 100, 25, 100, 5, "%"), nametags = num("Name Tag Distance", 64, 8, 64, 4, " blocks");
        public final Setting.Bool hideStands = bool("Hide Far Armour Stands", true), hideStuck = bool("Hide Arrows In Players", false);
        public Performance() { super("Performance", "Draws less of what you can\u2019t see well, and rests while the window is in the background.", "gauge", Category.CONTROLS, true); }
    }

    public static Module[] all() {
        return new Module[] {new Zoom(), new Huds.ToggleSprint(), new Crosshair(), new Freelook(), new FovChanger(), new BlockOutline(), new TimeChanger(), new WeatherChanger(), new NoHurtCam(), new Performance()};
    }
}
