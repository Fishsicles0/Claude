package net.evadeclient.legacy.mixin;

import net.evadeclient.legacy.Evade;
import net.evadeclient.legacy.mods.Huds;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public class ClientPlayNetworkHandlerMixin {
    @Inject(method = "onEntityStatus", at = @At("TAIL"))
    private void evade$hurt(EntityStatusS2CPacket p, CallbackInfo ci) {
        if (p.getStatus() != 2) return;
        Entity e = p.getEntity(MinecraftClient.getInstance().world);
        if (e != null) Huds.Combo.hurt(e);
    }

    @Inject(method = "onChatMessage", at = @At("TAIL"))
    private void evade$chat(ChatMessageS2CPacket p, CallbackInfo ci) { if (p.getType() != 2 && Evade.on(Evade.autoGG)) Evade.autoGG.incoming(p.getMessage().asUnformattedString().replaceAll("\u00a7.", "")); }
}
