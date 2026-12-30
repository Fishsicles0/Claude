package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Lets go of the world you just left. Evade's own parts forget it here, and so does Fabric API's rendering module, which
 * keeps the last world it drew (chunks, entities and all) until the next one is drawn.
 */
public final class WorldMemory {
    private WorldMemory() {}

    /** Field in the world renderer that holds a Fabric context, and the world field inside that context. */
    private record Slot(Field context, Field world) {}
    private static List<Slot> slots;

    /** Called on the first tick without a world. */
    public static void left() {
        net.evadeclient.map.MapStore.worldLeft();
        Cooldowns.activeCached(); // without a player this empties the cache
        Minecraft.getInstance().gameRenderer.getMainCamera().reset(); // a frame drawn while leaving sets it up again
        try {
            if (slots == null) slots = find();
            Object renderer = Minecraft.getInstance().levelRenderer;
            for (Slot s : slots) {
                Object context = s.context.get(renderer);
                if (context != null) s.world.set(context, null); // filled in again before every world frame
            }
        } catch (Exception | LinkageError e) {
            slots = List.of(); // only costs memory: the old world goes when the next one is drawn
            EvadeClient.LOG.debug("Couldn't clear the last drawn world", e);
        }
    }

    private static List<Slot> find() {
        List<Slot> out = new ArrayList<>();
        for (Field f : net.minecraft.client.renderer.LevelRenderer.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !f.getType().getName().startsWith("net.fabricmc.fabric.impl.client.rendering.")) continue;
            for (Field w : f.getType().getDeclaredFields()) {
                if (w.getType() != ClientLevel.class || java.lang.reflect.Modifier.isStatic(w.getModifiers()) || java.lang.reflect.Modifier.isFinal(w.getModifiers())) continue;
                f.setAccessible(true);
                w.setAccessible(true);
                out.add(new Slot(f, w));
            }
        }
        return List.copyOf(out);
    }
}
