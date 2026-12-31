package net.evadeclient.older;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Fabric's HUD registry of 1.21.6 and newer; HudLayersMixin draws what is registered around the game's own layers. */
public final class HudElementRegistry {
    private HudElementRegistry() {}

    /** One thing on the HUD. */
    @FunctionalInterface public interface Element { void render(GuiGraphics ctx, DeltaTracker ticks); }

    private static final Map<ResourceLocation, List<Element>> BEFORE = new HashMap<>(), AFTER = new HashMap<>();
    private static final Map<ResourceLocation, UnaryOperator<Element>> REPLACED = new HashMap<>();
    private static final List<Element> LAST = new ArrayList<>();
    private static final Map<ResourceLocation, Element> BY = new HashMap<>();
    /** The game's own layer while a replaced one runs. */
    private static Element own;

    public static void attachElementBefore(ResourceLocation at, ResourceLocation id, Element e) { BEFORE.computeIfAbsent(at, k -> new ArrayList<>()).add(e); }
    public static void attachElementAfter(ResourceLocation at, ResourceLocation id, Element e) { AFTER.computeIfAbsent(at, k -> new ArrayList<>()).add(e); }
    public static void addLast(ResourceLocation id, Element e) { LAST.add(e); }
    public static void replaceElement(ResourceLocation at, UnaryOperator<Element> by) { REPLACED.put(at, by); }

    public static void before(ResourceLocation at, GuiGraphics ctx, DeltaTracker ticks) { all(BEFORE.get(at), ctx, ticks); }
    public static void after(ResourceLocation at, GuiGraphics ctx, DeltaTracker ticks) { all(AFTER.get(at), ctx, ticks); }
    public static void last(GuiGraphics ctx, DeltaTracker ticks) { all(LAST, ctx, ticks); }

    /** Draws the layer {@code at}: the game's ({@code vanilla}), or what took its place. */
    public static void draw(ResourceLocation at, GuiGraphics ctx, DeltaTracker ticks, Element vanilla) {
        Element by = BY.get(at);
        if (by == null) {
            var made = REPLACED.get(at);
            if (made == null) { vanilla.render(ctx, ticks); return; }
            BY.put(at, by = made.apply((c, t) -> own.render(c, t)));
        }
        Element before = own;
        own = vanilla;
        try {
            by.render(ctx, ticks);
        } finally {
            own = before;
        }
    }

    private static void all(List<Element> of, GuiGraphics ctx, DeltaTracker ticks) {
        if (of == null) return;
        for (Element e : List.copyOf(of)) { GuiDraw.nextStratum(ctx); e.render(ctx, ticks); }
    }
}
