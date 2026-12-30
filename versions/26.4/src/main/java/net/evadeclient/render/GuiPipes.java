package net.evadeclient.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiPipeline;

/** The {@link GuiPipeline} for one of Evade's own render pipelines: 26.4 draws the GUI with these. Render thread only. */
public final class GuiPipes {
    private GuiPipes() {}

    private static final Map<RenderPipeline, GuiPipeline> KNOWN = new IdentityHashMap<>();

    public static GuiPipeline of(RenderPipeline p) {
        GuiPipeline g = KNOWN.get(p);
        if (g == null) KNOWN.put(p, g = GuiPipeline.of(() -> p));
        return g;
    }
}
