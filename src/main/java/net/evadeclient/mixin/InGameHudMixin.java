package net.evadeclient.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.ModuleManager;
import net.evadeclient.module.mods.Freelook;
import net.evadeclient.module.visuals.NoRender;
import net.evadeclient.module.visuals.PackTweaks;
import net.evadeclient.module.visuals.Scoreboard;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class InGameHudMixin {
    //#if MC26
    //$$ /** Zoom Overlay (26.x): drawn first so the HUD stays on top; also with the HUD hidden. */
    //$$ @Inject(method = "extractRenderState", at = @At("HEAD"))
    //$$ private void evade$zoomOverlay(net.minecraft.client.gui.GuiGraphicsExtractor context, DeltaTracker counter, CallbackInfo ci) {
    //$$     if (EvadeClient.modules == null) return;
    //$$     net.evadeclient.module.mods.Zoom zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
    //$$     if (zoom != null) zoom.renderOverlay(context, counter.getGameTimeDeltaTicks());
    //$$ }
    //$$
    //$$ /** Zoom Level Indicator (26.x): over the HUD, also with the HUD hidden. */
    //$$ @Inject(method = "extractRenderState", at = @At("RETURN"))
    //$$ private void evade$zoomIndicator(net.minecraft.client.gui.GuiGraphicsExtractor context, DeltaTracker counter, CallbackInfo ci) {
    //$$     if (EvadeClient.modules == null) return;
    //$$     net.evadeclient.module.mods.Zoom zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
    //$$     if (zoom != null) zoom.renderIndicator(context);
    //$$ }
    //#endif

    /**
     * Full-screen overlays (the carved pumpkin view, powder snow frost): NoRender's Pumpkin Blur hides the pumpkin
     * outright, and Pack Tweaks' Pumpkin Overlay % / Freezing Overlay % at 0 hide theirs.
     */
    @Inject(method = "renderTextureOverlay", at = @At("HEAD"), cancellable = true)
    private void evade$noPumpkin(GuiGraphics ctx, Identifier texture, float opacity, CallbackInfo ci) {
        if (texture.getPath().contains("pumpkin") && NoRender.hide(n -> n.pumpkin)) ci.cancel();
        else if (PackTweaks.overlayPercent(texture) <= 0) ci.cancel();
    }

    /** Pack Tweaks Pumpkin Overlay % / Freezing Overlay %: vanilla's opacity times the percentage. */
    @ModifyArg(method = "renderTextureOverlay", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;white(F)I"),
            index = 0)
    private float evade$overlayOpacity(float opacity, @Local(argsOnly = true) Identifier texture) {
        int pct = PackTweaks.overlayPercent(texture);
        return pct >= 100 ? opacity : opacity * pct / 100f;
    }

    @Inject(method = "renderConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void evade$noNausea(GuiGraphics ctx, float strength, CallbackInfo ci) {
        if (NoRender.hide(n -> n.nausea)) ci.cancel();
    }

    @Inject(method = "renderPortalOverlay", at = @At("HEAD"), cancellable = true)
    private void evade$noPortal(GuiGraphics ctx, float strength, CallbackInfo ci) {
        if (NoRender.hide(n -> n.nausea)) ci.cancel();
    }

    /**
     * Freelook in first person (Perspective First Person or Keep Current): the camera looks away from where the player aims, so vanilla's
     * crosshair would point at nothing. The custom Crosshair hides itself the same way.
     */
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void evade$freelookCrosshair(GuiGraphics ctx, DeltaTracker tickCounter, CallbackInfo ci) {
        if (EvadeClient.modules == null) return;
        Freelook fl = EvadeClient.modules.get(Freelook.class);
        if (fl != null && fl.active() && Minecraft.getInstance().options.getCameraType().isFirstPerson()) ci.cancel();
    }

    /**
     * Scoreboard: while the module is on, Evade draws the sidebar itself (at the element's spot, with its layout
     * settings), in vanilla's place: same layer, same objective (team colour slot first, then the sidebar), and like
     * vanilla it still shows with F3 open and goes with F1.
     */
    @Inject(method = "displayScoreboardSidebar(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/scores/Objective;)V",
            at = @At("HEAD"), cancellable = true)
    private void evade$sbHead(GuiGraphics ctx, Objective obj, CallbackInfo ci) {
        Scoreboard sb = Scoreboard.active();
        if (sb == null) return;
        ci.cancel();
        try {
            sb.drawSidebar(ctx, obj);
        } catch (RuntimeException e) {
            ModuleManager.crashed(sb, e, "HUD");
        }
    }
}
