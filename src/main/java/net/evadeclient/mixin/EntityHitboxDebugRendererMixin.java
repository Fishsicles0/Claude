package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.module.visuals.Hitboxes;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hitboxes module: restyles vanilla's F3+B hitbox view. Only runs when the game is already drawing it (this renderer
 * is only called with F3+B on), and only changes colours, widths and which of vanilla's boxes are drawn.
 */
@Mixin(EntityHitboxDebugRenderer.class)
public abstract class EntityHitboxDebugRendererMixin {
    private static final String DRAW_HITBOX = "showHitboxes(Lnet/minecraft/world/entity/Entity;FZ)V";

    /** Type filters: Players, Items, Projectiles, Other Entities. */
    @Inject(method = DRAW_HITBOX, at = @At("HEAD"), cancellable = true)
    private void evade$filter(Entity entity, float tickProgress, boolean inLocalServer, CallbackInfo ci) {
        Guard.run(Hitboxes.class, "type filter", () -> {
            Hitboxes h = Hitboxes.active();
            if (h != null && !h.shows(entity)) ci.cancel();
        });
    }

    /** Box colour, eye line colour/visibility and line width, told apart by the colour vanilla passes. */
    @WrapOperation(method = DRAW_HITBOX, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/gizmos/GizmoStyle;stroke(I)Lnet/minecraft/gizmos/GizmoStyle;"))
    private GizmoStyle evade$style(int stroke, Operation<GizmoStyle> original) {
        Hitboxes h = Hitboxes.active();
        return h == null ? original.call(stroke) : h.restyle(stroke);
    }

    /** The entity's centre point follows Box Color. */
    @ModifyArg(method = DRAW_HITBOX, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/gizmos/Gizmos;point(Lnet/minecraft/world/phys/Vec3;IF)Lnet/minecraft/gizmos/GizmoProperties;"),
            index = 1)
    private int evade$pointColor(int color) {
        return Guard.getInt(Hitboxes.class, "point colour", () -> {
            Hitboxes h = Hitboxes.active();
            return h == null ? color : h.pointColor(color);
        }, color);
    }

    /** Look Vector off: skip the blue look arrow (the result is unused by vanilla). */
    @WrapOperation(method = DRAW_HITBOX, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/gizmos/Gizmos;arrow(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;I)Lnet/minecraft/gizmos/GizmoProperties;"))
    private GizmoProperties evade$lookVector(Vec3 start, Vec3 end, int color, Operation<GizmoProperties> original) {
        Hitboxes h = Hitboxes.active();
        if (h != null && color == Hitboxes.VANILLA_LOOK && !h.lookVector.get()) return null;
        return original.call(start, end, color);
    }
}
