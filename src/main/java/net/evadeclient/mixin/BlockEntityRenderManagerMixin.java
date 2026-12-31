package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderManagerMixin {
    /**
     * Performance: don't build render state for far chests, signs, banners, etc. (vanilla returns null here too
     * for ones out of range). Renderers that draw outside their block or ask to be seen farther than the default
     * 64 blocks (beacon and end-gateway beams, moving pistons, structure outlines) are always left to vanilla.
     */
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity, S extends BlockEntityRenderState> void evade$cull(E be, float tickDelta,
            ModelFeatureRenderer.CrumblingOverlay crumbling, CallbackInfoReturnable<S> cir) {
        Guard.run(Performance.class, "block entity culling", () -> {
            Performance p = Performance.active();
            if (p == null || !p.blockEntityCulling.get()) return;
            BlockEntityRenderer<E, S> renderer = ((BlockEntityRenderDispatcher) (Object) this).getRenderer(be);
            if (renderer == null || renderer.shouldRenderOffScreen()) return;
            if (p.cullBlockEntity(be.getBlockPos(), renderer.getViewDistance())) cir.setReturnValue(null);
        });
    }

    /** No Render, Spawner Mobs: the mob spinning in a spawner is its block entity's only drawing. */
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity, S extends BlockEntityRenderState> void evade$hideSpawnerMob(E be, float tickDelta,
            ModelFeatureRenderer.CrumblingOverlay crumbling, CallbackInfoReturnable<S> cir) {
        if ((be instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity || be instanceof net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity)
                && net.evadeclient.module.visuals.NoRender.hide(nr -> nr.spawnerMobs)) cir.setReturnValue(null);
    }
}
