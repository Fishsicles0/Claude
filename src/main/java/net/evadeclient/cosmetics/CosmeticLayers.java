package net.evadeclient.cosmetics;

//#if MC26
//$$ import com.mojang.blaze3d.systems.RenderSystem;
//$$ import com.mojang.blaze3d.vertex.DefaultVertexFormat;
//$$ import com.mojang.renderpearl.api.pipeline.ColorTargetState;
//$$ import com.mojang.renderpearl.api.pipeline.DepthStencilState;
//$$ import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
//$$ import net.minecraft.client.Minecraft;
//$$ import net.minecraft.client.renderer.BindGroupLayouts;
//$$ import net.minecraft.client.renderer.rendertype.RenderTypes;
//#endif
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

/**
 * Render types for the material finishes: vanilla's entity vertex format and uniforms with Evade's own fragment shader
 * ({@code assets/evade/shaders/core/cosmetic.fsh}), one pipeline per finish so the choice costs no branch per pixel.
 * With a shader pack on, Iris draws the world with the pack's programs and doesn't know these, so {@link #of} answers
 * null and the item is drawn in its standard material. Minecraft 26's "Improved Transparency" draws see-through things
 * in passes of its own that only know the game's materials: glass is then the game's see-through one ({@link #plainGlass}).
 */
final class CosmeticLayers {
    private static final Map<CosmeticFinish, RenderPipeline> PIPELINES = new EnumMap<>(CosmeticFinish.class);
    private static final Map<CosmeticFinish, Map<Identifier, RenderType>> TYPES = new EnumMap<>(CosmeticFinish.class);

    private CosmeticLayers() {}

    static RenderType of(CosmeticFinish finish, Identifier texture) {
        if (finish == CosmeticFinish.STANDARD || Glass.irisPack()) return null;
        //#if MC26
        //$$ if (plainGlass(finish)) return RenderTypes.entityTranslucent(texture);
        //$$ if (RenderSystem.getCompiledPipelineNullable(pipeline(finish)) == null) return null;   // the driver refused it: standard material
        //#endif
        Map<Identifier, RenderType> byTexture = TYPES.get(finish);
        if (byTexture == null) TYPES.put(finish, byTexture = new HashMap<>());
        RenderType t = byTexture.get(texture);
        if (t == null) byTexture.put(texture, t = create(finish, texture));
        return t;
    }

    /** Whether {@code finish} is drawn by the game's own see-through material, which takes its clearness from the colour. */
    static boolean plainGlass(CosmeticFinish finish) {
        //#if MC26
        //$$ return finish == CosmeticFinish.GLASS && Minecraft.getInstance().gameRenderer.useImprovedTransparency();
        //#else
        return false;
        //#endif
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
            //#if MC26
            //$$ RenderPipeline.Builder b = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            //$$         .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            //$$         .withBindGroupLayout(BindGroupLayouts.FOG).withBindGroupLayout(BindGroupLayouts.LIGHTING)
            //$$         .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
            //$$         .withVertexBinding(0, DefaultVertexFormat.ENTITY).withPrimitiveTopology(PrimitiveTopology.QUADS)
            //$$         .withDepthStencilState(DepthStencilState.DEFAULT)
            //$$         .withColorTargetState(f.translucent() ? new ColorTargetState(BlendFunction.TRANSLUCENT) : ColorTargetState.DEFAULT);
            //#else
            RenderPipeline.Builder b = RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET, RenderPipelines.GLOBALS_SNIPPET)
                    .withSampler("Sampler1");
            if (f.translucent()) b.withBlend(BlendFunction.TRANSLUCENT);
            //#endif
            b.withLocation(Identifier.fromNamespaceAndPath("evade", "pipeline/cosmetic_" + f.wire()))
                    .withVertexShader(shader).withFragmentShader(shader)
                    .withShaderDefine("ALPHA_CUTOUT", 0.1f)
                    .withShaderDefine("FINISH_" + f.name())
                    .withCull(false);
            return b.build();
        });
    }
}
