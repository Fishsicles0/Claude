package net.evadeclient.older;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.client.rendering.v1.HudLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.IdentifiedLayer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.resources.ResourceLocation;

/**
 * Fabric's HUD registry of 1.21.6 and newer on top of the layers of 1.21.5 and older. Those are fixed once the HUD
 * exists, so Evade adds one layer at each place it draws, which runs whatever is registered there by then.
 */
public final class HudElementRegistry {
    private HudElementRegistry() {}

    /** One thing on the HUD. */
    @FunctionalInterface public interface Element { void render(GuiGraphics ctx, DeltaTracker ticks); }

    private static final Map<ResourceLocation, List<Element>> BEFORE = new HashMap<>(), AFTER = new HashMap<>();
    private static final Map<ResourceLocation, UnaryOperator<Element>> REPLACED = new HashMap<>();
    private static final List<Element> LAST = new ArrayList<>();

    public static void attachElementBefore(ResourceLocation at, ResourceLocation id, Element e) { BEFORE.computeIfAbsent(at, k -> new ArrayList<>()).add(e); }
    public static void attachElementAfter(ResourceLocation at, ResourceLocation id, Element e) { AFTER.computeIfAbsent(at, k -> new ArrayList<>()).add(e); }
    public static void addLast(ResourceLocation id, Element e) { LAST.add(e); }
    public static void replaceElement(ResourceLocation at, UnaryOperator<Element> by) { REPLACED.put(at, by); }

    static {
        HudLayerRegistrationCallback.EVENT.register(layers -> {
            for (ResourceLocation at : List.of(VanillaHudElements.CROSSHAIR, VanillaHudElements.STATUS_EFFECTS)) {
                layers.replaceLayer(at, vanilla -> {
                    Element own = vanilla::render;
                    Element[] by = new Element[1];
                    return IdentifiedLayer.of(at, (ctx, ticks) -> {
                        if (by[0] == null && REPLACED.containsKey(at)) by[0] = REPLACED.get(at).apply(own);
                        (by[0] == null ? own : by[0]).render(ctx, ticks);
                    });
                });
            }
            for (ResourceLocation at : List.of(VanillaHudElements.CHAT, VanillaHudElements.HOTBAR))
                layers.attachLayerBefore(at, name("before_" + at.getPath()), all(BEFORE.computeIfAbsent(at, k -> new ArrayList<>())));
            for (ResourceLocation at : List.of(VanillaHudElements.HOTBAR, VanillaHudElements.TITLE_AND_SUBTITLE))
                layers.attachLayerAfter(at, name("after_" + at.getPath()), all(AFTER.computeIfAbsent(at, k -> new ArrayList<>())));
            layers.addLayer(IdentifiedLayer.of(name("last"), all(LAST)));
        });
    }

    private static ResourceLocation name(String path) { return ResourceLocation.fromNamespaceAndPath("evade", path); }

    private static LayeredDraw.Layer all(List<Element> of) {
        return (ctx, ticks) -> {
            for (Element e : List.copyOf(of)) { GuiDraw.nextStratum(ctx); e.render(ctx, ticks); }
        };
    }
}
