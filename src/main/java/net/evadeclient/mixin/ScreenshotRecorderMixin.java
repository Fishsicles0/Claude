package net.evadeclient.mixin;

import net.evadeclient.module.misc.ScreenshotTools;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Consumer;

/** Screenshot Tools: adds [Copy] [Folder] [Delete] to the "Saved screenshot as ..." chat message. */
@Mixin(Screenshot.class)
public abstract class ScreenshotRecorderMixin {
    @ModifyVariable(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V",
            at = @At("HEAD"), argsOnly = true)
    private static Consumer<Component> evade$screenshotButtons(Consumer<Component> messageReceiver) {
        return ScreenshotTools.wrap(messageReceiver);
    }
}
