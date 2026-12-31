package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.evadeclient.util.InputDelay;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Performance's Instant Swing: the moment the attack key or button, or the use key, goes down. */
@Mixin(KeyMapping.class)
public abstract class AttackKeyMixin {
    @Inject(method = "click", at = @At("TAIL"))
    private static void evade$attack(InputConstants.Key key, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return;
        if (key.equals(net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(mc.options.keyAttack)))
            Guard.run(Performance.class, "instant swing", InputDelay::attackPressed);
        else if (key.equals(net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(mc.options.keyUse)))
            Guard.run(Performance.class, "instant swing", InputDelay::usePressed);
    }
}
