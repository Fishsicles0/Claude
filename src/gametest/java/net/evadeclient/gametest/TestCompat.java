package net.evadeclient.gametest;

import net.minecraft.client.Minecraft;

/** Small calls the in-game tests need that differ between Minecraft versions (26.x has its own copy). */
final class TestCompat {
    private TestCompat() {}

    static final boolean MC26 = false;

    /** Works out what the crosshair is on right now (vanilla does this once per frame). */
    static void pick(Minecraft c) {
        c.gameRenderer.pick(1f);
    }
}
