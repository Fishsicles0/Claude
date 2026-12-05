package net.evadeclient.mixin;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.SubtitleOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The title, subtitle and action-bar text vanilla is showing, for the Titles and Action Bar HUD elements. */
@Mixin(Gui.class)
public interface InGameHudTextAccessor {
    @Accessor("title") Component evade$title();
    @Accessor("subtitle") Component evade$subtitle();
    @Accessor("titleTime") int evade$titleRemainTicks();
    @Accessor("overlayMessageString") Component evade$overlayMessage();
    @Accessor("overlayMessageTime") int evade$overlayRemaining();
    @Accessor("subtitleOverlay") SubtitleOverlay evade$subtitlesHud();
}
