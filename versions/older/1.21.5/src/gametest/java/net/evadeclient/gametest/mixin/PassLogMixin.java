package net.evadeclient.gametest.mixin;

import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTexture;
import net.evadeclient.gametest.PassLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

@Mixin(GlCommandEncoder.class)
public abstract class PassLogMixin {
    @Inject(method = "createRenderPass(Lcom/mojang/blaze3d/textures/GpuTexture;Ljava/util/OptionalInt;Lcom/mojang/blaze3d/textures/GpuTexture;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;", at = @At("HEAD"))
    private void evade$pass(GpuTexture color, OptionalInt clear, GpuTexture depth, OptionalDouble clearDepth, CallbackInfoReturnable<RenderPass> cir) {
        if (PassLog.log != null) PassLog.add("PASS" + (clear.isPresent() ? " +clear" : ""), color);
    }

    @Inject(method = "clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;ILcom/mojang/blaze3d/textures/GpuTexture;D)V", at = @At("HEAD"))
    private void evade$clear(GpuTexture color, int c, GpuTexture depth, double d, CallbackInfo ci) { PassLog.add("CLEAR color+depth", color); }

    @Inject(method = "clearColorTexture", at = @At("HEAD"))
    private void evade$clearColor(GpuTexture color, int c, CallbackInfo ci) { PassLog.add("CLEAR color", color); }

    @Inject(method = "clearDepthTexture", at = @At("HEAD"))
    private void evade$clearDepth(GpuTexture depth, double d, CallbackInfo ci) { PassLog.add("CLEAR depth", depth); }

    @Inject(method = "copyTextureToTexture", at = @At("HEAD"))
    private void evade$copy(GpuTexture from, GpuTexture to, int a, int b, int c, int d, int e, int f, int g, CallbackInfo ci) { PassLog.add("COPY " + from.getLabel(), to); }

    @Inject(method = "presentTexture", at = @At("HEAD"))
    private void evade$present(GpuTexture t, CallbackInfo ci) { PassLog.add("PRESENT", t); }
}
