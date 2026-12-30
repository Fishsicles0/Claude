package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;

/** Nothing to hook here: a proxy changes server without a configuration stage in this version, and the chat stays by itself. */
@Mixin(net.minecraft.client.Minecraft.class)
public abstract class MinecraftClientReconfigMixin {}
