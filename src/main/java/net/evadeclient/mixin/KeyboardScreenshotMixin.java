package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.evadeclient.module.client.HudToggle;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.File;
import java.util.function.Consumer;

/** HUD Toggle's Hide In Screenshots: F2 waits one frame, drawn without Evade's HUD, before the shot is taken. */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardScreenshotMixin {
    @WrapOperation(method = "keyPress", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Screenshot;grab(Ljava/io/File;Lcom/mojang/blaze3d/pipeline/RenderTarget;Ljava/util/function/Consumer;)V"))
    private void evade$screenshotWithoutHud(File dir, RenderTarget framebuffer, Consumer<Component> receiver, Operation<Void> original) {
        if (HudToggle.deferScreenshot(dir, receiver)) return;
        original.call(dir, framebuffer, receiver);
    }
}
