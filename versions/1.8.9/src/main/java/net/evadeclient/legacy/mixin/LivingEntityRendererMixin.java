package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererMixin {
    @ModifyArg(method = "method_10252", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 0, remap = false))
    private float evade$red(float v) { return Evade.on(Evade.hitColour) ? (Evade.hitColour.colour.get() >> 16 & 255) / 255f : v; }
    @ModifyArg(method = "method_10252", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 1, remap = false))
    private float evade$green(float v) { return Evade.on(Evade.hitColour) ? (Evade.hitColour.colour.get() >> 8 & 255) / 255f : v; }
    @ModifyArg(method = "method_10252", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 2, remap = false))
    private float evade$blue(float v) { return Evade.on(Evade.hitColour) ? (Evade.hitColour.colour.get() & 255) / 255f : v; }
    @ModifyArg(method = "method_10252", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 3, remap = false))
    private float evade$strength(float v) { return Evade.on(Evade.hitColour) ? Evade.hitColour.strength.f() / 100 : v; }

    @Inject(method = "hasLabel(Lnet/minecraft/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void evade$ownTag(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (e == mc.player && Evade.on(Evade.nametags) && Evade.nametags.own.on() && mc.options.perspective != 0 && mc.currentScreen == null && MinecraftClient.isHudEnabled()) cir.setReturnValue(true);
    }

    @Inject(method = "method_10256(Lnet/minecraft/entity/LivingEntity;DDD)V", at = @At("HEAD"), cancellable = true)
    private void evade$tagDistance(LivingEntity e, double x, double y, double z, CallbackInfo ci) {
        if (!Evade.on(Evade.performance)) return;
        double d = Evade.performance.nametags.get();
        if (d < 64 && x * x + y * y + z * z > d * d) ci.cancel();
    }
}
