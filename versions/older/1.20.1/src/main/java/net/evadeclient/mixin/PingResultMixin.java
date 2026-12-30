package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;

/** Nothing to hook here: this version has no ping question to ask while playing, so NetStats reads the player list's ping. */
@Mixin(net.minecraft.client.multiplayer.ClientPacketListener.class)
public abstract class PingResultMixin {}
