package net.evadeclient.older;

import net.minecraft.ChatFormatting;
import net.minecraft.world.scores.Scoreboard;

/** Where an objective can show; this version numbers the places. */
public final class DisplaySlot {
    private DisplaySlot() {}

    public static final int SIDEBAR = Scoreboard.DISPLAY_SLOT_SIDEBAR, BELOW_NAME = Scoreboard.DISPLAY_SLOT_BELOW_NAME;

    public static Integer teamColorToSlot(ChatFormatting colour) {
        return colour.getId() < 0 ? null : Scoreboard.DISPLAY_SLOT_TEAMS_SIDEBAR_START + colour.getId();
    }
}
