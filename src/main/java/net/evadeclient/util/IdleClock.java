package net.evadeclient.util;

import net.minecraft.client.Minecraft;

/** When you last touched the keyboard or mouse, from the game's own clock (InactivityFpsLimiterMixin puts it there). */
public interface IdleClock {
    long evade$idleMs();

    /** Milliseconds since the last key, click, scroll or mouse movement. */
    static long idleMs() {
        return ((IdleClock) Minecraft.getInstance().getFramerateLimitTracker()).evade$idleMs();
    }
}
