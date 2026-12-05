package net.evadeclient.mixin;

import net.evadeclient.module.misc.PackOrganizer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pack Organizer: a gold star on favourite packs, and right-click on a pack to star or un-star it (left-click keeps
 * vanilla's behaviour). Only on the resource pack screen while the module is on.
 */
@Mixin(TransferableSelectionList.PackEntry.class)
public abstract class PackEntryMixin {
    @Shadow @Final private PackSelectionModel.Entry pack;
    @Shadow @Final private TransferableSelectionList parent;

    private boolean evade$applies() {
        return parent instanceof PackListWidgetAccessor a && PackOrganizer.appliesTo(a.evade$getScreen());
    }

    @Inject(method = "renderContent", at = @At("TAIL"))
    private void evade$star(GuiGraphics ctx, int mouseX, int mouseY, boolean hovered, float delta, CallbackInfo ci) {
        if (!PackOrganizer.isFavourite(pack.getId()) || !evade$applies()) return;
        var self = (TransferableSelectionList.PackEntry) (Object) this;
        var tr = Minecraft.getInstance().font;
        ctx.drawString(tr, "★", self.getContentRight() - tr.width("★") - 2, self.getContentY() + 1, 0xFFFFC83D);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void evade$favourite(MouseButtonEvent click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        if (click.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT || !evade$applies()) return;
        PackOrganizer.toggleFavourite(pack.getId());
        cir.setReturnValue(true);
    }
}
