package net.evadeclient.older;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** The frame rate limit in use; this version has no tracker of its own for idle players and minimised windows. */
public final class FrameLimit {
    private FrameLimit() {}

    private static long lastInput = Util.getMillis();
    private static int now;

    public static void used() { lastInput = Util.getMillis(); }
    public static long idleMs() { return Util.getMillis() - lastInput; }
    /** Test hook: pretend the last input was {@code ms} ago. */
    public static void pretendIdle(long ms) { lastInput = Util.getMillis() - ms; }

    public static void set(int fps) { now = fps; }
    public static int now(Minecraft mc) { return now > 0 ? now : mc.getWindow().getFramerateLimit(); }

    public static boolean iconified(Minecraft mc) {
        return GLFW.glfwGetWindowAttrib(mc.getWindow().getWindow(), GLFW.GLFW_ICONIFIED) == GLFW.GLFW_TRUE;
    }
}
