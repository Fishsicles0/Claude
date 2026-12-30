package net.evadeclient.gametest;

import net.evadeclient.older.CharacterEvent;
import net.evadeclient.older.KeyEvent;
import net.evadeclient.older.MouseButtonEvent;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.particle.ParticleEngine;

/** The tests hand screens 1.21.9's input events; 1.21.8 and older take plain numbers. */
final class OlderInput {
    private OlderInput() {}

    static boolean mouseClicked(GuiEventListener on, MouseButtonEvent e, boolean twice) { return on.mouseClicked(e.x(), e.y(), e.button()); }
    static boolean mouseReleased(GuiEventListener on, MouseButtonEvent e) { return on.mouseReleased(e.x(), e.y(), e.button()); }
    static boolean mouseDragged(GuiEventListener on, MouseButtonEvent e, double dx, double dy) { return on.mouseDragged(e.x(), e.y(), e.button(), dx, dy); }
    static boolean keyPressed(GuiEventListener on, KeyEvent e) { return on.keyPressed(e.key(), e.scancode(), e.modifiers()); }

    static boolean charTyped(GuiEventListener on, CharacterEvent e) {
        boolean used = false;
        for (char c : Character.toChars(e.codepoint())) used |= on.charTyped(c, e.modifiers());
        return used;
    }

    /** The chat box's own insert, which only the screen itself may call here. */
    static void insertText(net.minecraft.client.gui.screens.Screen screen, String text) {
        try {
            var insert = net.minecraft.client.gui.screens.ChatScreen.class.getDeclaredMethod("insertText", String.class, boolean.class);
            insert.setAccessible(true);
            insert.invoke(screen, text, false);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static void clearParticles(ParticleEngine engine) {
        engine.setLevel(net.minecraft.client.Minecraft.getInstance().level);
    }
}
