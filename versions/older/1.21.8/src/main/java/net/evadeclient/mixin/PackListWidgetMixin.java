package net.evadeclient.mixin;

import java.util.stream.Stream;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Pack Organizer: on 1.21.8 and older the screen itself fills both lists. */
@Mixin(PackSelectionScreen.class)
public abstract class PackListWidgetMixin {
    @ModifyVariable(method = "updateList", at = @At("HEAD"), argsOnly = true)
    private Stream<PackSelectionModel.Entry> evade$arrange(Stream<PackSelectionModel.Entry> packs) {
        return net.evadeclient.module.misc.PackOrganizer.arrange((PackSelectionScreen) (Object) this, packs);
    }
}
