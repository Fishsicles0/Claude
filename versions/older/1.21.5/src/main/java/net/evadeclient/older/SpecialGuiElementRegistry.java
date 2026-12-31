package net.evadeclient.older;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;

/** Fabric's registry for pictures in the GUI, which starts with 1.21.6: the renderers are made at the first picture. */
public final class SpecialGuiElementRegistry {
    private SpecialGuiElementRegistry() {}

    public record Context(MultiBufferSource.BufferSource vertexConsumers) {}

    public interface Factory { PictureInPictureRenderer<?> createSpecialRenderer(Context ctx); }

    private static final List<Factory> WAITING = new ArrayList<>();

    public static void register(Factory factory) { WAITING.add(factory); }

    static void ready() {
        if (WAITING.isEmpty()) return;
        Context ctx = new Context(Minecraft.getInstance().renderBuffers().bufferSource());
        for (Factory f : WAITING) PictureInPictureRenderer.register(f.createSpecialRenderer(ctx));
        WAITING.clear();
    }
}
