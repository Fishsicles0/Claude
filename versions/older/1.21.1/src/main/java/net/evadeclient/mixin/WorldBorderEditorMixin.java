package net.evadeclient.mixin;

import net.evadeclient.gui.HudEditorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The HUD editor shows a clean world: the world border's striped wall is not drawn while it is open. */
@Mixin(LevelRenderer.class)
public abstract class WorldBorderEditorMixin {
    @Inject(method = "renderWorldBorder", at = @At("HEAD"), cancellable = true)
    private void evade$hideWhileEditing(CallbackInfo ci) {
        if (Minecraft.getInstance().screen instanceof HudEditorScreen) ci.cancel();
    }
}
