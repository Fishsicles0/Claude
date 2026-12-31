package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderManagerMixin {
    /**
     * Performance: don't draw far chests, signs, banners, etc. Renderers that draw outside their block or ask to be seen
     * farther than the default 64 blocks (beacon and end-gateway beams, moving pistons, structure outlines) are always
     * left to vanilla.
     */
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity> void evade$cull(E be, float tickDelta, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        Guard.run(Performance.class, "block entity culling", () -> {
            Performance p = Performance.active();
            if (p == null || !p.blockEntityCulling.get()) return;
            BlockEntityRenderer<E> renderer = ((BlockEntityRenderDispatcher) (Object) this).getRenderer(be);
            if (renderer == null || renderer.shouldRenderOffScreen()) return;
            if (p.cullBlockEntity(be.getBlockPos(), renderer.getViewDistance())) ci.cancel();
        });
    }

    /** No Render, Spawner Mobs: the mob spinning in a spawner is its block entity's only drawing. */
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity> void evade$hideSpawnerMob(E be, float tickDelta, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if ((be instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity || be instanceof net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity)
                && net.evadeclient.module.visuals.NoRender.hide(nr -> nr.spawnerMobs)) ci.cancel();
    }
}
