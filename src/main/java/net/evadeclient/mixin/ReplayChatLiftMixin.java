package net.evadeclient.mixin;

import net.evadeclient.replay.Replays;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a replay's playback dock is shown, chat sits above it (dock height + 8) instead of printing over it. */
@Mixin(Gui.class)
public abstract class ReplayChatLiftMixin {
    private boolean evade$lifted;

    @Inject(method = "renderChat", at = @At("HEAD"))
    private void evade$liftChat(GuiGraphics ctx, DeltaTracker tc, CallbackInfo ci) {
        int lift = Replays.chatLift();
        evade$lifted = lift > 0;
        if (evade$lifted) {
            ctx.pose().pushMatrix();
            ctx.pose().translate(0, -lift);
        }
    }

    @Inject(method = "renderChat", at = @At("RETURN"))
    private void evade$dropChat(GuiGraphics ctx, DeltaTracker tc, CallbackInfo ci) {
        if (evade$lifted) ctx.pose().popMatrix();
        evade$lifted = false;
    }
}
