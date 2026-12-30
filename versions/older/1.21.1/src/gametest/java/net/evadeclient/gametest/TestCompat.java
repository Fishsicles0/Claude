package net.evadeclient.gametest;

import net.evadeclient.module.mods.ToggleSprint;
import net.evadeclient.older.FrameLimit;
import net.minecraft.client.Minecraft;

/** Small calls the in-game tests need that differ between Minecraft versions (this copy: 1.21.1 and older). */
public final class TestCompat {
    private TestCompat() {}

    static final boolean MC26 = false;

    /** Works out what the crosshair is on right now (vanilla does this once per frame). */
    static void pick(Minecraft c) {
        c.gameRenderer.pick(1f);
    }

    /** Whether the game takes sprint as held this tick (it asks the key itself on this version, through Toggle Sprint's hook). */
    static boolean sprint(Minecraft c) {
        return ToggleSprint.sprintInput(c.options.keySprint.isDown());
    }

    static Limiter limiter(Minecraft c) { return new Limiter(c); }

    /** Looks like the frame rate limiter newer versions have; asks the game's own limit, with Evade's hook on it. */
    public record Limiter(Minecraft c) {
        public void evade$pretendIdle(long ms) { FrameLimit.pretendIdle(ms); }
        public void onInputReceived() { FrameLimit.used(); }
        public int getFramerateLimit() {
            try {
                var m = Minecraft.class.getDeclaredMethod("getFramerateLimit");
                m.setAccessible(true);
                return (int) m.invoke(c);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
    }
}
