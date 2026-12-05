package net.evadeclient.mixin;

import net.evadeclient.module.visuals.NickHider;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Nick Hider: screens that draw a raw {@code String} (sign editing, the social interactions list, Evade's own
 * menus) go through here. Paired with {@link NickHiderTextHandlerMixin#evade$nickWidth}, so text measured with
 * {@code getWidth(String)} and drawn here (e.g. centred text) still lines up.
 */
@Mixin(GuiGraphics.class)
public abstract class NickHiderDrawContextMixin {
    @ModifyVariable(method = "drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V",
            at = @At("HEAD"), argsOnly = true)
    private String evade$nick(String text) {
        return Guard.get(NickHider.class, "draw text", () -> NickHider.replace(text), text);
    }
}
