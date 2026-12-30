package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerListHud.class)
public class PlayerListHudMixin {
    @Shadow @Final private MinecraftClient client;

    @Inject(method = "renderLatencyIcon", at = @At("HEAD"), cancellable = true)
    private void evade$ping(int width, int x, int y, PlayerListEntry e, CallbackInfo ci) {
        if (!Evade.on(Evade.tab) || !Evade.tab.numbers.on()) return;
        ci.cancel();
        int p = e.getLatency();
        String s = p < 0 ? "?" : String.valueOf(Math.min(p, 999));
        int c = p < 0 ? 0xFF8C919C : p < 100 ? 0xFF34D399 : p < 200 ? 0xFFFBBF24 : 0xFFF43F5E, w = client.textRenderer.getStringWidth(s);
        // Three digits are wider than the bars they replace, so the number is drawn at half size, to the pixel grid.
        com.mojang.blaze3d.platform.GlStateManager.pushMatrix();
        com.mojang.blaze3d.platform.GlStateManager.translate(x + width - 1 - w / 2f, y + 2, 0);
        com.mojang.blaze3d.platform.GlStateManager.scale(0.5f, 0.5f, 1);
        client.textRenderer.drawWithShadow(s, 0, 0, c);
        com.mojang.blaze3d.platform.GlStateManager.popMatrix();
    }
}
