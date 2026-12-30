package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.evadeclient.module.hud.VanillaTextHud;
import net.evadeclient.module.hud.ActionBarHud;
import net.evadeclient.module.hud.TitlesHud;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Titles and the action bar at the place, size and opacity chosen in the HUD editor, or hidden. */
@Mixin(Gui.class)
public abstract class HudTextPlacementMixin {
    @Shadow private int titleTime;
    @Shadow private int overlayMessageTime;
    @Unique private boolean evade$titleMoved, evade$overlayMoved;

    /** The first look at the title: null here means there's none to draw. */
    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD", ordinal = 0,
            target = "Lnet/minecraft/client/gui/Gui;title:Lnet/minecraft/network/chat/Component;"))
    private Component evade$titleHead(Component title, @Local(argsOnly = true) GuiGraphics ctx) {
        if (title == null || titleTime <= 0) return title;
        int r = VanillaTextHud.begin(TitlesHud.class, ctx);
        evade$titleMoved = r > 0;
        return r < 0 ? null : title;
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/profiling/ProfilerFiller;pop()V", ordinal = 0),
            slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=titleAndSubtitle")))
    private void evade$titleTail(GuiGraphics ctx, float tc, CallbackInfo ci) {
        if (evade$titleMoved) net.evadeclient.older.GuiPose.of(ctx).popMatrix();
        evade$titleMoved = false;
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD", ordinal = 0,
            target = "Lnet/minecraft/client/gui/Gui;overlayMessageString:Lnet/minecraft/network/chat/Component;"))
    private Component evade$overlayHead(Component message, @Local(argsOnly = true) GuiGraphics ctx) {
        if (message == null || overlayMessageTime <= 0) return message;
        int r = VanillaTextHud.begin(ActionBarHud.class, ctx);
        evade$overlayMoved = r > 0;
        return r < 0 ? null : message;
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/profiling/ProfilerFiller;pop()V", ordinal = 0),
            slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=overlayMessage")))
    private void evade$overlayTail(GuiGraphics ctx, float tc, CallbackInfo ci) {
        if (evade$overlayMoved) net.evadeclient.older.GuiPose.of(ctx).popMatrix();
        evade$overlayMoved = false;
    }
}
