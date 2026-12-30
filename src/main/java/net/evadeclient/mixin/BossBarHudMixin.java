package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.evadeclient.module.visuals.BossBar;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Boss Bar: hide the boss bars, or scale, move down, trim and slim them. Vanilla still draws them. */
@Mixin(BossHealthOverlay.class)
public abstract class BossBarHudMixin {
    /** Whether this draw pushed a matrix (popped at its end). */
    @Unique private boolean evade$pushed;
    /** Bars drawn so far this draw (for Max Bars). */
    @Unique private int evade$bars;

    /** Hide, or scale around the top centre of the screen and move down by Y Offset. */
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void evade$head(GuiGraphics ctx, CallbackInfo ci) {
        Guard.run(BossBar.class, "layout", () -> {
            evade$pushed = false;
            evade$bars = 0;
            BossBar b = BossBar.active();
            if (b == null) return;
            if (b.hide.get()) { ci.cancel(); return; }
            float s = b.scale.getFloat();
            int dy = b.yOffset.getInt();
            if (Math.abs(s - 1f) < 0.001f && dy == 0) return;
            float cx = ctx.guiWidth() / 2f;
            ctx.pose().pushMatrix();
            ctx.pose().translate(cx, dy);
            ctx.pose().scale(s, s);
            ctx.pose().translate(-cx, 0);
            evade$pushed = true;
        });
    }

    /**
     * Max Bars. After each bar vanilla checks whether the next would start past a third of the screen height (read
     * here) and stops if so; once Max Bars have been drawn a height of 0 makes that check stop it too.
     */
    @ModifyExpressionValue(method = "render",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;guiHeight()I"))
    private int evade$maxBars(int height) {
        return Guard.getInt(BossBar.class, "max bars", () -> {
            BossBar b = BossBar.active();
            if (b == null) return height;
            return ++evade$bars >= b.maxBars.getInt() ? 0 : height;
        }, height);
    }

    /** Mode Text Only: no bar, just the boss's name. */
    @WrapWithCondition(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/BossHealthOverlay;drawBar(Lnet/minecraft/client/gui/GuiGraphics;IILnet/minecraft/world/BossEvent;)V"))
    private boolean evade$drawBar(BossHealthOverlay self, GuiGraphics ctx, int x, int y, net.minecraft.world.BossEvent bar) {
        BossBar b = BossBar.active();
        if (b != null && b.evadeStyle()) { Guard.run(BossBar.class, "bar", () -> b.drawBar(ctx, x, y, bar)); return false; }
        return b == null || !b.mode.is("Text Only");
    }

    /** Mode Bar Only: no name above the bar. */
    @WrapWithCondition(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private boolean evade$drawName(GuiGraphics ctx, Font tr, Component name, int x, int y, int color) {
        BossBar b = BossBar.active();
        if (b != null && b.evadeStyle() && !b.mode.is("Bar Only")) { Guard.run(BossBar.class, "name", () -> b.drawName(ctx, name, y)); return false; }
        return b == null || !b.mode.is("Bar Only");
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void evade$tail(GuiGraphics ctx, CallbackInfo ci) {
        if (evade$pushed) {
            ctx.pose().popMatrix();
            evade$pushed = false;
        }
    }
}
