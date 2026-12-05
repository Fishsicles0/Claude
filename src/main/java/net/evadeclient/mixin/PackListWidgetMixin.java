package net.evadeclient.mixin;

import net.evadeclient.module.misc.PackOrganizer;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.stream.Stream;

/**
 * Pack Organizer: the Available list of the resource pack screen lists favourites first (or only favourites). The
 * Selected list (load order) and data pack screens are passed through unchanged; with the module off nothing changes.
 */
@Mixin(TransferableSelectionList.class)
public abstract class PackListWidgetMixin {
    @Shadow @Final PackSelectionScreen screen;

    @ModifyVariable(method = "updateList", at = @At("HEAD"), argsOnly = true)
    private Stream<PackSelectionModel.Entry> evade$arrange(Stream<PackSelectionModel.Entry> packs) {
        return PackOrganizer.arrange(screen, packs);
    }
}
