package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import net.evadeclient.older.GuiState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game keeps this to itself, and asking the graphics card for it would make it wait. */
@Mixin(GlStateManager.class)
public abstract class GuiStateMixin {
    @Inject(method = "_enableBlend", at = @At("HEAD"))
    private static void evade$blend(CallbackInfo ci) { GuiState.blend = true; }

    @Inject(method = "_disableBlend", at = @At("HEAD"))
    private static void evade$noBlend(CallbackInfo ci) { GuiState.blend = false; }

    @Inject(method = "_blendFunc", at = @At("HEAD"))
    private static void evade$func(int src, int dst, CallbackInfo ci) {
        GuiState.src = GuiState.srcAlpha = src;
        GuiState.dst = GuiState.dstAlpha = dst;
    }

    @Inject(method = "_blendFuncSeparate", at = @At("HEAD"))
    private static void evade$funcs(int src, int dst, int srcAlpha, int dstAlpha, CallbackInfo ci) {
        GuiState.src = src;
        GuiState.dst = dst;
        GuiState.srcAlpha = srcAlpha;
        GuiState.dstAlpha = dstAlpha;
    }

    @Inject(method = "_enableDepthTest", at = @At("HEAD"))
    private static void evade$depth(CallbackInfo ci) { GuiState.depth = true; }

    @Inject(method = "_disableDepthTest", at = @At("HEAD"))
    private static void evade$noDepth(CallbackInfo ci) { GuiState.depth = false; }

    @Inject(method = "_depthMask", at = @At("HEAD"))
    private static void evade$mask(boolean on, CallbackInfo ci) { GuiState.depthMask = on; }
}
