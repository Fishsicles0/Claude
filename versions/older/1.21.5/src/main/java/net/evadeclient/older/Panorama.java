package net.evadeclient.older;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.network.chat.Component;

/** The menus' panorama, which belongs to the screens here (the game renderer has it from 1.21.6 on). */
public abstract class Panorama extends Screen {
    private Panorama() { super(Component.empty()); }

    public static PanoramaRenderer get() { return PANORAMA; }
}
