package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.nio.file.Path;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;

/** Pack Organizer: which folder a pack screen shows (resource or data packs), and rebuilding its two lists. */
@Mixin(PackSelectionScreen.class)
public interface PackScreenAccessor {
    @Accessor("packDir")
    Path evade$getFile();

    @Invoker("populateLists")
    void evade$updatePackLists(PackSelectionModel.EntryBase focused);
}
