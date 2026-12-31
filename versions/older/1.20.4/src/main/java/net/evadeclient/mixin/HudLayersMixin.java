package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.evadeclient.older.HudElementRegistry;
import net.evadeclient.older.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws Evade's HUD layers among the game's own. This version draws its whole HUD in one method. */
@Mixin(Gui.class)
public abstract class HudLayersMixin {
    @Shadow @Final private Minecraft minecraft;

    @WrapMethod(method = "renderCrosshair")
    private void evade$crosshair(GuiGraphics ctx, Operation<Void> original) {
        HudElementRegistry.draw(VanillaHudElements.CROSSHAIR, ctx, minecraft.getFrameTime(), (c, t) -> original.call(c));
    }

    @WrapMethod(method = "renderEffects")
    private void evade$effects(GuiGraphics ctx, Operation<Void> original) {
        HudElementRegistry.draw(VanillaHudElements.STATUS_EFFECTS, ctx, minecraft.getFrameTime(), (c, t) -> original.call(c));
    }

    @Inject(method = "render", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;getPlayerMode()Lnet/minecraft/world/level/GameType;"))
    private void evade$beforeHotbar(GuiGraphics ctx, float ticks, CallbackInfo ci) {
        if (!minecraft.options.hideGui) HudElementRegistry.before(VanillaHudElements.HOTBAR, ctx, ticks);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/player/LocalPlayer;getSleepTimer()I"))
    private void evade$afterHotbar(GuiGraphics ctx, float ticks, CallbackInfo ci) {
        if (!minecraft.options.hideGui) HudElementRegistry.after(VanillaHudElements.HOTBAR, ctx, ticks);
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/SubtitleOverlay;render(Lnet/minecraft/client/gui/GuiGraphics;)V"))
    private void evade$afterTitle(GuiGraphics ctx, float ticks, CallbackInfo ci) {
        HudElementRegistry.after(VanillaHudElements.TITLE_AND_SUBTITLE, ctx, ticks);
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;render(Lnet/minecraft/client/gui/GuiGraphics;III)V"))
    private void evade$beforeChat(GuiGraphics ctx, float ticks, CallbackInfo ci) { HudElementRegistry.before(VanillaHudElements.CHAT, ctx, ticks); }

    @Inject(method = "render", at = @At("RETURN"))
    private void evade$last(GuiGraphics ctx, float ticks, CallbackInfo ci) { HudElementRegistry.last(ctx, ticks); }
}
