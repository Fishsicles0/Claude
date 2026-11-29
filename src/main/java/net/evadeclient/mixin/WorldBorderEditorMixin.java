package net.evadeclient.mixin;

import net.evadeclient.gui.HudEditorScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.WorldBorderRendering;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The HUD editor shows a clean world: the world border's striped wall is not drawn while it is open. */
@Mixin(WorldBorderRendering.class)
public class WorldBorderEditorMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void evade$hideWhileEditing(CallbackInfo ci) {
        if (MinecraftClient.getInstance().currentScreen instanceof HudEditorScreen) ci.cancel();
    }
}
