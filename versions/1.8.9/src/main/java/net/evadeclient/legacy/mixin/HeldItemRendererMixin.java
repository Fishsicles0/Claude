package net.evadeclient.legacy.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import net.evadeclient.legacy.Evade;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
public class HeldItemRendererMixin {
    @Shadow @Final private MinecraftClient client;
    @Shadow private ItemStack mainHand;
    @Unique private float evade$delta;

    @Inject(method = "renderArmHoldingItem", at = @At("HEAD"))
    private void evade$begin(float delta, CallbackInfo ci) { evade$delta = delta; }

    /** 1.7 swung the item while it blocked, ate or drew a bow; 1.8 passes 0 there. */
    @ModifyArg(method = "renderArmHoldingItem", index = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/item/HeldItemRenderer;applyEquipAndSwingOffset(FF)V"))
    private float evade$swing(float swing) {
        if (Evade.config == null || client.player.getItemUseTicks() <= 0 || mainHand == null || !Evade.animations.swings(mainHand.getUseAction())) return swing;
        return client.player.getHandSwingProgress(evade$delta);
    }

    @Inject(method = "applyEquipAndSwingOffset", at = @At("HEAD"))
    private void evade$position(float equip, float swing, CallbackInfo ci) {
        if (Evade.on(Evade.itemView)) GlStateManager.translate(Evade.itemView.x.f(), Evade.itemView.y.f(), -Evade.itemView.z.f());
    }

    @Inject(method = "applyEquipAndSwingOffset", at = @At("TAIL"))
    private void evade$size(float equip, float swing, CallbackInfo ci) {
        if (Evade.on(Evade.itemView)) { float s = Evade.itemView.scale.f(); GlStateManager.scale(s, s, s); }
    }

    @Inject(method = "renderFireOverlay", at = @At("HEAD"), cancellable = true)
    private void evade$fire(float delta, CallbackInfo ci) {
        if (!Evade.on(Evade.noRender)) return;
        if (Evade.noRender.fire.is("Hidden")) ci.cancel();
        else if (Evade.noRender.fire.is("Low")) { GlStateManager.pushMatrix(); GlStateManager.translate(0, -0.3f, 0); evade$lowered = true; }
    }
    @Unique private boolean evade$lowered;
    @Inject(method = "renderFireOverlay", at = @At("TAIL"))
    private void evade$fireEnd(float delta, CallbackInfo ci) { if (evade$lowered) { evade$lowered = false; GlStateManager.popMatrix(); } }

    @Inject(method = "renderUnderwaterOverlay", at = @At("HEAD"), cancellable = true)
    private void evade$water(float delta, CallbackInfo ci) { if (Evade.on(Evade.noRender) && Evade.noRender.water.on()) ci.cancel(); }
}
