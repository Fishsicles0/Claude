package net.evadeclient.mixin;

import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 1.7 Animations "1.7 Health Flash": the hearts' white flash follows 1.7's rule, flashing every 3 ticks during the
 * first half of the hurt cooldown and never for healing. It reads only your own hurt cooldown.
 */
@Mixin(Gui.class)
public abstract class OldHealthFlashMixin {
    @ModifyArg(method = "renderPlayerHealth", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;renderHearts(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/entity/player/Player;IIIIFIIIZ)V"),
            index = 10)
    private boolean evade$oldHealthFlash(boolean blinking) {
        return Guard.test(OldAnimations.class, "health flash", () -> {
            if (OldAnimations.with(o -> o.oldHealthFlash) == null) return blinking;
            var p = Minecraft.getInstance().player;
            if (p == null) return blinking;
            int t = p.invulnerableTime;
            return t >= 10 && t / 3 % 2 == 1;
        }, blinking);
    }
}
