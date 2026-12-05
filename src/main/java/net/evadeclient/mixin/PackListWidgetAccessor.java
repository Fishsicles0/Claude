package net.evadeclient.mixin;

import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Pack Organizer: the screen a pack list belongs to. */
@Mixin(TransferableSelectionList.class)
public interface PackListWidgetAccessor {
    @Accessor("screen")
    PackSelectionScreen evade$getScreen();
}
