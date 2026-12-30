package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.minecraft.client.gui.render.state.GlyphRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Performance: when menus and HUD text are turned into vertices, vanilla makes a new 4x4 matrix for every single
 * letter, uses it to place that letter's four corners, and throws it away. One reused matrix per thread does the same
 * (reset to identity each time; nothing keeps it).
 */
// priority 500: another mod that takes over the same call wins, instead of failing to start.
@Mixin(value = GlyphRenderState.class, priority = 500)
public abstract class GlyphMatrixMixin {
    @Unique private static final ThreadLocal<Matrix4f> EVADE$SCRATCH = ThreadLocal.withInitial(Matrix4f::new);

    @Redirect(method = "buildVertices", at = @At(value = "NEW", target = "org/joml/Matrix4f"), require = 0)
    private Matrix4f evade$matrix() {
        if (Performance.active() == null) return new Matrix4f();
        Performance.glyphMatricesReused++;
        return EVADE$SCRATCH.get().identity();
    }
}
