package net.evadeclient.mixin;

import net.evadeclient.replay.Replays;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a replay's playback dock is shown, chat sits above it (dock height + 8) instead of printing over it. */
@Mixin(InGameHud.class)
public abstract class ReplayChatLiftMixin {
    private boolean evade$lifted;

    @Inject(method = "renderChat", at = @At("HEAD"))
    private void evade$liftChat(DrawContext ctx, RenderTickCounter tc, CallbackInfo ci) {
        int lift = Replays.chatLift();
        evade$lifted = lift > 0;
        if (evade$lifted) {
            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(0, -lift);
        }
    }

    @Inject(method = "renderChat", at = @At("RETURN"))
    private void evade$dropChat(DrawContext ctx, RenderTickCounter tc, CallbackInfo ci) {
        if (evade$lifted) ctx.getMatrices().popMatrix();
        evade$lifted = false;
    }
}
