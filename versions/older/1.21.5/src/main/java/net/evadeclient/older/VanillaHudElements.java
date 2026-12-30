package net.evadeclient.older;

import net.fabricmc.fabric.api.client.rendering.v1.IdentifiedLayer;
import net.minecraft.resources.ResourceLocation;

/** The parts of the game's HUD Evade draws next to; hearts, hunger and hotbar are one part here. */
public final class VanillaHudElements {
    private VanillaHudElements() {}
    public static final ResourceLocation CHAT = IdentifiedLayer.CHAT, HOTBAR = IdentifiedLayer.HOTBAR_AND_BARS, FOOD_BAR = IdentifiedLayer.HOTBAR_AND_BARS,
            CROSSHAIR = IdentifiedLayer.CROSSHAIR, STATUS_EFFECTS = IdentifiedLayer.STATUS_EFFECTS, TITLE_AND_SUBTITLE = IdentifiedLayer.TITLE_AND_SUBTITLE;
}
