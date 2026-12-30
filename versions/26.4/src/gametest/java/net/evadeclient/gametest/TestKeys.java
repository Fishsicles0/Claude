package net.evadeclient.gametest;

import net.minecraft.client.input.KeyEvent;

/** Key events for tests, as a first press (26.4 added a "repeat" flag). */
final class TestKeys {
    private TestKeys() {}

    static KeyEvent event(int key, int scancode, int modifiers) { return new KeyEvent(key, scancode, modifiers, false); }
}
