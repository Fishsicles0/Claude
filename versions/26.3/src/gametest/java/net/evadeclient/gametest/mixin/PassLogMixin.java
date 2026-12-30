package net.evadeclient.gametest.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

/** The 26.x copy: the pass log is only for 1.21.11 (26 has another renderer), so nothing is hooked. */
@Mixin(GameRenderer.class)
public abstract class PassLogMixin {
}
