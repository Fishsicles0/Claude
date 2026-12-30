package net.evadeclient.mixin;

import net.evadeclient.module.mods.InventorySearch;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Inventory Search: adds the box when a container screen opens, lets it take keys while focused, and dims the slots
 * that don't match (drawn over each slot, inside the container's own drawing so tooltips stay on top).
 */
@Mixin(AbstractContainerScreen.class)
public abstract class InventorySearchMixin extends Screen {
    @Shadow protected int leftPos;
    @Shadow protected int topPos;
    @Shadow protected int imageWidth;

    protected InventorySearchMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void evade$searchBox(CallbackInfo ci) {
        Guard.run(InventorySearch.class, "init", () -> {
            var b = InventorySearch.attach((AbstractContainerScreen<?>) (Object) this, leftPos, topPos, imageWidth);
            if (b != null) addRenderableWidget(b);
        });
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void evade$searchKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (event.key() == 256 /* Escape */) return;
        boolean typing = Guard.test(InventorySearch.class, "keys", () -> InventorySearch.typing(this), false);
        if (!typing) return;
        InventorySearch.box().keyPressed(event);
        cir.setReturnValue(true);
    }
}
