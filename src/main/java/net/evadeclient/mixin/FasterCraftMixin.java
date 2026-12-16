package net.evadeclient.mixin;

import net.evadeclient.module.mods.FasterCraft;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Faster Craft: the Craft All button on crafting screens, kept beside the container, and its key. */
@Mixin(AbstractContainerScreen.class)
public abstract class FasterCraftMixin extends Screen {
    @Shadow protected int leftPos;
    @Shadow protected int topPos;

    protected FasterCraftMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void evade$craftAllButton(CallbackInfo ci) {
        Guard.run(FasterCraft.class, "init", () -> {
            var b = FasterCraft.attach((AbstractContainerScreen<?>) (Object) this, leftPos, topPos);
            if (b != null) addRenderableWidget(b);
        });
    }

    /** Every tick (render differs between 1.21 and 26.x): follows the recipe book opening or closing. */
    @Inject(method = "tick", at = @At("HEAD"))
    private void evade$craftAllPlace(CallbackInfo ci) {
        Guard.run(FasterCraft.class, "place", () -> FasterCraft.place(leftPos, topPos));
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void evade$craftAllKey(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (Guard.test(FasterCraft.class, "key", () -> FasterCraft.key(event.key()), false)) cir.setReturnValue(true);
    }
}
