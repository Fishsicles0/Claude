package net.evadeclient.mixin;

import net.evadeclient.gui.PauseMenu;
import net.evadeclient.module.visuals.InventoryBlur;
import net.evadeclient.module.visuals.MenuBlur;
import net.evadeclient.older.OldScreen;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Menu Blur, Inventory Blur, and the background behind Evade's screens: this version has no blur, and every screen draws its own background. */
@Mixin(Screen.class)
public abstract class MenuBlurScreenMixin {
    @Shadow public int width;
    @Shadow public int height;

    @Inject(method = "renderWithTooltip", at = @At("HEAD"))
    private void evade$start(GuiGraphics ctx, int mx, int my, float delta, CallbackInfo ci) {
        if ((Object) this instanceof OldScreen own) own.renderBackground(ctx, mx, my, delta);
    }

    /** Under the dark layer the game puts over the world; Evade's menus take the lighter one later versions have. */
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void evade$menuBlur(GuiGraphics ctx, CallbackInfo ci) {
        if (Minecraft.getInstance().level == null) return;
        if ((Object) this instanceof AbstractContainerScreen<?>) InventoryBlur.blurBehind((Screen) (Object) this, ctx);
        boolean pause = (Object) this instanceof PauseScreen && PauseMenu.styled(); // the pause menu in Evade's look
        if ((Object) this instanceof OldScreen || pause) {
            net.evadeclient.older.GuiDraw.blur(ctx); // Evade's menus always have it, as on later versions
            ctx.fill(0, 0, width, height, 0x40000000);
            ci.cancel();
        } else if (InventoryBlur.renderInGameBackground((Screen) (Object) this, ctx)) ci.cancel();
        else Guard.run(MenuBlur.class, "blur", () -> MenuBlur.applyBlur((Screen) (Object) this, ctx));
    }
}
