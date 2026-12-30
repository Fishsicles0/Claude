package net.evadeclient.cosmetics;

//#if MC26
//#else
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.evadeclient.render.ui.Glass;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
//#endif

/**
 * Render types for the material finishes: vanilla's entity vertex format and uniforms with Evade's own fragment shader
 * ({@code assets/evade/shaders/core/cosmetic.fsh}), one pipeline per finish so the choice costs no branch per pixel.
 * With a shader pack on, Iris draws the world with the pack's programs and doesn't know these, so {@link #of} answers
 * null and the item is drawn in its standard material. The same on Minecraft 26, whose pipeline API is different.
 */
final class CosmeticLayers {
    //#if MC26
    //$$ static net.minecraft.client.renderer.rendertype.RenderType of(CosmeticFinish finish, net.minecraft.resources.Identifier texture) { return null; }
    //#else
    private static final Map<CosmeticFinish, RenderPipeline> PIPELINES = new EnumMap<>(CosmeticFinish.class);
    private static final Map<CosmeticFinish, Map<Identifier, RenderType>> TYPES = new EnumMap<>(CosmeticFinish.class);

    private CosmeticLayers() {}

    static RenderType of(CosmeticFinish finish, Identifier texture) {
        if (finish == CosmeticFinish.STANDARD || Glass.irisPack()) return null;
        Map<Identifier, RenderType> byTexture = TYPES.get(finish);
        if (byTexture == null) TYPES.put(finish, byTexture = new HashMap<>());
        RenderType t = byTexture.get(texture);
        if (t == null) byTexture.put(texture, t = create(finish, texture));
        return t;
    }

    private static RenderType create(CosmeticFinish finish, Identifier texture) {
        RenderSetup.RenderSetupBuilder b = RenderSetup.builder(pipeline(finish)).withTexture("Sampler0", texture)
                .useLightmap().useOverlay();
        if (finish.translucent()) b.sortOnUpload();
        return RenderType.create("evade_cosmetic_" + finish.wire(), b.createRenderSetup());
    }

    private static RenderPipeline pipeline(CosmeticFinish finish) {
        return PIPELINES.computeIfAbsent(finish, f -> {
            Identifier shader = Identifier.fromNamespaceAndPath("evade", "core/cosmetic");
            RenderPipeline.Builder b = RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET, RenderPipelines.GLOBALS_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/cosmetic_" + f.wire()))
                    .withVertexShader(shader).withFragmentShader(shader)
                    .withShaderDefine("ALPHA_CUTOUT", 0.1f)
                    .withShaderDefine("FINISH_" + f.name())
                    .withSampler("Sampler1")
                    .withCull(false);
            if (f.translucent()) b.withBlend(BlendFunction.TRANSLUCENT);
            return b.build();
        });
    }
    //#endif
}
