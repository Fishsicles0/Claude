package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.evadeclient.module.visuals.Hitboxes;
import net.evadeclient.older.HitboxRenderState;
import net.evadeclient.render.EvadeRenderLayers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hitboxes module: restyles vanilla's F3+B hitbox view. Only runs when the game is already drawing it, and only changes
 * colours, widths and which of vanilla's boxes are drawn (the type filters are in HitboxFilterMixin).
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityHitboxDebugRendererMixin {
    /** Line width: one draw layer per width in this version. */
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;lines()Lnet/minecraft/client/renderer/RenderType;"))
    private RenderType evade$width(Operation<RenderType> original) {
        Hitboxes h = Hitboxes.active();
        return h == null ? original.call() : EvadeRenderLayers.vanillaLines(h.lineWidth.getFloat());
    }

    /** The colour for one of vanilla's boxes, told apart by the colour vanilla passes; null: don't draw it. */
    private static HitboxRenderState evade$styled(float r, float g, float b) {
        HitboxRenderState box = new HitboxRenderState(0, 0, 0, 0, 0, 0, 0, 0, 0, r, g, b);
        Hitboxes h = Hitboxes.active();
        return h == null ? box : h.restyle(box);
    }

    @WrapOperation(method = "renderHitbox", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLineBox(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/AABB;FFFF)V"))
    private static void evade$box(PoseStack matrices, VertexConsumer lines, AABB box, float r, float g, float b, float a, Operation<Void> original) {
        HitboxRenderState s = evade$styled(r, g, b);
        if (s != null) original.call(matrices, lines, box, s.red(), s.green(), s.blue(), a);
    }

    @WrapOperation(method = "renderHitbox", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLineBox(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;DDDDDDFFFF)V"))
    private static void evade$eyeLine(PoseStack matrices, VertexConsumer lines, double x0, double y0, double z0, double x1, double y1, double z1,
                                      float r, float g, float b, float a, Operation<Void> original) {
        HitboxRenderState s = evade$styled(r, g, b);
        if (s != null) original.call(matrices, lines, x0, y0, z0, x1, y1, z1, s.red(), s.green(), s.blue(), a);
    }

    /** Look Vector off: the blue look line gets no length, so nothing of it shows. */
    @WrapOperation(method = "renderHitbox", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;vertex(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;FFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private static VertexConsumer evade$lookVector(VertexConsumer lines, PoseStack.Pose pose, float x, float y, float z, Operation<VertexConsumer> original) {
        Hitboxes h = Hitboxes.active();
        return h == null || h.lookVector.get() ? original.call(lines, pose, x, y, z) : original.call(lines, pose, 0f, 0f, 0f);
    }
}
