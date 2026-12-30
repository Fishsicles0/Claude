package net.evadeclient.gametest;

import net.minecraft.client.Minecraft;

/** Small calls the in-game tests need that differ between Minecraft versions: the 26.x copy. */
final class TestCompat {
    private TestCompat() {}

    static final boolean MC26 = true;

    /** Works out what the crosshair is on right now (26.x: Minecraft.pick, private, so called reflectively). */
    static void pick(Minecraft c) {
        try {
            var m = Minecraft.class.getDeclaredMethod("pick", float.class);
            m.setAccessible(true);
            m.invoke(c, 1f);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Couldn't call Minecraft.pick", e);
        }
    }
}
