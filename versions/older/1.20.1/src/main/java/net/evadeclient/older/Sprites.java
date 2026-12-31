package net.evadeclient.older;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** The few GUI pictures Evade borrows from the game, found on this version's big sheets. */
public final class Sprites {
    private Sprites() {}

    private record Spot(ResourceLocation sheet, int u, int v, int w, int h) {}

    private static final ResourceLocation ICONS = new ResourceLocation("textures/gui/icons.png");
    private static final Map<String, Spot> SPOTS = Map.of(
            "container/slot", new Spot(new ResourceLocation("textures/gui/container/inventory.png"), 7, 83, 18, 18),
            "hud/food_empty", new Spot(ICONS, 16, 27, 9, 9),
            "hud/food_full", new Spot(ICONS, 52, 27, 9, 9),
            "hud/food_half", new Spot(ICONS, 61, 27, 9, 9),
            "hud/food_full_hunger", new Spot(ICONS, 88, 27, 9, 9),
            "hud/food_half_hunger", new Spot(ICONS, 97, 27, 9, 9),
            "hud/crosshair_attack_indicator_full", new Spot(ICONS, 68, 94, 16, 16),
            "hud/crosshair_attack_indicator_background", new Spot(ICONS, 36, 94, 16, 4),
            "hud/crosshair_attack_indicator_progress", new Spot(ICONS, 52, 94, 16, 4));

    public static void draw(GuiGraphics ctx, ResourceLocation id, int x, int y, int w, int h) {
        Spot s = SPOTS.get(id.getPath());
        if (s != null) ctx.blit(s.sheet, x, y, w, h, s.u, s.v, s.w, s.h, 256, 256);
    }

    /** A part of one, at its own size. */
    public static void draw(GuiGraphics ctx, ResourceLocation id, int sw, int sh, int u, int v, int x, int y, int w, int h) {
        Spot s = SPOTS.get(id.getPath());
        if (s != null) ctx.blit(s.sheet, x, y, s.u + u, s.v + v, w, h);
    }
}
