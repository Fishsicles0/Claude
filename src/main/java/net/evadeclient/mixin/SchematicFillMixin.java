package net.evadeclient.mixin;

import net.evadeclient.schematic.BuildLoader;
import net.evadeclient.util.Guard;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Schematics: the Fill / Hotbar buttons beside container screens while a schematic is loaded. */
@Mixin(AbstractContainerScreen.class)
public abstract class SchematicFillMixin extends Screen {
    @Shadow protected int leftPos;
    @Shadow protected int topPos;

    protected SchematicFillMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void evade$schematicButtons(CallbackInfo ci) {
        Guard.run(net.evadeclient.module.misc.Schematics.class, "fill-buttons", () -> {
            for (var b : BuildLoader.buttons((AbstractContainerScreen<?>) (Object) this, leftPos, topPos)) addRenderableWidget(b);
        });
    }
}
