package net.evadeclient.mixin;

import net.evadeclient.util.Swing;
import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.7 Animations "Swing While Eating": while you use an item (eat, drink, block), vanilla throws away attack presses,
 * so the hand never swings and the eat pose never shows a swing. This plays the swing on your own screen only: the client-side
 * swing animation, with no packet, no attack and no block breaking (others see nothing, exactly as in vanilla).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftClientSwingMixin {
    @Shadow public LocalPlayer player;
    @Shadow @Final public Options options;
    @Shadow @Final public MouseHandler mouseHandler;
    //#if MC26
    //#else
    @Shadow public Screen screen;
    //#endif

    /** Runs just before vanilla checks {@code player.isUsingItem()} and drains the attack key in that branch. */
    @Inject(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0))
    private void evade$swingWhileUsing(CallbackInfo ci) {
        Guard.run(OldAnimations.class, "swing while using", () -> {
            LocalPlayer p = this.player;
            if (p == null || !p.isUsingItem() || !this.options.keyUse.isDown()) return;
            OldAnimations o = OldAnimations.active();
            if (o == null || !o.swingWhileUsing.get()) return;
            // A click starts a swing (vanilla drains any further presses right after this).
            boolean clicked = this.options.keyAttack.consumeClick();
            // Holding attack keeps swinging, one full swing after another, like 1.7.
            //#if MC26
            //$$ boolean held = ((Minecraft) (Object) this).gui.screen() == null && this.mouseHandler.isMouseGrabbed() && this.options.keyAttack.isDown() && !Swing.active(p);
            //#else
            boolean held = this.screen == null && this.mouseHandler.isMouseGrabbed() && this.options.keyAttack.isDown() && !Swing.active(p);
            //#endif
            // LivingEntity.swingHand(hand, false): the local animation only. ClientPlayerEntity.swingHand(hand) would
            // also send a HandSwingC2SPacket, which this deliberately never does.
            if (clicked || held) Swing.start(p, InteractionHand.MAIN_HAND);
        });
    }
}
