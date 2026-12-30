package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.replay.Replays;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Replay: chat sits above the replay's control bar. */
@Mixin(Gui.class)
public abstract class ReplayChatLiftMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;render(Lnet/minecraft/client/gui/GuiGraphics;III)V"))
    private void evade$liftChat(ChatComponent chat, GuiGraphics ctx, int tick, int mx, int my, Operation<Void> original) {
        int lift = Replays.chatLift();
        if (lift <= 0) { original.call(chat, ctx, tick, mx, my); return; }
        net.evadeclient.older.GuiPose.of(ctx).pushMatrix();
        net.evadeclient.older.GuiPose.of(ctx).translate(0, -lift);
        original.call(chat, ctx, tick, mx, my);
        net.evadeclient.older.GuiPose.of(ctx).popMatrix();
    }
}
