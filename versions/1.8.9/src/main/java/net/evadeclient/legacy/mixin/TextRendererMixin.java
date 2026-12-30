package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.font.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(TextRenderer.class)
public class TextRendererMixin {
    @ModifyVariable(method = "draw(Ljava/lang/String;FFIZ)I", at = @At("HEAD"), argsOnly = true)
    private String evade$draw(String s) { return Evade.on(Evade.nick) ? Evade.nick.apply(s) : s; }
    @ModifyVariable(method = "getStringWidth", at = @At("HEAD"), argsOnly = true)
    private String evade$width(String s) { return Evade.on(Evade.nick) ? Evade.nick.apply(s) : s; }
}
