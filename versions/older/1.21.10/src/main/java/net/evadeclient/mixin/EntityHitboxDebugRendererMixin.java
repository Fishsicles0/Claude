package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.evadeclient.module.visuals.Hitboxes;
import net.evadeclient.render.EvadeRenderLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.state.HitboxRenderState;
import net.minecraft.client.renderer.feature.HitboxFeatureRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hitboxes module: restyles vanilla's F3+B hitbox view. Only runs when the game is already drawing it, and only changes
 * colours, widths and which of vanilla's boxes are drawn (the type filters are in HitboxFilterMixin).
 */
@Mixin(HitboxFeatureRenderer.class)
public abstract class EntityHitboxDebugRendererMixin {
    /** Line width: one draw layer per width in this version. */
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private VertexConsumer evade$width(MultiBufferSource.BufferSource source, RenderType type, Operation<VertexConsumer> original) {
        Hitboxes h = Hitboxes.active();
        return original.call(source, h == null ? type : EvadeRenderLayers.vanillaLines(h.lineWidth.getFloat()));
    }

    /** Box colour and eye line colour/visibility, told apart by the colour vanilla passes. */
    @WrapOperation(method = "renderHitboxesAndViewVector", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/HitboxFeatureRenderer;renderHitbox(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/renderer/entity/state/HitboxRenderState;)V"))
    private static void evade$style(PoseStack matrices, VertexConsumer lines, HitboxRenderState box, Operation<Void> original) {
        Hitboxes h = Hitboxes.active();
        HitboxRenderState styled = h == null ? box : h.restyle(box);
        if (styled != null) original.call(matrices, lines, styled);
    }

    /** Look Vector off: skip the blue look arrow. */
    @WrapOperation(method = "renderHitboxesAndViewVector", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ShapeRenderer;renderVector(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Vector3f;Lnet/minecraft/world/phys/Vec3;I)V"))
    private static void evade$lookVector(PoseStack matrices, VertexConsumer lines, Vector3f from, Vec3 look, int color, Operation<Void> original) {
        Hitboxes h = Hitboxes.active();
        if (h == null || color != Hitboxes.VANILLA_LOOK || h.lookVector.get()) original.call(matrices, lines, from, look, color);
    }
}
