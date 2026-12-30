package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.evadeclient.legacy.ui.Gfx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.util.Window;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(InGameHud.class)
public class InGameHudMixin {
    @Shadow @Final private MinecraftClient client;

    /** Under the chat, so chat stays readable where they meet. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/hud/ChatHud;render(I)V"))
    private void evade$hud(float delta, CallbackInfo ci) {
        com.mojang.blaze3d.platform.GlStateManager.pushMatrix();
        com.mojang.blaze3d.platform.GlStateManager.translate(0, 48 - new Window(client).getHeight(), 0); // undo the chat's offset
        Evade.hud(client);
        com.mojang.blaze3d.platform.GlStateManager.popMatrix();
        com.mojang.blaze3d.platform.GlStateManager.disableAlphaTest();
    }

    @Inject(method = "showCrosshair", at = @At("RETURN"), cancellable = true)
    private void evade$crosshair(CallbackInfoReturnable<Boolean> cir) {
        if (!Evade.on(Evade.crosshair) || !cir.getReturnValue()) return;
        cir.setReturnValue(false);
        Window w = new Window(client);
        Gfx.begin(w.getScaleFactor());
        Evade.crosshair.draw((float) w.getScaledWidth() / 2, (float) w.getScaledHeight() / 2);
        Gfx.end();
    }

    @Inject(method = "renderScoreboardObjective", at = @At("HEAD"), cancellable = true)
    private void evade$scoreboard(ScoreboardObjective objective, Window window, CallbackInfo ci) {
        if (!Evade.on(Evade.scoreboard) || client.options.debugEnabled) return;
        Evade.scoreboard.show(objective);
        ci.cancel();
    }

    @Inject(method = "renderBossBar", at = @At("HEAD"), cancellable = true)
    private void evade$boss(CallbackInfo ci) { if (Evade.on(Evade.noRender) && Evade.noRender.boss.on()) ci.cancel(); }

    @Inject(method = "renderPumpkinBlur", at = @At("HEAD"), cancellable = true)
    private void evade$pumpkin(CallbackInfo ci) { if (Evade.on(Evade.noRender) && Evade.noRender.pumpkin.on()) ci.cancel(); }

    @Inject(method = "renderNausea", at = @At("HEAD"), cancellable = true)
    private void evade$portal(CallbackInfo ci) { if (Evade.on(Evade.noRender) && Evade.noRender.nausea.on()) ci.cancel(); }
}
