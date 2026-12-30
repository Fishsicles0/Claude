package net.evadeclient.older;

import net.minecraft.resources.ResourceLocation;

/** The parts of the game's HUD Evade draws next to; hearts, hunger and hotbar are one part here. */
public final class VanillaHudElements {
    private VanillaHudElements() {}
    public static final ResourceLocation CHAT = id("chat"), HOTBAR = id("hotbar_and_bars"), FOOD_BAR = HOTBAR, CROSSHAIR = id("crosshair"),
            STATUS_EFFECTS = id("status_effects"), TITLE_AND_SUBTITLE = id("title_and_subtitle");

    private static ResourceLocation id(String path) { return ResourceLocation.withDefaultNamespace(path); }
}
