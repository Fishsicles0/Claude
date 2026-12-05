package net.evadeclient.mixin;

import net.evadeclient.module.visuals.NoRender;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * NoRender toast filter: advancement, recipe and tutorial toasts (each on its own switch) are dropped before they are
 * queued, so they take no slot, play no sound and never push Evade's corner widgets down. System toasts always pass.
 * RecipeToast.show only adds a toast while no recipe toast is showing, so dropping {@code add} is enough there too.
 */
@Mixin(ToastManager.class)
public abstract class ToastManagerMixin {
    /** Evade Toasts: a system toast that was just queued is shown as an Evade toast instead. */
    @Inject(method = "addToast(Lnet/minecraft/client/gui/components/toasts/Toast;)V", at = @At("TAIL"))
    private void evade$routeSystemToast(Toast toast, CallbackInfo ci) {
        if (toast instanceof net.evadeclient.util.Notifications.SystemToastRoute r && net.evadeclient.util.Notifications.routeSystemToasts())
            r.evade$route();
    }

    @Inject(method = "addToast(Lnet/minecraft/client/gui/components/toasts/Toast;)V", at = @At("HEAD"), cancellable = true)
    private void evade$filterToasts(Toast toast, CallbackInfo ci) {
        Guard.run(NoRender.class, "toasts", () -> {
            if (NoRender.hidesToast(toast)) ci.cancel();
        });
    }
}
